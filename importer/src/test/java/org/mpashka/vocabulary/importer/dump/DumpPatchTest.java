package org.mpashka.vocabulary.importer.dump;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DumpPatchTest {

    @TempDir
    Path directory;

    private static final List<String> BASE_ROWS = List.of(
            "insert into word values (1, 'во̀да', 'вода', 'vòda', 'NOUN', 'FEMININE', 'IMPORTED', 1, 0, null, 'voda')",
            "insert into word values (2, 'ку̏ћа', 'кућа', 'kȕća', 'NOUN', 'FEMININE', 'IMPORTED', 1, 0, null, 'kuća')",
            "insert into sense values (10, 1, null, 1)",
            "insert into sense values (20, 2, null, 1)",
            "insert into translation values (100, 10, 'вода́', 1, 'вода')",
            "insert into translation values (200, 20, 'дом', 1, 'дом')");

    private static final List<String> CURRENT_ROWS = List.of(
            "insert into word values (1, 'во̀да', 'вода', 'vòda', 'NOUN', 'FEMININE', 'COMPLETE', 1, 0, null, 'voda')",
            "insert into word values (3, 'хле̏б', 'хлеб', 'hlȅb', 'NOUN', 'MASCULINE', 'IMPORTED', 1, 0, null, 'hleb')",
            "insert into sense values (10, 1, null, 1)",
            "insert into sense values (30, 3, null, 1)",
            "insert into translation values (100, 10, 'вода́', 1, 'вода')",
            "insert into translation values (300, 30, 'хлеб', 1, 'хлеб')");

    @Test
    void patchHoldsOnlyAddedAndChangedRows() throws Exception {
        Path patch = createPatch(dump("base.sqlite", 1, BASE_ROWS), dump("cur.sqlite", 2, CURRENT_ROWS));

        assertThat(ids(patch, "word")).containsExactly(1L, 3L);
        assertThat(ids(patch, "sense")).containsExactly(30L);
        assertThat(ids(patch, "translation")).containsExactly(300L);
    }

    @Test
    void patchListsDeletedRows() throws Exception {
        Path patch = createPatch(dump("base.sqlite", 1, BASE_ROWS), dump("cur.sqlite", 2, CURRENT_ROWS));

        assertThat(rows(patch, "select table_name || ':' || row_id from deleted order by 1"))
                .containsExactly("sense:20", "translation:200", "word:2");
    }

    @Test
    void patchMetaNamesBothVersions() throws Exception {
        Path patch = createPatch(dump("base.sqlite", 1, BASE_ROWS), dump("cur.sqlite", 2, CURRENT_ROWS));

        assertThat(DictionaryDump.readMeta(patch))
                .containsEntry("kind", "patch")
                .containsEntry("base_version", "1")
                .containsEntry("dump_version", "2");
    }

    @Test
    void patchAppliedToBaseGivesCurrent() throws Exception {
        Path base = dump("base.sqlite", 1, BASE_ROWS);
        Path current = dump("cur.sqlite", 2, CURRENT_ROWS);
        Path patch = createPatch(base, current);

        applyPatch(base, patch);

        for (String table : DictionaryDump.CONTENT_TABLES) {
            assertThat(rows(base, "select * from " + table + " order by id"))
                    .as(table)
                    .isEqualTo(rows(current, "select * from " + table + " order by id"));
        }
        assertThat(DictionaryDump.readMeta(base)).containsEntry("dump_version", "2");
    }

    @Test
    void identicalDumpsGiveEmptyPatch() throws Exception {
        DumpPatch.Summary summary = DumpPatch.create(dump("base.sqlite", 1, BASE_ROWS),
                dump("cur.sqlite", 2, BASE_ROWS), directory.resolve("patch.sqlite"));

        assertThat(summary.isEmpty()).isTrue();
    }

    @Test
    void refusesDumpsOfDifferentSchemas() throws Exception {
        Path base = dump("base.sqlite", 1, BASE_ROWS);
        try (Connection connection = DictionaryDump.open(base)) {
            DictionaryDump.writeMeta(connection, Map.of("schema_version", "0"));
        }

        assertThatThrownBy(() -> DumpPatch.create(base, dump("cur.sqlite", 2, CURRENT_ROWS),
                directory.resolve("patch.sqlite")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("схема 0");
    }

    private Path createPatch(Path base, Path current) throws SQLException, IOException {
        Path patch = directory.resolve("patch.sqlite");
        DumpPatch.create(base, current, patch);
        return patch;
    }

    private Path dump(String name, int version, List<String> inserts) throws SQLException {
        Path file = directory.resolve(name);
        try (Connection connection = DictionaryDump.open(file);
             Statement statement = connection.createStatement()) {
            DictionaryDump.createFullSchema(connection);
            for (String insert : inserts) {
                statement.execute(insert);
            }
            DictionaryDump.writeMeta(connection, Map.of("schema_version", "1", "kind", "full",
                    "dump_version", String.valueOf(version)));
        }
        return file;
    }

    private static void applyPatch(Path dump, Path patch) throws SQLException {
        try (Connection connection = DictionaryDump.open(dump);
             Statement statement = connection.createStatement()) {
            statement.execute("attach database '" + patch + "' as patch");
            statement.execute("begin");
            for (String table : DictionaryDump.CONTENT_TABLES) {
                statement.execute("insert or replace into %1$s select * from patch.%1$s".formatted(table));
                statement.execute("""
                        delete from %1$s where id in
                            (select row_id from patch.deleted where table_name = '%1$s')
                        """.formatted(table));
            }
            statement.execute("""
                    insert or replace into meta select key, value from patch.meta
                    where key = 'dump_version'
                    """);
            statement.execute("commit");
        }
    }

    private static List<Long> ids(Path file, String table) throws SQLException {
        return rows(file, "select id from " + table + " order by id").stream().map(Long::valueOf).toList();
    }

    private static List<String> rows(Path file, String sql) throws SQLException {
        try (Connection connection = DictionaryDump.open(file);
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(sql)) {
            List<String> result = new ArrayList<>();
            int columns = rows.getMetaData().getColumnCount();
            while (rows.next()) {
                List<String> values = new ArrayList<>(columns);
                for (int i = 1; i <= columns; i++) {
                    values.add(rows.getString(i));
                }
                result.add(String.join("|", values));
            }
            return result;
        }
    }

    @Test
    void createReplacesStalePatchFile() throws Exception {
        Path patch = directory.resolve("patch.sqlite");
        Files.writeString(patch, "остаток оборванного прогона");

        DumpPatch.create(dump("base.sqlite", 1, BASE_ROWS), dump("cur.sqlite", 2, CURRENT_ROWS), patch);

        assertThat(ids(patch, "word")).containsExactly(1L, 3L);
    }
}
