package org.mpashka.vocabulary.dictionary

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * Применение файла разницы к базе телефона — docs/specification/dump.md, «Применение
 * разницы». Сторона сайта, которая разницу считает, — `DumpPatch` в importer.
 *
 * @tag:android @tag:dump
 */
object DumpPatch {

    /** Версия или схема разницы не та, к которой её можно применить; база не тронута. */
    class MismatchException(message: String) : IllegalStateException(message)

    fun apply(connection: SQLiteConnection, patchFile: String) {
        connection.execute("attach database ? as patch", patchFile)
        try {
            connection.inTransaction {
                checkApplicable(connection.readMeta(), connection.readMeta("patch"))
                applyRows(connection)
            }
        } finally {
            connection.execSQL("detach database patch")
        }
    }

    private fun checkApplicable(dictionary: Map<String, String>, patch: Map<String, String>) {
        if (patch[DumpContract.META_KIND] != DumpContract.KIND_PATCH) {
            throw MismatchException("Файл — не разница: kind = ${patch[DumpContract.META_KIND]}")
        }
        if (patch[DumpContract.META_SCHEMA_VERSION] != dictionary[DumpContract.META_SCHEMA_VERSION]) {
            throw MismatchException("Схема разницы ${patch[DumpContract.META_SCHEMA_VERSION]}, " +
                "схема базы ${dictionary[DumpContract.META_SCHEMA_VERSION]}")
        }
        if (patch[DumpContract.META_BASE_VERSION] != dictionary[DumpContract.META_DUMP_VERSION]) {
            throw MismatchException("Разница применяется к версии ${patch[DumpContract.META_BASE_VERSION]}, " +
                "а версия базы ${dictionary[DumpContract.META_DUMP_VERSION]}")
        }
    }

    private fun applyRows(connection: SQLiteConnection) {
        // Указатель по внешнему содержимому удаляет строку только по её прежнему тексту,
        // поэтому старые переводы снимаются с указателя до замены, а новые ставятся после.
        connection.execSQL("""
            insert into translation_fts (translation_fts, rowid, text_plain)
            select 'delete', id, text_plain from translation
            where id in (select id from patch.translation
                         union select row_id from patch.deleted where table_name = 'translation')
            """)
        for (table in DumpContract.CONTENT_TABLES) {
            connection.execSQL("insert or replace into $table select * from patch.$table")
            connection.execSQL("""
                delete from $table
                where id in (select row_id from patch.deleted where table_name = '$table')
                """)
        }
        connection.execSQL("""
            insert into translation_fts (rowid, text_plain) select id, text_plain from patch.translation
            """)
        connection.execSQL("""
            insert or replace into meta select key, value from patch.meta
            where key = '${DumpContract.META_DUMP_VERSION}'
            """)
    }
}
