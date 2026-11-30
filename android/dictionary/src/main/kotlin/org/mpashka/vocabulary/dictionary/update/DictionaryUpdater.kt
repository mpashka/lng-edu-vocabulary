package org.mpashka.vocabulary.dictionary.update

import org.mpashka.vocabulary.dictionary.DictionaryIndexes
import org.mpashka.vocabulary.dictionary.DumpPatch
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Обновление базы телефона с сайта по договору docs/specification/dump.md и диаграмме
 * dump-update.puml. Пока обновление идёт, прежняя база остаётся целой: разница применяется
 * одной транзакцией, полная выгрузка готовится в отдельном файле и подменяет базу целиком.
 *
 * @tag:android @tag:dump
 */
class DictionaryUpdater(private val store: DictionaryStore, private val server: DumpServer) {

    private val downloader = DumpDownloader(server, store.downloads)

    /**
     * @param manifest `null`, когда сайт ответил «описание не менялось»
     * @param etag метка описания — запоминается, только когда обновление прошло целиком
     */
    data class PendingUpdate(val plan: UpdatePlan, val manifest: DumpManifest?, val etag: String?)

    fun interface Progress {
        fun onProgress(downloaded: Long, total: Long)
    }

    fun check(): PendingUpdate {
        val installed = store.installed()
        val previousEtag = installed?.let { store.readEtag() }
        return when (val response = server.fetchManifest(previousEtag)) {
            ManifestResponse.NotModified -> PendingUpdate(UpdatePlan.UpToDate, null, previousEtag)
            is ManifestResponse.Fetched -> {
                val manifest = DumpManifest.parse(response.json)
                val plan = UpdatePlan.of(manifest, installed)
                if (plan == UpdatePlan.UpToDate) {
                    store.saveEtag(response.etag)
                }
                PendingUpdate(plan, manifest, response.etag)
            }
        }
    }

    fun apply(update: PendingUpdate, progress: Progress) {
        when (val plan = update.plan) {
            UpdatePlan.UpToDate, is UpdatePlan.AppOutdated -> return
            is UpdatePlan.ApplyPatches -> try {
                applyPatches(plan, progress)
            } catch (_: DumpPatch.MismatchException) {
                // База телефона ушла от той, к которой сайт считал разницу; договор велит
                // взять полную выгрузку.
                installFull(UpdatePlan.DownloadFull(checkNotNull(update.manifest).full), progress)
            }
            is UpdatePlan.DownloadFull -> installFull(plan, progress)
        }
        store.saveEtag(update.etag)
    }

    private fun applyPatches(plan: UpdatePlan.ApplyPatches, progress: Progress) {
        var downloaded = 0L
        for (patch in plan.patches) {
            val compressed = downloader.download(patch) {
                downloaded += it
                progress.onProgress(downloaded, plan.downloadSize)
            }
            val patchFile = store.downloads.resolve(patch.file.removeSuffix(GZ_SUFFIX))
            DumpDownloader.gunzip(compressed, patchFile)
            Files.delete(compressed)
            try {
                store.open(store.dictionaryFile).use { DumpPatch.apply(it, patchFile.toString()) }
            } finally {
                Files.delete(patchFile)
            }
        }
    }

    private fun installFull(plan: UpdatePlan.DownloadFull, progress: Progress) {
        var downloaded = 0L
        val compressed = downloader.download(plan.dump) {
            downloaded += it
            progress.onProgress(downloaded, plan.downloadSize)
        }
        val prepared = store.directory.resolve(store.dictionaryFile.fileName.toString() + ".new")
        DumpDownloader.gunzip(compressed, prepared)
        Files.delete(compressed)
        store.open(prepared).use(DictionaryIndexes::create)
        Files.move(prepared, store.dictionaryFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    private companion object {
        const val GZ_SUFFIX = ".gz"
    }
}
