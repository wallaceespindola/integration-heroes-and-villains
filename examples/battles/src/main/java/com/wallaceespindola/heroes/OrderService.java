package com.wallaceespindola.heroes;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;

/** Places orders. It never talks to the broker: the event goes into the outbox, in the same transaction. */
public final class OrderService {

    private final Database database;

    public OrderService(Database database) {
        this.database = database;
    }

    public void place(String orderId, BigDecimal amount) {
        database.inTransaction(connection -> {
            insertOrder(connection, orderId, amount);
            insertOutbox(connection, new Message(UUID.randomUUID().toString(), "OrderPlaced", orderId, 1,
                    amount.toPlainString()));
            return null;
        });
    }

    static void insertOrder(Connection connection, String orderId, BigDecimal amount) throws SQLException {
        try (var insert = connection.prepareStatement("INSERT INTO orders (id, amount) VALUES (?, ?)")) {
            insert.setString(1, orderId);
            insert.setBigDecimal(2, amount);
            insert.executeUpdate();
        }
    }

    private static void insertOutbox(Connection connection, Message message) throws SQLException {
        try (var insert = connection.prepareStatement(
                "INSERT INTO outbox (message_id, type, order_id, version, payload) VALUES (?, ?, ?, ?, ?)")) {
            insert.setString(1, message.id());
            insert.setString(2, message.type());
            insert.setString(3, message.orderId());
            insert.setLong(4, message.version());
            insert.setString(5, message.payload());
            insert.executeUpdate();
        }
    }
}
