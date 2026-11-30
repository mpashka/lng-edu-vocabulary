package org.mpashka.vocabulary.importer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/** Подключение к целевой базе Postgres — общее у переноса и отчётов. */
public final class TargetDatabase {

    private TargetDatabase() {
    }

    /**
     * Подключение к целевой базе: по строке из аргумента, иначе по настройкам из
     * {@code secrets.properties} в корне репозитория.
     */
    // @tag:secrets
    public static Connection connect(String urlFromArgs) throws SQLException {
        if (urlFromArgs != null) {
            return DriverManager.getConnection(urlFromArgs);
        }
        Properties secrets = Secrets.read();
        return DriverManager.getConnection(
                secrets.getProperty("vocabulary.db.url"),
                secrets.getProperty("vocabulary.db.username"),
                secrets.getProperty("vocabulary.db.password"));
    }
}
