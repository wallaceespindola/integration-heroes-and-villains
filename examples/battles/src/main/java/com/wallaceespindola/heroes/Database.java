package com.wallaceespindola.heroes;

import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;

/** Runs work in one local transaction: everything commits together or nothing does. */
public final class Database {

    @FunctionalInterface
    public interface Work<T> {
        T run(Connection connection) throws SQLException;
    }

    private final DataSource dataSource;

    public Database(DataSource dataSource) {
        this.dataSource = dataSource;
        inTransaction(connection -> {
            try (var statement = connection.createStatement()) {
                statement.execute("CREATE TABLE orders (id VARCHAR(64) PRIMARY KEY, amount DECIMAL(12, 2) NOT NULL)");
                statement.execute("""
                        CREATE TABLE outbox (
                            seq        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                            message_id VARCHAR(64) NOT NULL UNIQUE,
                            type       VARCHAR(64) NOT NULL,
                            order_id   VARCHAR(64) NOT NULL,
                            version    BIGINT NOT NULL,
                            payload    VARCHAR(4000) NOT NULL,
                            published  BOOLEAN DEFAULT FALSE NOT NULL)""");
                statement.execute("""
                        CREATE TABLE processed_message (
                            consumer   VARCHAR(64) NOT NULL,
                            message_id VARCHAR(64) NOT NULL,
                            PRIMARY KEY (consumer, message_id))""");
                statement.execute("CREATE TABLE charges (order_id VARCHAR(64) NOT NULL)");
            }
            return null;
        });
    }

    public <T> T inTransaction(Work<T> work) {
        try (var connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                T result = work.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException | Error e) {
                connection.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
