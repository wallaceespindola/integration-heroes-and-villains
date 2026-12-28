package com.wallaceespindola.heroes;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Transactional Outbox relay. It publishes first and marks second, so a crash in between causes a duplicate,
 * never a loss. That is at-least-once delivery, and the reason consumers need the Deduplicator.
 */
public final class OutboxWarden {

    private record Pending(long seq, Message message) {
    }

    private final Database database;
    private final Broker broker;

    public OutboxWarden(Database database, Broker broker) {
        this.database = database;
        this.broker = broker;
    }

    // Simplified: one relay instance; use SELECT ... FOR UPDATE SKIP LOCKED or CDC when you run several
    public int relay() {
        List<Pending> batch = database.inTransaction(OutboxWarden::unpublished);
        for (Pending pending : batch) {
            broker.publish(pending.message());
            database.inTransaction(connection -> markPublished(connection, pending.seq()));
        }
        return batch.size();
    }

    private static List<Pending> unpublished(Connection connection) throws SQLException {
        try (var select = connection.prepareStatement("""
                SELECT seq, message_id, type, order_id, version, payload
                FROM outbox WHERE published = FALSE ORDER BY seq FETCH FIRST 100 ROWS ONLY""");
                var rows = select.executeQuery()) {
            var batch = new ArrayList<Pending>();
            while (rows.next()) {
                batch.add(new Pending(rows.getLong("seq"), new Message(rows.getString("message_id"),
                        rows.getString("type"), rows.getString("order_id"), rows.getLong("version"),
                        rows.getString("payload"))));
            }
            return batch;
        }
    }

    private static int markPublished(Connection connection, long seq) throws SQLException {
        try (var update = connection.prepareStatement("UPDATE outbox SET published = TRUE WHERE seq = ?")) {
            update.setLong(1, seq);
            return update.executeUpdate();
        }
    }
}
