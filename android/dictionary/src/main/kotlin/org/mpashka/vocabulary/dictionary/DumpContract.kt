package org.mpashka.vocabulary.dictionary

/**
 * Договор с сайтом о файле выгрузки — docs/specification/dump.md. Сторона сайта —
 * `DictionaryDump` в importer; меняются вместе.
 *
 * @tag:android @tag:dump
 */
object DumpContract {
    const val SCHEMA_VERSION = 1

    const val KIND_FULL = "full"
    const val KIND_PATCH = "patch"

    const val META_SCHEMA_VERSION = "schema_version"
    const val META_KIND = "kind"
    const val META_DUMP_VERSION = "dump_version"
    const val META_BASE_VERSION = "base_version"

    val CONTENT_TABLES = listOf("word", "sense", "translation", "example", "word_form", "word_root")
}
