package org.mpashka.vocabulary.importer.dump;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** Файл разницы между двумя полными выгрузками одной схемы. */
final class DumpPatch {

    /** Сколько строк файл разницы добавляет или заменяет и сколько удаляет. */
    record Summary(int changedRows, int deletedRows) {
        boolean isEmpty() {
            return changedRows == 0 && deletedRows == 0;
        }
    }

    private DumpPatch() {
    }

    /**
     * Пишет в {@code patch} строки {@code current}, которых нет в {@code base} или которые
     * в ней другие, и {@code id} строк {@code base}, пропавших из {@code current}.
     *
     * @throws IllegalArgumentException выгрузки разных схем — разница между ними не считается
     */
    static Summary create(Path base, Path current, Path patch) throws SQLException, IOException {
        Map<String, String> baseMeta = DictionaryDump.readMeta(base);
        Map<String, String> currentMeta = DictionaryDump.readMeta(current);
        requireSameSchema(base, baseMeta, current, currentMeta);
        Files.deleteIfExists(patch);
        try (Connection connection = DictionaryDump.open(patch)) {
            attach(connection, base, "base");
            attach(connection, current, "cur");
            connection.setAutoCommit(false);
            DictionaryDump.createPatchSchema(connection);
            int changed = 0;
            int deleted = 0;
            try (Statement statement = connection.createStatement()) {
                for (String table : DictionaryDump.CONTENT_TABLES) {
                    // except сравнивает строки целиком, null с null считает равными —
                    // ровно то, что нужно для «строка не менялась».
                    changed += statement.executeUpdate("""
                            insert into main.%1$s
                            select * from cur.%1$s except select * from base.%1$s
                            """.formatted(table));
                    deleted += statement.executeUpdate("""
                            insert into main.deleted (table_name, row_id)
                            select '%1$s', id from base.%1$s
                            where id not in (select id from cur.%1$s)
                            """.formatted(table));
                }
            }
            DictionaryDump.writeMeta(connection, meta(baseMeta, currentMeta));
            connection.commit();
            return new Summary(changed, deleted);
        }
    }

    private static void requireSameSchema(Path base, Map<String, String> baseMeta,
                                          Path current, Map<String, String> currentMeta) {
        String baseSchema = baseMeta.get(DictionaryDump.META_SCHEMA_VERSION);
        String currentSchema = currentMeta.get(DictionaryDump.META_SCHEMA_VERSION);
        if (!currentSchema.equals(baseSchema)) {
            throw new IllegalArgumentException("Разница не считается: у %s схема %s, у %s — %s"
                    .formatted(base, baseSchema, current, currentSchema));
        }
    }

    private static void attach(Connection connection, Path file, String alias) throws SQLException {
        try (PreparedStatement attach = connection.prepareStatement("attach database ? as " + alias)) {
            attach.setString(1, file.toString());
            attach.execute();
        }
    }

    private static Map<String, String> meta(Map<String, String> baseMeta, Map<String, String> currentMeta) {
        Map<String, String> meta = new LinkedHashMap<>();
        meta.put(DictionaryDump.META_SCHEMA_VERSION, currentMeta.get(DictionaryDump.META_SCHEMA_VERSION));
        meta.put(DictionaryDump.META_KIND, DictionaryDump.KIND_PATCH);
        meta.put(DictionaryDump.META_BASE_VERSION, baseMeta.get(DictionaryDump.META_DUMP_VERSION));
        meta.put(DictionaryDump.META_DUMP_VERSION, currentMeta.get(DictionaryDump.META_DUMP_VERSION));
        meta.put(DictionaryDump.META_BUILT_AT, Instant.now().toString());
        return meta;
    }
}
