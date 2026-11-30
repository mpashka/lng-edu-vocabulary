package org.mpashka.vocabulary.dictionary.update

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mpashka.vocabulary.dictionary.OfflineDictionary
import org.mpashka.vocabulary.dictionary.TestDumps
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DictionaryUpdaterTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = FakeDumpServer()
    private val store by lazy { DictionaryStore(folder.root.toPath().resolve("phone"), TestDumps.driver) }
    private val updater by lazy { DictionaryUpdater(store, server) }

    @Test
    fun firstRunInstallsFullDumpWithIndexes() {
        server.publishFull(2, TestDumps.VERSION_2)

        update()

        assertEquals(InstalledDictionary(2, 1), store.installed())
        assertEquals(listOf("хлеб"), search("хлеб"))
    }

    @Test
    fun patchChainGivesSameDictionaryAsFullDump() {
        server.publishFull(1, TestDumps.VERSION_1)
        update()
        server.publishFull(2, TestDumps.VERSION_2)
        server.publishPatch(1, 2, TestDumps.PATCH_1_2)

        val plan = update()

        assertEquals(UpdatePlan.ApplyPatches::class, plan::class)
        val expected = TestDumps.full(folder.root.toPath().resolve("expected.sqlite"), 2, TestDumps.VERSION_2)
        assertEquals(TestDumps.contents(expected), TestDumps.contents(store.dictionaryFile))
    }

    @Test
    fun unchangedManifestIsNotDownloadedAgain() {
        server.publishFull(1, TestDumps.VERSION_1)
        update()

        assertEquals(UpdatePlan.UpToDate, updater.check())
        assertEquals("\"1\"", server.lastEtagSent)
    }

    @Test
    fun corruptedFileIsDeletedAndDictionaryStaysAsBefore() {
        server.publishFull(1, TestDumps.VERSION_1)
        update()
        server.publishFull(2, TestDumps.VERSION_2, sha256 = "0".repeat(64))

        assertFailsWith<CorruptedDumpException> { update() }

        assertEquals(InstalledDictionary(1, 1), store.installed())
        assertFalse(Files.list(store.downloads).use { it.findAny().isPresent })
    }

    @Test
    fun brokenDownloadIsResumedFromWhereItStopped() {
        server.publishFull(2, TestDumps.VERSION_2)
        server.breakAfterBytes = 100

        assertFailsWith<IOException> { update() }
        server.breakAfterBytes = null
        update()

        assertEquals(listOf(100L), server.resumedFrom)
        assertEquals(InstalledDictionary(2, 1), store.installed())
    }

    /**
     * Работа по расписанию и работа по кнопке запускаются независимо и приходят в один каталог:
     * файлы `.part`, `dictionary.sqlite.new` и сама база у них одни.
     */
    @Test
    fun twoUpdatesAtOnceGoOneAfterAnother() {
        server.publishFull(2, TestDumps.VERSION_2)
        server.waitForSecondDownload = true
        val failures = Collections.synchronizedList(mutableListOf<Throwable>())

        val both = List(2) { thread { runCatching { update() }.onFailure(failures::add) } }
        both.forEach(Thread::join)

        assertEquals(emptyList(), failures)
        assertEquals(1, server.downloads)
        assertEquals(InstalledDictionary(2, 1), store.installed())
        assertEquals(listOf("хлеб"), search("хлеб"))
    }

    @Test
    fun olderSchemaOnSiteIsRefusedBeforeDownload() {
        server.schemaVersion = 0
        server.publishFull(1, TestDumps.VERSION_1)

        assertEquals(UpdatePlan.DumpOutdated(0), update())

        assertEquals(0, server.downloads)
        assertEquals(null, store.installed())
        assertTrue(store.readFailure().orEmpty().isNotEmpty())
    }

    @Test
    fun pageInsteadOfManifestLeavesDictionaryAsBefore() {
        server.publishFull(1, TestDumps.VERSION_1)
        update()
        server.answerWithPage = true

        assertFailsWith<BadManifestException> { update() }

        assertEquals(InstalledDictionary(1, 1), store.installed())
        assertTrue(store.readFailure().orEmpty().contains("Wi-Fi"))
    }

    @Test
    fun failureIsRememberedUntilTheNextUpdateSucceeds() {
        server.publishFull(1, TestDumps.VERSION_1)
        update()
        assertEquals(null, store.readFailure())
        server.publishFull(2, TestDumps.VERSION_2, sha256 = "0".repeat(64))
        assertFailsWith<CorruptedDumpException> { update() }
        assertTrue(store.readFailure().orEmpty().contains("повреждён"))

        server.publishFull(2, TestDumps.VERSION_2)
        update()

        assertEquals(null, store.readFailure())
    }

    /** Разница от чужой версии уводит обновление на полную выгрузку: полоса на экране не едет назад. */
    @Test
    fun progressOnlyGrowsWhenPatchTurnsIntoFullDump() {
        server.publishFull(1, TestDumps.VERSION_1)
        update()
        server.publishFull(2, TestDumps.VERSION_2)
        server.publishPatch(1, 2, TestDumps.PATCH_1_2, fileBaseVersion = 5)
        val steps = mutableListOf<Pair<Long, Long>>()

        updater.update { downloaded, total -> steps += downloaded to total }

        assertEquals(InstalledDictionary(2, 1), store.installed())
        assertTrue(steps.size > 1, "ход скачивания не сообщался: $steps")
        assertTrue(steps.zipWithNext().all { (a, b) -> b.first >= a.first && b.second >= a.second },
            "скачанное или всего уменьшилось: $steps")
        assertEquals(steps.last().first, steps.last().second, "в конце скачано не всё: $steps")
    }

    private fun update(): UpdatePlan = updater.update { _, _ -> }

    private fun search(query: String): List<String> =
        TestDumps.read(store.dictionaryFile) { connection -> OfflineDictionary(connection).search(query, 10).map { it.headwordPlain } }

    /** Сайт с выгрузками в памяти: ETag описания — номер его версии. */
    private inner class FakeDumpServer : DumpServer {
        private val files = mutableMapOf<String, ByteArray>()
        private var full: FullDump? = null
        private val patches = mutableListOf<PatchDump>()
        private var manifestVersion = 0
        private val secondDownload = CountDownLatch(2)
        var schemaVersion = 1
        var lastEtagSent: String? = null
        var breakAfterBytes: Int? = null
        var answerWithPage = false

        /** Первый скачивающий ждёт второго: так видно, пустили ли их в каталог одновременно. */
        var waitForSecondDownload = false
        val resumedFrom = mutableListOf<Long>()

        private val downloaded = AtomicInteger()
        val downloads: Int
            get() = downloaded.get()

        fun publishFull(version: Int, rows: List<String>, sha256: String? = null) {
            val name = "dict-%04d.sqlite.gz".format(version)
            val file = folder.newFile().toPath().also(Files::delete)
            val bytes = gzip(TestDumps.full(file, version, rows, schemaVersion))
            files[name] = bytes
            full = FullDump(version, name, bytes.size.toLong(), sha256 ?: sha256(bytes))
            manifestVersion++
        }

        /** @param fileBaseVersion версия в самом файле разницы — не та, что в описании, когда разница чужая */
        fun publishPatch(from: Int, to: Int, rows: List<String>, fileBaseVersion: Int = from) {
            val name = "patch-%04d-%04d.sqlite.gz".format(from, to)
            val file = folder.newFile().toPath().also(Files::delete)
            val bytes = gzip(TestDumps.patch(file, fileBaseVersion, to, rows))
            files[name] = bytes
            patches += PatchDump(from, to, name, bytes.size.toLong(), sha256(bytes))
            manifestVersion++
        }

        override fun fetchManifest(previousEtag: String?): ManifestResponse {
            lastEtagSent = previousEtag
            if (answerWithPage) {
                return ManifestResponse.Fetched("<html><body>Войдите в сеть</body></html>", "\"page\"")
            }
            val etag = "\"$manifestVersion\""
            if (previousEtag == etag) {
                return ManifestResponse.NotModified
            }
            val dump = checkNotNull(full)
            val json = """
                {"schemaVersion": $schemaVersion,
                 "full": {"version": ${dump.version}, "file": "${dump.file}", "size": ${dump.size}, "sha256": "${dump.sha256}"},
                 "patches": [${patches.joinToString { """{"from": ${it.from}, "to": ${it.to}, "file": "${it.file}", "size": ${it.size}, "sha256": "${it.sha256}"}""" }}]}
                """
            return ManifestResponse.Fetched(json, etag)
        }

        override fun openFile(fileName: String, offset: Long): DownloadStream {
            downloaded.incrementAndGet()
            secondDownload.countDown()
            if (waitForSecondDownload) {
                secondDownload.await(SECOND_DOWNLOAD_WAIT_MILLIS, TimeUnit.MILLISECONDS)
            }
            if (offset > 0) {
                resumedFrom += offset
            }
            val bytes = checkNotNull(files[fileName]) { "нет файла $fileName" }
            val rest = bytes.copyOfRange(offset.toInt(), bytes.size)
            val limit = breakAfterBytes
            return DownloadStream(offset, if (limit == null) rest.inputStream() else BrokenStream(rest, limit))
        }
    }

    private class BrokenStream(bytes: ByteArray, private val limit: Int) : InputStream() {
        private val input = bytes.inputStream()
        private var read = 0

        override fun read(): Int {
            if (read++ >= limit) throw IOException("связь оборвалась")
            return input.read()
        }
    }

    private companion object {
        const val SECOND_DOWNLOAD_WAIT_MILLIS = 300L

        fun gzip(file: Path): ByteArray {
            val out = ByteArrayOutputStream()
            GZIPOutputStream(out).use { it.write(Files.readAllBytes(file)) }
            return out.toByteArray()
        }

        fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
