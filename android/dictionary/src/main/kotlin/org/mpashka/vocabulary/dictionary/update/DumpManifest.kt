package org.mpashka.vocabulary.dictionary.update

import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException

/**
 * Ответ по адресу описания выгрузок — не описание: страница перехвата Wi-Fi, сообщение об
 * ошибке сервера, обрезанный файл.
 */
class BadManifestException(cause: Throwable) : IOException(
    "Сайт словаря ответил не описанием выгрузок — возможно, Wi-Fi требует входа в сеть", cause)

/**
 * `manifest.json` — описание выгрузок на сайте, docs/specification/dump.md.
 *
 * @tag:android @tag:dump
 */
@Serializable
data class DumpManifest(val schemaVersion: Int, val full: FullDump, val patches: List<PatchDump> = emptyList()) {
    companion object {
        private val JSON = Json { ignoreUnknownKeys = true }

        fun parse(json: String): DumpManifest = try {
            JSON.decodeFromString(serializer(), json)
        } catch (e: SerializationException) {
            throw BadManifestException(e)
        }
    }
}

/** Файл на сайте: имя в каталоге выгрузок, размер и sha256 сжатого файла. */
sealed interface DumpFile {
    val file: String
    val size: Long
    val sha256: String
}

@Serializable
data class FullDump(val version: Int, override val file: String, override val size: Long, override val sha256: String) : DumpFile

@Serializable
data class PatchDump(
    val from: Int,
    val to: Int,
    override val file: String,
    override val size: Long,
    override val sha256: String,
) : DumpFile
