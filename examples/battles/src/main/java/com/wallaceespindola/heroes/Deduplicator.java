package com.wallaceespindola.heroes;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;

/**
 * Idempotent Consumer. The message id and the business effect commit in one transaction, so a redelivered
 * message is recognized and skipped, and a failed effect can be retried.
 */
public final class Deduplicator {

    @FunctionalInterface
    public interface Effect {
        void apply(Connection connection, Message message) throws SQLException;
    }

    private final Database database;
    private final String consumer;

    public Deduplicator(Database database, String consumer) {
        this.database = database;
        this.consumer = consumer;
    }

    /** Returns true if the effect ran, false if this message was already processed. */
    public boolean handle(Message message, Effect effect) {
        return database.inTransaction(connection -> {
            if (!firstTime(connection, message.id())) {
                return false;
            }
            effect.apply(connection, message);
            return true;
        });
    }

    // Simplified: works on H2. PostgreSQL: use INSERT ... ON CONFLICT DO NOTHING and check the update count.
    private boolean firstTime(Connection connection, String messageId) throws SQLException {
        try (var insert = connection.prepareStatement(
                "INSERT INTO processed_message (consumer, message_id) VALUES (?, ?)")) {
            insert.setString(1, consumer);
            insert.setString(2, messageId);
            insert.executeUpdate();
            return true;
        } catch (SQLIntegrityConstraintViolationException alreadyProcessed) {
            return false;
        }
    }
}
