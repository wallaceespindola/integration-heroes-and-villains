package com.wallaceespindola.heroes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;

/** The Double Dealer (dual writes) vs. The Outbox Warden (Transactional Outbox). */
class DoubleDealerTest {

    private static final BigDecimal AMOUNT = new BigDecimal("49.90");

    private final Database database = Lab.database();
    private final ArrayList<Message> delivered = new ArrayList<>();

    @Test
    void attackOrderIsSavedButTheEventIsLost() {
        Broker brokenBroker = _ -> {
            throw new IllegalStateException("broker down");
        };

        database.inTransaction(connection -> {
            OrderService.insertOrder(connection, "order-1", AMOUNT);
            return null;
        });
        assertThrows(IllegalStateException.class, () -> brokenBroker.publish(Lab.message("m-1", "OrderPlaced", 1)));

        assertEquals(1, Lab.count(database, "orders"));
        assertEquals(0, delivered.size());
    }

    @Test
    void defenseEventWaitsInTheOutboxUntilTheBrokerIsBack() {
        new OrderService(database).place("order-1", AMOUNT);
        var down = new OutboxWarden(database, _ -> {
            throw new IllegalStateException("broker down");
        });
        assertThrows(IllegalStateException.class, down::relay);

        new OutboxWarden(database, delivered::add).relay();

        assertEquals(1, delivered.size());
        assertEquals("order-1", delivered.getFirst().orderId());
    }

    @Test
    void defenseRolledBackOrderLeavesNoEvent() {
        var orders = new OrderService(database);
        orders.place("order-1", AMOUNT);
        assertThrows(IllegalStateException.class, () -> orders.place("order-1", AMOUNT));

        assertEquals(1, Lab.count(database, "outbox"));
    }

    @Test
    void defenseFailedOutboxInsertLeavesNoOrder() {
        database.inTransaction(connection -> {
            try (var drop = connection.prepareStatement("DROP TABLE outbox")) {
                return drop.execute();
            }
        });

        assertThrows(IllegalStateException.class, () -> new OrderService(database).place("order-1", AMOUNT));

        assertEquals(0, Lab.count(database, "orders"));
    }

    @Test
    void limitCrashAfterPublishDeliversTwiceWithTheSameId() {
        new OrderService(database).place("order-1", AMOUNT);
        var crashing = new OutboxWarden(database, message -> {
            delivered.add(message);
            throw new IllegalStateException("crash before marking as published");
        });
        assertThrows(IllegalStateException.class, crashing::relay);

        new OutboxWarden(database, delivered::add).relay();

        assertEquals(2, delivered.size());
        assertEquals(delivered.get(0).id(), delivered.get(1).id());
    }
}
