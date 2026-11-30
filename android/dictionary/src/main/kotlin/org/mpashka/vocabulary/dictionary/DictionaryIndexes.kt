package org.mpashka.vocabulary.dictionary

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * Указатели, которых в файле выгрузки нет: телефон строит их сам сразу после скачивания
 * полной выгрузки. Поиск по началу слова идёт обычными указателями по материализованным
 * колонкам; по переводам — FTS5 с разбиением на тройки букв, потому что сайт ищет перевод
 * подстрокой, а не началом слова.
 *
 * @tag:android
 */
object DictionaryIndexes {

    private val INDEXES = listOf(
        "create index word_headword_plain on word (headword_plain)",
        "create index word_headword_latin_plain on word (headword_latin_plain)",
        "create index word_form_form_plain on word_form (form_plain)",
        "create index word_form_form_latin_plain on word_form (form_latin_plain)",
        "create index word_form_word_id on word_form (word_id)",
        "create index sense_word_id on sense (word_id)",
        "create index translation_sense_id on translation (sense_id)",
        "create index example_word_id on example (word_id)",
        "create index word_root_word_id on word_root (word_id)",
        """
        create virtual table translation_fts using fts5(
            text_plain, content = 'translation', content_rowid = 'id', tokenize = 'trigram')
        """,
        "insert into translation_fts (translation_fts) values ('rebuild')",
    )

    /** Принимает только полную выгрузку той схемы, которую приложение понимает. */
    fun create(connection: SQLiteConnection) {
        val meta = connection.readMeta()
        require(meta[DumpContract.META_KIND] == DumpContract.KIND_FULL) {
            "Файл — не полная выгрузка: kind = ${meta[DumpContract.META_KIND]}"
        }
        require(meta[DumpContract.META_SCHEMA_VERSION] == DumpContract.SCHEMA_VERSION.toString()) {
            "Схема выгрузки ${meta[DumpContract.META_SCHEMA_VERSION]}, приложение понимает ${DumpContract.SCHEMA_VERSION}"
        }
        connection.inTransaction {
            INDEXES.forEach(connection::execSQL)
        }
    }
}
