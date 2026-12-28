package com.wallaceespindola.heroes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;

/** The Duplicator (duplicate delivery) vs. The Deduplicator (Idempotent Consumer). */
class DuplicatorTest {

    private final Database database = Lab.database();
    private final Message payment = Lab.message("m-1", "OrderPlaced", 1);

    private static void charge(Connection connection, Message message) throws SQLException {
        try (var insert = connection.prepareStatement("INSERT INTO charges (order_id) VALUES (?)")) {
            insert.setString(1, message.orderId());
            insert.executeUpdate();
        }
    }

    @Test
    void attackRedeliveryChargesTwice() {
        for (int delivery = 0; delivery < 2; delivery++) {
            database.inTransaction(connection -> {
                charge(connection, payment);
                return null;
            });
        }

        assertEquals(2, Lab.count(database, "charges"));
    }

    @Test
    void defenseRedeliveryChargesOnce() {
        var billing = new Deduplicator(database, "billing");

        assertTrue(billing.handle(payment, DuplicatorTest::charge));
        assertFalse(billing.handle(payment, DuplicatorTest::charge));

        assertEquals(1, Lab.count(database, "charges"));
    }

    @Test
    void defenseFailedChargeCanBeRetried() {
        var billing = new Deduplicator(database, "billing");
        assertThrows(IllegalStateException.class, () -> billing.handle(payment, (_, _) -> {
            throw new IllegalStateException("card service down");
        }));

        assertTrue(billing.handle(payment, DuplicatorTest::charge));
        assertEquals(1, Lab.count(database, "charges"));
    }

    @Test
    void defenseEachConsumerHasItsOwnMemory() {
        assertTrue(new Deduplicator(database, "billing").handle(payment, DuplicatorTest::charge));
        assertTrue(new Deduplicator(database, "loyalty").handle(payment, (_, _) -> { }));
    }
}
