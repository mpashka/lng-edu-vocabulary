package org.mpashka.vocabulary.dictionary

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.nio.file.Path

/** Файлы выгрузки для тестов — по таблицам из docs/specification/dump.md, без сети и живой выгрузки. */
object TestDumps {
    val driver = BundledSQLiteDriver()

    private val CONTENT_DDL = listOf(
        """create table word (id integer primary key, headword text not null, headword_plain text not null,
            headword_latin text not null, part_of_speech text not null, gender text, status text not null,
            homonym_index integer not null, needs_language_review integer not null, review_reason text,
            headword_latin_plain text not null)""",
        "create table sense (id integer primary key, word_id integer not null, number integer, ordinal integer not null)",
        """create table translation (id integer primary key, sense_id integer not null, text text not null,
            ordinal integer not null, text_plain text not null)""",
        """create table example (id integer primary key, sense_id integer, word_id integer not null,
            serbian text not null, russian text not null, is_idiom integer not null, ordinal integer not null)""",
        """create table word_form (id integer primary key, word_id integer not null, form text,
            form_plain text not null, grammar text, source text not null, accent_source text, accent_url text,
            is_preferred integer not null, form_latin_plain text not null)""",
        """create table word_root (id integer primary key, word_id integer not null, kind text not null,
            value text not null, note text, source text not null, source_url text)""",
        "create table meta (key text primary key, value text not null)",
    )

    /** Версия 1: «вода» с формой «воде», «во̏д» с формой «вода», «ку̏ћа» — «дом». */
    val VERSION_1 = listOf(
        "insert into word values (1, 'во̀да', 'вода', 'vòda', 'NOUN', 'FEMININE', 'IMPORTED', 1, 0, null, 'voda')",
        "insert into word values (2, 'ку̏ћа', 'кућа', 'kȕća', 'NOUN', 'FEMININE', 'IMPORTED', 1, 0, null, 'kuća')",
        "insert into word values (4, 'во̏д', 'вод', 'vȍd', 'NOUN', 'MASCULINE', 'IMPORTED', 1, 0, null, 'vod')",
        "insert into sense values (10, 1, null, 1)",
        "insert into sense values (20, 2, null, 1)",
        "insert into sense values (40, 4, null, 1)",
        "insert into translation values (100, 10, 'вода́', 1, 'вода')",
        "insert into translation values (200, 20, 'дом', 1, 'дом')",
        "insert into translation values (201, 20, 'жили́ще', 2, 'жилище')",
        "insert into translation values (400, 40, 'взвод', 1, 'взвод')",
        "insert into example values (500, 10, 1, 'пити воду', 'пить воду', 0, 1)",
        "insert into word_form values (1000, 1, 'во̀де', 'воде', 'gen.sg', 'SOURCE_DICTIONARY', null, null, 1, 'vode')",
        "insert into word_form values (4000, 4, null, 'вода', 'gen.sg', 'RULES', null, null, 1, 'voda')",
    )

    /** Версия 2: у «воды» поменялся статус, «кућа» удалена, добавлен «хле̏б». */
    val VERSION_2 = listOf(
        "insert into word values (1, 'во̀да', 'вода', 'vòda', 'NOUN', 'FEMININE', 'COMPLETE', 1, 0, null, 'voda')",
        "insert into word values (3, 'хле̏б', 'хлеб', 'hlȅb', 'NOUN', 'MASCULINE', 'IMPORTED', 1, 0, null, 'hleb')",
        "insert into word values (4, 'во̏д', 'вод', 'vȍd', 'NOUN', 'MASCULINE', 'IMPORTED', 1, 0, null, 'vod')",
        "insert into sense values (10, 1, null, 1)",
        "insert into sense values (30, 3, null, 1)",
        "insert into sense values (40, 4, null, 1)",
        "insert into translation values (100, 10, 'вода́', 1, 'вода')",
        "insert into translation values (300, 30, 'хлеб', 1, 'хлеб')",
        "insert into translation values (400, 40, 'взвод', 1, 'взвод')",
        "insert into example values (500, 10, 1, 'пити воду', 'пить воду', 0, 1)",
        "insert into word_form values (1000, 1, 'во̀де', 'воде', 'gen.sg', 'SOURCE_DICTIONARY', null, null, 1, 'vode')",
        "insert into word_form values (4000, 4, null, 'вода', 'gen.sg', 'RULES', null, null, 1, 'voda')",
    )

    /** Разница от версии 1 к версии 2 — посчитана руками по двум спискам выше. */
    val PATCH_1_2 = listOf(
        VERSION_2[0],
        VERSION_2[1],
        VERSION_2[4],
        VERSION_2[7],
        "insert into deleted values ('word', 2)",
        "insert into deleted values ('sense', 20)",
        "insert into deleted values ('translation', 200)",
        "insert into deleted values ('translation', 201)",
    )

    fun full(file: Path, version: Int, rows: List<String>, schemaVersion: Int = DumpContract.SCHEMA_VERSION): Path {
        write(file, rows, CONTENT_DDL, mapOf("schema_version" to "$schemaVersion", "kind" to "full", "dump_version" to "$version"))
        return file
    }

    fun patch(file: Path, baseVersion: Int, version: Int, rows: List<String>): Path {
        write(file, rows, CONTENT_DDL + "create table deleted (table_name text not null, row_id integer not null)",
            mapOf("schema_version" to "${DumpContract.SCHEMA_VERSION}", "kind" to "patch",
                "dump_version" to "$version", "base_version" to "$baseVersion"))
        return file
    }

    /** Полная выгрузка с указателями — такой, какой её делает телефон после скачивания. */
    fun installed(file: Path, version: Int, rows: List<String>): Path {
        full(file, version, rows)
        driver.open(file.toString()).use(DictionaryIndexes::create)
        return file
    }

    fun <T> read(file: Path, body: (SQLiteConnection) -> T): T = driver.open(file.toString()).use(body)

    fun contents(file: Path): Map<String, List<List<String?>>> = read(file) { connection ->
        (DumpContract.CONTENT_TABLES + "meta").associateWith { table ->
            connection.query("select * from $table order by 1") { row ->
                (0 until row.getColumnCount()).map { row.getTextOrNull(it) }
            }
        }
    }

    private fun write(file: Path, rows: List<String>, ddl: List<String>, meta: Map<String, String>) {
        driver.open(file.toString()).use { connection ->
            ddl.forEach(connection::execSQL)
            rows.forEach(connection::execSQL)
            meta.forEach { (key, value) -> connection.execute("insert into meta values (?, ?)", key, value) }
        }
    }
}
