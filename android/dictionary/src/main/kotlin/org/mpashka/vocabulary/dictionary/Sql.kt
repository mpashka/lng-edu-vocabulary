package org.mpashka.vocabulary.dictionary

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.execSQL

internal fun SQLiteStatement.bindAll(arguments: List<Any?>) {
    arguments.forEachIndexed { i, value ->
        val index = i + 1
        when (value) {
            null -> bindNull(index)
            is String -> bindText(index, value)
            is Long -> bindLong(index, value)
            is Int -> bindLong(index, value.toLong())
            else -> throw IllegalArgumentException("Параметр SQL типа ${value::class} не поддержан: $value")
        }
    }
}

internal fun <T> SQLiteConnection.query(sql: String, vararg arguments: Any?, row: (SQLiteStatement) -> T): List<T> =
    prepare(sql).use { statement ->
        statement.bindAll(arguments.toList())
        buildList {
            while (statement.step()) {
                add(row(statement))
            }
        }
    }

internal fun SQLiteStatement.getTextOrNull(column: Int): String? = if (isNull(column)) null else getText(column)

internal fun SQLiteStatement.getIntOrNull(column: Int): Int? = if (isNull(column)) null else getLong(column).toInt()

internal fun SQLiteConnection.execute(sql: String, vararg arguments: Any?) {
    prepare(sql).use { statement ->
        statement.bindAll(arguments.toList())
        statement.step()
    }
}

internal fun SQLiteConnection.readMeta(schema: String = "main"): Map<String, String> =
    query("select key, value from $schema.meta") { it.getText(0) to it.getText(1) }.toMap()

internal fun <T> SQLiteConnection.inTransaction(body: () -> T): T {
    execSQL("begin immediate")
    try {
        val result = body()
        execSQL("commit")
        return result
    } catch (e: Throwable) {
        execSQL("rollback")
        throw e
    }
}
