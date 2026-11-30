package org.mpashka.vocabulary.android

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.mpashka.vocabulary.dictionary.FoundWord
import org.mpashka.vocabulary.dictionary.OfflineDictionary
import org.mpashka.vocabulary.dictionary.WordCard
import org.mpashka.vocabulary.dictionary.update.DictionaryStore
import org.mpashka.vocabulary.dictionary.update.DictionaryUpdater
import org.mpashka.vocabulary.dictionary.update.HttpDumpServer
import org.mpashka.vocabulary.dictionary.update.InstalledDictionary
import java.nio.file.Path

/**
 * Словарь приложения: одно соединение только на чтение для поиска и карточки и
 * обновление, которое пишет в тот же каталог своими соединениями.
 *
 * @tag:android
 */
class DictionaryRepository(directory: Path) {
    private val driver = BundledSQLiteDriver()
    private val store = DictionaryStore(directory, driver)

    // Соединение SQLite не потокобезопасно — все обращения к нему идут одним потоком.
    private val reader = Dispatchers.IO.limitedParallelism(1)
    private var connection: SQLiteConnection? = null
    private var dictionary: OfflineDictionary? = null

    /** Один на приложение: он же следит, чтобы два обновления не шли сразу. */
    val updater: DictionaryUpdater = DictionaryUpdater(store, HttpDumpServer(DUMP_BASE_URL))

    suspend fun installed(): InstalledDictionary? = withContext(reader) { store.installed() }

    /** Чем кончилась последняя попытка обновления, если она не удалась. */
    suspend fun updateFailure(): String? = withContext(Dispatchers.IO) { store.readFailure() }

    suspend fun search(query: String): List<FoundWord> = withContext(reader) { open().search(query, SEARCH_LIMIT) }

    suspend fun lookupById(id: Long): List<WordCard> = withContext(reader) { open().lookupById(id) }

    /** После подмены файла базы полной выгрузкой прежнее соединение смотрит в старый файл. */
    suspend fun reopen() = withContext(reader) {
        connection?.close()
        connection = null
        dictionary = null
    }

    private fun open(): OfflineDictionary = dictionary ?: OfflineDictionary(
        driver.open(store.dictionaryFile.toString(), SQLITE_OPEN_READONLY)
            .also(DictionaryStore::waitForLocks)
            .also { connection = it },
    ).also { dictionary = it }

    private companion object {
        const val DUMP_BASE_URL = "https://recnik.srpski.pasha-home.ru/android-dump/"
        const val SEARCH_LIMIT = 50
    }
}
