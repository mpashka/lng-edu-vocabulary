package org.mpashka.vocabulary.dictionary.update

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.execSQL
import org.mpashka.vocabulary.dictionary.DumpContract
import org.mpashka.vocabulary.dictionary.readMeta
import java.nio.file.Files
import java.nio.file.Path

/**
 * Каталог словаря на телефоне: сама база, недокачанные файлы и `ETag` последнего
 * применённого описания выгрузок.
 *
 * @tag:android
 */
class DictionaryStore(val directory: Path, private val driver: SQLiteDriver) {
    val dictionaryFile: Path = directory.resolve("dictionary.sqlite")
    val downloads: Path = directory.resolve("downloads")
    private val etagFile: Path = directory.resolve("manifest.etag")

    fun installed(): InstalledDictionary? {
        if (!Files.exists(dictionaryFile)) {
            return null
        }
        val meta = open(dictionaryFile).use { it.readMeta() }
        return InstalledDictionary(
            meta.getValue(DumpContract.META_DUMP_VERSION).toInt(),
            meta.getValue(DumpContract.META_SCHEMA_VERSION).toInt(),
        )
    }

    fun open(file: Path): SQLiteConnection = driver.open(file.toString()).also { waitForLocks(it) }

    fun readEtag(): String? = if (Files.exists(etagFile)) Files.readAllBytes(etagFile).decodeToString() else null

    fun saveEtag(etag: String?) {
        Files.createDirectories(directory)
        if (etag == null) {
            Files.deleteIfExists(etagFile)
        } else {
            Files.write(etagFile, etag.encodeToByteArray())
        }
    }

    companion object {
        /** Обновление пишет в базу, пока интерфейс из неё читает: занятая база — повод подождать, а не ошибка. */
        fun waitForLocks(connection: SQLiteConnection) {
            connection.execSQL("pragma busy_timeout = 5000")
        }
    }
}
