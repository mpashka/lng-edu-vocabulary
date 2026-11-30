package org.mpashka.vocabulary.dictionary.update

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import androidx.sqlite.execSQL
import org.mpashka.vocabulary.dictionary.DumpContract
import org.mpashka.vocabulary.dictionary.readMeta
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Каталог словаря на телефоне: сама база, недокачанные файлы и `ETag` последнего
 * применённого описания выгрузок.
 *
 * @tag:android
 */
class DictionaryStore(val directory: Path, private val driver: BundledSQLiteDriver) {
    val dictionaryFile: Path = directory.resolve("dictionary.sqlite")
    val downloads: Path = directory.resolve("downloads")
    private val etagFile: Path = directory.resolve("manifest.etag")
    private val failureFile: Path = directory.resolve("update-failure.txt")
    private val updateLock = ReentrantLock()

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

    /** Соединение поиска и карточки: обновление базу подменяет целиком, писать в неё поиску незачем. */
    fun openReadOnly(): SQLiteConnection =
        driver.open(dictionaryFile.toString(), SQLITE_OPEN_READONLY).also { waitForLocks(it) }

    /**
     * Обновления каталога идут по одному: работа по расписанию и работа по кнопке — разные
     * работы WorkManager и запускаются независимо, а пишут в одни недокачанные файлы в
     * `downloads` и в `dictionary.sqlite.new` и подменяют одну базу. Второй вызов ждёт первого.
     */
    fun <T> whileUpdating(action: () -> T): T = updateLock.withLock(action)

    fun readEtag(): String? = read(etagFile)

    fun saveEtag(etag: String?) = write(etagFile, etag)

    /** Чем кончилась последняя попытка обновления, если она не удалась; `null` — всё хорошо. */
    fun readFailure(): String? = read(failureFile)

    fun saveFailure(failure: String?) = write(failureFile, failure)

    private fun read(file: Path): String? =
        if (Files.exists(file)) Files.readAllBytes(file).decodeToString() else null

    private fun write(file: Path, text: String?) {
        Files.createDirectories(directory)
        if (text == null) {
            Files.deleteIfExists(file)
        } else {
            Files.write(file, text.encodeToByteArray())
        }
    }

    private companion object {
        /** Обновление пишет в базу, пока интерфейс из неё читает: занятая база — повод подождать, а не ошибка. */
        fun waitForLocks(connection: SQLiteConnection) {
            connection.execSQL("pragma busy_timeout = 5000")
        }
    }
}
