package com.wallaceespindola.heroes;

import java.util.UUID;
import org.h2.jdbcx.JdbcDataSource;

/** Fresh in-memory database per test. */
final class Lab {

    private Lab() {
    }

    static Database database() {
        var h2 = new JdbcDataSource();
        h2.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
        return new Database(h2);
    }

    static int count(Database database, String table) {
        return database.inTransaction(connection -> {
            try (var rows = connection.createStatement().executeQuery("SELECT COUNT(*) FROM " + table)) {
                rows.next();
                return rows.getInt(1);
            }
        });
    }

    static Message message(String id, String type, long version) {
        return new Message(id, type, "order-1", version, "49.90");
    }
}
