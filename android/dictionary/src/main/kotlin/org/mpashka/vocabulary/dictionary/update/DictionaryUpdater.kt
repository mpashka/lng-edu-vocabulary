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

    fun interface Progress {
        fun onProgress(downloaded: Long, total: Long)
    }

    /** Что сайт предлагает сделать с базой телефона. Ничего не скачивает. */
    fun check(): UpdatePlan = pending().plan

    /**
     * Приводит базу телефона к последней версии сайта и возвращает план, по которому
     * действовала: [UpdatePlan.Impossible] называет причину, по которой обновления не было.
     * Двух обновлений сразу не бывает — второй вызов ждёт первого и сверяется с сайтом заново.
     *
     * Чем кончилась попытка, остаётся в каталоге словаря ([DictionaryStore.readFailure]):
     * обновление по расписанию человек не видит, а про его отказ знать должен.
     */
    fun update(progress: Progress): UpdatePlan = store.whileUpdating {
        val plan = try {
            val update = pending()
            apply(update, progress)
            update.plan
        } catch (e: Exception) {
            store.saveFailure(e.message ?: "Обновить словарь не удалось: ${e::class.simpleName}")
            throw e
        }
        store.saveFailure(if (plan is UpdatePlan.Impossible) plan.reason else null)
        plan
    }

    private fun apply(update: PendingUpdate, progress: Progress) {
        val downloaded = DownloadCount(progress)
        when (val plan = update.plan) {
            UpdatePlan.UpToDate, is UpdatePlan.Impossible -> return
            is UpdatePlan.ApplyPatches -> try {
                applyPatches(plan, downloaded)
            } catch (_: DumpPatch.MismatchException) {
                // База телефона ушла от той, к которой сайт считал разницу; договор велит
                // взять полную выгрузку.
                installFull(UpdatePlan.DownloadFull(checkNotNull(update.manifest).full), downloaded)
            }
            is UpdatePlan.DownloadFull -> installFull(plan, downloaded)
        }
        store.saveEtag(update.etag)
    }

    /**
     * Счёт скачанного за всё обновление. Откат с цепочки разниц на полную выгрузку добавляет к
     * прежнему счёту, а не начинает заново: иначе полоса на экране уезжает назад.
     */
    private class DownloadCount(private val progress: Progress) {
        private var done = 0L
        private var total = 0L

        fun expect(bytes: Long) {
            total += bytes
        }

        fun add(bytes: Long) {
            done += bytes
            progress.onProgress(done, total)
        }
    }

    /**
     * @param manifest `null`, когда сайт ответил «описание не менялось»
     * @param etag метка описания — запоминается, только когда обновление прошло целиком
     */
    private data class PendingUpdate(val plan: UpdatePlan, val manifest: DumpManifest?, val etag: String?)

    private fun pending(): PendingUpdate {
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

    private fun applyPatches(plan: UpdatePlan.ApplyPatches, downloaded: DownloadCount) {
        downloaded.expect(plan.downloadSize)
        for (patch in plan.patches) {
            val compressed = downloader.download(patch, downloaded::add)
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

    private fun installFull(plan: UpdatePlan.DownloadFull, downloaded: DownloadCount) {
        downloaded.expect(plan.downloadSize)
        val compressed = downloader.download(plan.dump, downloaded::add)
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
