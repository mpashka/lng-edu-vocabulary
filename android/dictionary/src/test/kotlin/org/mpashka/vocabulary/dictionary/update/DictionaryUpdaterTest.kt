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
import java.util.zip.GZIPOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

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

        val pending = updater.check()
        updater.apply(pending) { _, _ -> }

        assertEquals(UpdatePlan.ApplyPatches::class, pending.plan::class)
        val expected = TestDumps.full(folder.root.toPath().resolve("expected.sqlite"), 2, TestDumps.VERSION_2)
        assertEquals(TestDumps.contents(expected), TestDumps.contents(store.dictionaryFile))
    }

    @Test
    fun unchangedManifestIsNotDownloadedAgain() {
        server.publishFull(1, TestDumps.VERSION_1)
        update()

        assertEquals(UpdatePlan.UpToDate, updater.check().plan)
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

    private fun update() {
        updater.apply(updater.check()) { _, _ -> }
    }

    private fun search(query: String): List<String> =
        TestDumps.read(store.dictionaryFile) { connection -> OfflineDictionary(connection).search(query, 10).map { it.headwordPlain } }

    /** Сайт с выгрузками в памяти: ETag описания — номер его версии. */
    private inner class FakeDumpServer : DumpServer {
        private val files = mutableMapOf<String, ByteArray>()
        private var full: FullDump? = null
        private val patches = mutableListOf<PatchDump>()
        private var manifestVersion = 0
        var lastEtagSent: String? = null
        var breakAfterBytes: Int? = null
        val resumedFrom = mutableListOf<Long>()

        fun publishFull(version: Int, rows: List<String>, sha256: String? = null) {
            val name = "dict-%04d.sqlite.gz".format(version)
            val bytes = gzip(TestDumps.full(folder.newFile().toPath().also(Files::delete), version, rows))
            files[name] = bytes
            full = FullDump(version, name, bytes.size.toLong(), sha256 ?: sha256(bytes))
            manifestVersion++
        }

        fun publishPatch(from: Int, to: Int, rows: List<String>) {
            val name = "patch-%04d-%04d.sqlite.gz".format(from, to)
            val bytes = gzip(TestDumps.patch(folder.newFile().toPath().also(Files::delete), from, to, rows))
            files[name] = bytes
            patches += PatchDump(from, to, name, bytes.size.toLong(), sha256(bytes))
            manifestVersion++
        }

        override fun fetchManifest(previousEtag: String?): ManifestResponse {
            lastEtagSent = previousEtag
            val etag = "\"$manifestVersion\""
            if (previousEtag == etag) {
                return ManifestResponse.NotModified
            }
            val dump = checkNotNull(full)
            val json = """
                {"schemaVersion": 1,
                 "full": {"version": ${dump.version}, "file": "${dump.file}", "size": ${dump.size}, "sha256": "${dump.sha256}"},
                 "patches": [${patches.joinToString { """{"from": ${it.from}, "to": ${it.to}, "file": "${it.file}", "size": ${it.size}, "sha256": "${it.sha256}"}""" }}]}
                """
            return ManifestResponse.Fetched(json, etag)
        }

        override fun openFile(fileName: String, offset: Long): DownloadStream {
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
        fun gzip(file: Path): ByteArray {
            val out = ByteArrayOutputStream()
            GZIPOutputStream(out).use { it.write(Files.readAllBytes(file)) }
            return out.toByteArray()
        }

        fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
