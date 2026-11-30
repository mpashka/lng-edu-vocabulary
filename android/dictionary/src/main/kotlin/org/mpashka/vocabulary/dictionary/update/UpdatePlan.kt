package org.mpashka.vocabulary.dictionary.update

import org.mpashka.vocabulary.dictionary.DumpContract

/**
 * Что делать, чтобы база телефона стала последней версией сайта, — шаги 2–4 раздела
 * «Как приложение обновляется» docs/specification/dump.md.
 *
 * @tag:android @tag:dump
 */
sealed interface UpdatePlan {
    /** Сколько байт предстоит скачать. */
    val downloadSize: Long

    data object UpToDate : UpdatePlan {
        override val downloadSize = 0L
    }

    /**
     * Обновиться нельзя, и это видно до скачивания: схема выгрузки на сайте не та, которую знает
     * приложение. [reason] — что сказать человеку.
     */
    sealed interface Impossible : UpdatePlan {
        val reason: String

        override val downloadSize: Long
            get() = 0L
    }

    /** Схема выгрузки новее, чем понимает приложение. */
    data class AppOutdated(val schemaVersion: Int) : Impossible {
        override val reason = "Словарь на сайте в формате $schemaVersion, это приложение читает " +
            "формат ${DumpContract.SCHEMA_VERSION} — обновите приложение"
    }

    /** Схема выгрузки старее, чем читает приложение: выгрузку на сайте ещё не пересобрали. */
    data class DumpOutdated(val schemaVersion: Int) : Impossible {
        override val reason = "Словарь на сайте пока в формате $schemaVersion, это приложение читает " +
            "формат ${DumpContract.SCHEMA_VERSION} — обновление будет, когда сайт пересоберёт выгрузку"
    }

    data class ApplyPatches(val patches: List<PatchDump>) : UpdatePlan {
        override val downloadSize = patches.sumOf { it.size }
    }

    data class DownloadFull(val dump: FullDump) : UpdatePlan {
        override val downloadSize = dump.size
    }

    companion object {
        fun of(manifest: DumpManifest, installed: InstalledDictionary?): UpdatePlan {
            if (manifest.schemaVersion > DumpContract.SCHEMA_VERSION) {
                return AppOutdated(manifest.schemaVersion)
            }
            if (manifest.schemaVersion < DumpContract.SCHEMA_VERSION) {
                return DumpOutdated(manifest.schemaVersion)
            }
            if (installed == null || installed.schemaVersion != manifest.schemaVersion) {
                return DownloadFull(manifest.full)
            }
            if (installed.dumpVersion == manifest.full.version) {
                return UpToDate
            }
            val chain = cheapestChain(manifest.patches, installed.dumpVersion, manifest.full.version)
            return if (chain != null && chain.sumOf { it.size } < manifest.full.size) {
                ApplyPatches(chain)
            } else {
                DownloadFull(manifest.full)
            }
        }

        /** Номера версий только растут, поэтому кратчайший путь считается одним проходом по возрастанию. */
        private fun cheapestChain(patches: List<PatchDump>, from: Int, to: Int): List<PatchDump>? {
            val cheapest = mutableMapOf(from to emptyList<PatchDump>())
            for (patch in patches.filter { it.from >= from && it.to <= to }.sortedBy { it.from }) {
                val before = cheapest[patch.from] ?: continue
                val candidate = before + patch
                val known = cheapest[patch.to]
                if (known == null || candidate.sumOf { it.size } < known.sumOf { it.size }) {
                    cheapest[patch.to] = candidate
                }
            }
            return cheapest[to]
        }
    }
}

/** Версия базы, которая стоит на телефоне, — из её таблицы `meta`. */
data class InstalledDictionary(val dumpVersion: Int, val schemaVersion: Int)
