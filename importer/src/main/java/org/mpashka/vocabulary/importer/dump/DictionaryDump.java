package org.mpashka.vocabulary.importer.dump;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Схема файла выгрузки — контракт с приложением на телефоне. Полная выгрузка и файл
 * разницы устроены одинаково; у разницы есть ещё таблица удалённых строк.
 */
public final class DictionaryDump {

    /** Растёт при любой правке таблиц ниже: разница между разными схемами не считается. */
    public static final int SCHEMA_VERSION = 1;

    public static final String KIND_FULL = "full";
    public static final String KIND_PATCH = "patch";

    public static final String META_SCHEMA_VERSION = "schema_version";
    public static final String META_KIND = "kind";
    public static final String META_DUMP_VERSION = "dump_version";
    public static final String META_BASE_VERSION = "base_version";
    public static final String META_BUILT_AT = "built_at";

    /** Таблицы содержимого. Первичный ключ каждой — {@code id} из Postgres. */
    public static final List<String> CONTENT_TABLES =
            List.of("word", "sense", "translation", "example", "word_form", "word_root");

    // Материализованные колонки (*_plain, *_latin_plain) заменяют то, что бэкенд считает
    // на лету: в SQLite нет translate(), а по вычисляемому значению указатель не построить.
    private static final List<String> CONTENT_TABLES_DDL = List.of("""
            create table word (
                id                    integer primary key,
                headword              text    not null,
                headword_plain        text    not null,
                headword_latin        text    not null,
                part_of_speech        text    not null,
                gender                text,
                status                text    not null,
                homonym_index         integer not null,
                needs_language_review integer not null,
                review_reason         text,
                headword_latin_plain  text    not null
            )""", """
            create table sense (
                id      integer primary key,
                word_id integer not null,
                number  integer,
                ordinal integer not null
            )""", """
            create table translation (
                id         integer primary key,
                sense_id   integer not null,
                text       text    not null,
                ordinal    integer not null,
                text_plain text    not null
            )""", """
            create table example (
                id       integer primary key,
                sense_id integer,
                word_id  integer not null,
                serbian  text    not null,
                russian  text    not null,
                is_idiom integer not null,
                ordinal  integer not null
            )""", """
            create table word_form (
                id               integer primary key,
                word_id          integer not null,
                form             text,
                form_plain       text    not null,
                grammar          text,
                source           text    not null,
                accent_source    text,
                accent_url       text,
                is_preferred     integer not null,
                form_latin_plain text    not null
            )""", """
            create table word_root (
                id         integer primary key,
                word_id    integer not null,
                kind       text    not null,
                value      text    not null,
                note       text,
                source     text    not null,
                source_url text
            )""");

    private static final String META_DDL =
            "create table meta (key text primary key, value text not null)";

    private static final String DELETED_DDL = """
            create table deleted (
                table_name text    not null,
                row_id     integer not null,
                primary key (table_name, row_id)
            )""";

    private DictionaryDump() {
    }

    public static Connection open(Path file) throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + file);
    }

    /**
     * Указателей в файле нет: с ними сжатая выгрузка весит 14,6 МБ, без них — 8,4 МБ, а
     * строит их телефон за секунды, вместе с полнотекстовым указателем по переводам.
     */
    static void createFullSchema(Connection dump) throws SQLException {
        execute(dump, CONTENT_TABLES_DDL);
        execute(dump, List.of(META_DDL));
    }

    static void createPatchSchema(Connection patch) throws SQLException {
        execute(patch, CONTENT_TABLES_DDL);
        execute(patch, List.of(META_DDL, DELETED_DDL));
    }

    public static Map<String, String> readMeta(Path file) throws SQLException {
        try (Connection dump = open(file);
             Statement statement = dump.createStatement();
             ResultSet rows = statement.executeQuery("select key, value from meta order by key")) {
            Map<String, String> meta = new LinkedHashMap<>();
            while (rows.next()) {
                meta.put(rows.getString("key"), rows.getString("value"));
            }
            return meta;
        }
    }

    static void writeMeta(Connection dump, Map<String, String> meta) throws SQLException {
        try (PreparedStatement insert = dump.prepareStatement(
                "insert or replace into meta (key, value) values (?, ?)")) {
            for (Map.Entry<String, String> entry : meta.entrySet()) {
                insert.setString(1, entry.getKey());
                insert.setString(2, entry.getValue());
                insert.addBatch();
            }
            insert.executeBatch();
        }
    }

    private static void execute(Connection connection, List<String> statements) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            for (String sql : statements) {
                statement.execute(sql);
            }
        }
    }
}
