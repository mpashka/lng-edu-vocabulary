package org.mpashka.vocabulary.dictionary.update

import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/** Скачанный файл не совпал с описанием выгрузок по размеру или sha256; файл удалён. */
class CorruptedDumpException(message: String) : IOException(message)

/**
 * Скачивание файла выгрузки в `<имя>.part` с докачкой после обрыва и сверкой с описанием.
 *
 * @tag:android @tag:dump
 */
class DumpDownloader(private val server: DumpServer, private val directory: Path) {

    /**
     * @param onBytes получает число байт, добавившихся к файлу, в том числе докачанных раньше
     * @return сжатый файл, совпавший с описанием по размеру и sha256
     */
    fun download(file: DumpFile, onBytes: (Long) -> Unit): Path {
        Files.createDirectories(directory)
        val part = directory.resolve(file.file + PART_SUFFIX)
        if (Files.exists(part) && Files.size(part) > file.size) {
            Files.delete(part)
        }
        val existing = if (Files.exists(part)) Files.size(part) else 0L
        if (existing < file.size) {
            server.openFile(file.file, existing).use { stream ->
                onBytes(stream.offset)
                FileOutputStream(part.toFile(), stream.offset > 0).use { out ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val read = stream.input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        onBytes(read.toLong())
                    }
                }
            }
        } else {
            onBytes(existing)
        }
        verify(part, file)
        return part
    }

    private fun verify(part: Path, file: DumpFile) {
        val size = Files.size(part)
        if (size != file.size) {
            Files.delete(part)
            throw CorruptedDumpException("Файл обновления ${file.file} повреждён: $size байт вместо ${file.size}")
        }
        val sha256 = sha256(part)
        if (!sha256.equals(file.sha256, ignoreCase = true)) {
            Files.delete(part)
            throw CorruptedDumpException("Файл обновления ${file.file} повреждён: sha256 $sha256 вместо ${file.sha256}")
        }
    }

    companion object {
        private const val PART_SUFFIX = ".part"
        private const val BUFFER_SIZE = 64 * 1024

        fun gunzip(compressed: Path, target: Path) {
            GZIPInputStream(Files.newInputStream(compressed)).use { input ->
                Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING)
            }
        }

        private fun sha256(file: Path): String {
            val digest = MessageDigest.getInstance("SHA-256")
            Files.newInputStream(file).use { input ->
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
