package org.mpashka.vocabulary.dictionary.update

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mpashka.vocabulary.dictionary.DictionaryBusyException
import org.mpashka.vocabulary.dictionary.OfflineDictionary
import org.mpashka.vocabulary.dictionary.TestDumps
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Поиск идёт по тому же файлу, в который пишет обновление, и тем же соединением только на
 * чтение, каким его открывает приложение. Ожидание блокировки укорочено: тест проверяет, чем
 * ожидание кончится, а не сколько оно длится.
 */
class SearchUnderUpdateTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val store by lazy {
        DictionaryStore(folder.root.toPath().resolve("phone"), TestDumps.driver, busyTimeoutMillis = 100)
    }

    private val dictionary by lazy {
        Files.createDirectories(store.directory)
        TestDumps.installed(store.dictionaryFile, 1, TestDumps.VERSION_1)
        OfflineDictionary(store.openReadOnly())
    }

    @Test
    fun searchSaysDictionaryIsBusyWhileUpdateHoldsIt() {
        assertEquals(listOf("вода", "вод"), dictionary.search("вода", 10).map { it.headwordPlain })

        store.open(store.dictionaryFile).use { writer ->
            holdDictionary(writer)

            assertFailsWith<DictionaryBusyException> { dictionary.search("вода", 10) }
            assertFailsWith<DictionaryBusyException> { dictionary.lookupById(1) }

            writer.execSQL("commit")
        }

        assertEquals(listOf("вода", "вод"), dictionary.search("вода", 10).map { it.headwordPlain })
    }

    /** Версию базы спрашивает и интерфейс: занятая база — та же занятая база, а не отказ сайта. */
    @Test
    fun installedVersionSaysDictionaryIsBusyWhileUpdateHoldsIt() {
        dictionary
        assertEquals(InstalledDictionary(1, 1), store.installed())

        store.open(store.dictionaryFile).use { writer ->
            holdDictionary(writer)

            assertFailsWith<DictionaryBusyException> { store.installed() }

            writer.execSQL("commit")
        }
    }

    @Test
    fun emptyRecordOfFailureIsNoFailure() {
        Files.createDirectories(store.directory)
        store.saveFailure("Сайт словаря недоступен")
        assertEquals("Сайт словаря недоступен", store.readFailure())

        Files.write(store.directory.resolve("update-failure.txt"), ByteArray(0))

        assertEquals(null, store.readFailure())
    }

    /**
     * Запись занимает базу целиком, когда ей не хватает страниц в памяти, — так ведёт себя
     * применение большой разницы. Страницы кончаются на первой же записи при `cache_size = 1`.
     */
    private fun holdDictionary(writer: SQLiteConnection) {
        writer.execSQL("pragma cache_size = 1")
        writer.execSQL("begin immediate")
        repeat(200) { writer.execSQL("insert into word_root values ($it, 1, 'RUSSIAN', 'вода $it', null, 'RULES', null)") }
    }
}
