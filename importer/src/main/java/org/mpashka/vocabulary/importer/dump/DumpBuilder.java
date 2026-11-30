package org.mpashka.vocabulary.importer.dump;

import org.mpashka.vocabulary.core.Serbian;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.UnaryOperator;

/** Собирает полную выгрузку из Postgres. */
final class DumpBuilder {

    private static final int BATCH_SIZE = 10_000;

    /** Колонка, которой в Postgres нет: считается из другой колонки той же строки. */
    private record DerivedColumn(String name, String sourceColumn, UnaryOperator<String> derive) {
    }

    private record TableCopy(String table, String select, List<DerivedColumn> derived) {
    }

    // Ярлык `.lat` носит латинская запись заглавного слова — она уже есть в word.headword_latin.
    private static final List<TableCopy> COPIES = List.of(
            new TableCopy("word", """
                    select id, headword, headword_plain, headword_latin,
                           part_of_speech::text, gender::text, status::text, homonym_index,
                           needs_language_review, review_reason
                    from word
                    """, List.of(new DerivedColumn("headword_latin_plain", "headword_latin",
                    DumpBuilder::toPlain))),
            new TableCopy("sense", "select id, word_id, number, ordinal from sense", List.of()),
            new TableCopy("translation", "select id, sense_id, text, ordinal from translation",
                    List.of(new DerivedColumn("text_plain", "text", DumpBuilder::toPlain))),
            new TableCopy("example", """
                    select id, sense_id, word_id, serbian, russian, is_idiom, ordinal from example
                    """, List.of()),
            new TableCopy("word_form", """
                    select id, word_id, form, form_plain, grammar, source::text,
                           accent_source::text, accent_url, is_preferred
                    from word_form
                    where coalesce(grammar, '') not like '%.lat'
                    """, List.of(new DerivedColumn("form_latin_plain", "form_plain",
                    DumpBuilder::toLatinPlain))),
            new TableCopy("word_root", """
                    select id, word_id, kind::text, value, note, source::text, source_url
                    from word_root
                    """, List.of()));

    private DumpBuilder() {
    }

    /**
     * Пишет выгрузку во временный файл рядом и переименовывает его в {@code file} только
     * целиком собранным: оборванная сборка не должна оставить файл, похожий на версию.
     *
     * @return число строк по таблицам
     */
    static Map<String, Integer> build(Connection postgres, Path file, int dumpVersion)
            throws SQLException, IOException {
        Path partial = file.resolveSibling(file.getFileName() + ".part");
        Files.deleteIfExists(partial);
        // Все таблицы читаются из одного снимка базы, иначе правка посреди сборки
        // даст перевод без значения.
        postgres.setAutoCommit(false);
        postgres.setReadOnly(true);
        postgres.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
        Map<String, Integer> rows = new LinkedHashMap<>();
        try (Connection dump = DictionaryDump.open(partial)) {
            try (Statement statement = dump.createStatement()) {
                statement.execute("pragma journal_mode = off");
                statement.execute("pragma synchronous = off");
            }
            dump.setAutoCommit(false);
            DictionaryDump.createFullSchema(dump);
            for (TableCopy copy : COPIES) {
                rows.put(copy.table(), copy(postgres, dump, copy));
            }
            DictionaryDump.writeMeta(dump, meta(dumpVersion, rows));
            dump.commit();
            dump.setAutoCommit(true);
            try (Statement statement = dump.createStatement()) {
                statement.execute("vacuum");
            }
        } finally {
            postgres.rollback();
        }
        Files.move(partial, file, StandardCopyOption.ATOMIC_MOVE);
        return rows;
    }

    private static Map<String, String> meta(int dumpVersion, Map<String, Integer> rows) {
        Map<String, String> meta = new LinkedHashMap<>();
        meta.put(DictionaryDump.META_SCHEMA_VERSION, String.valueOf(DictionaryDump.SCHEMA_VERSION));
        meta.put(DictionaryDump.META_KIND, DictionaryDump.KIND_FULL);
        meta.put(DictionaryDump.META_DUMP_VERSION, String.valueOf(dumpVersion));
        meta.put(DictionaryDump.META_BUILT_AT, Instant.now().toString());
        rows.forEach((table, count) -> meta.put("rows." + table, String.valueOf(count)));
        return meta;
    }

    private static int copy(Connection postgres, Connection dump, TableCopy copy) throws SQLException {
        try (Statement select = postgres.createStatement()) {
            select.setFetchSize(BATCH_SIZE);
            try (ResultSet source = select.executeQuery(copy.select())) {
                List<String> columns = columnNames(source.getMetaData());
                int stored = columns.size();
                copy.derived().forEach(derived -> columns.add(derived.name()));
                String insert = "insert into %s (%s) values (%s)".formatted(copy.table(),
                        String.join(", ", columns), "?, ".repeat(columns.size() - 1) + "?");
                try (PreparedStatement target = dump.prepareStatement(insert)) {
                    int count = 0;
                    while (source.next()) {
                        for (int i = 1; i <= stored; i++) {
                            target.setObject(i, source.getObject(i));
                        }
                        int parameter = stored;
                        for (DerivedColumn derived : copy.derived()) {
                            String value = source.getString(derived.sourceColumn());
                            target.setString(++parameter, value == null ? null : derived.derive().apply(value));
                        }
                        target.addBatch();
                        if (++count % BATCH_SIZE == 0) {
                            target.executeBatch();
                        }
                    }
                    target.executeBatch();
                    return count;
                }
            }
        }
    }

    private static List<String> columnNames(ResultSetMetaData metaData) throws SQLException {
        List<String> names = new ArrayList<>(metaData.getColumnCount());
        for (int i = 1; i <= metaData.getColumnCount(); i++) {
            names.add(metaData.getColumnLabel(i));
        }
        return names;
    }

    private static String toPlain(String text) {
        return Serbian.stripCombiningAccents(text).toLowerCase(Locale.ROOT);
    }

    private static String toLatinPlain(String cyrillicPlain) {
        return Serbian.toLatin(cyrillicPlain).toLowerCase(Locale.ROOT);
    }
}
