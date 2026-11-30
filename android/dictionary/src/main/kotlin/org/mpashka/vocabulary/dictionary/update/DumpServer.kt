package org.mpashka.vocabulary.dictionary.update

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI

/**
 * Сайт с выгрузками. Шов ради тестов: они подменяют сеть, а не трогают её.
 *
 * @tag:android @tag:dump
 */
interface DumpServer {
    fun fetchManifest(previousEtag: String?): ManifestResponse

    /**
     * Открывает файл каталога выгрузок с позиции [offset]. Сервер вправе докачку не
     * поддержать — тогда [DownloadStream.offset] равен нулю и файл идёт с начала.
     */
    fun openFile(fileName: String, offset: Long): DownloadStream
}

sealed interface ManifestResponse {
    data object NotModified : ManifestResponse

    data class Fetched(val json: String, val etag: String?) : ManifestResponse
}

class DownloadStream(val offset: Long, val input: InputStream) : AutoCloseable by input

/** @tag:android @tag:dump */
class HttpDumpServer(private val baseUrl: String) : DumpServer {

    override fun fetchManifest(previousEtag: String?): ManifestResponse {
        val connection = connect(MANIFEST)
        previousEtag?.let { connection.setRequestProperty("If-None-Match", it) }
        return when (val status = connection.responseCode) {
            HttpURLConnection.HTTP_NOT_MODIFIED -> ManifestResponse.NotModified.also { connection.disconnect() }
            HttpURLConnection.HTTP_OK -> ManifestResponse.Fetched(
                connection.inputStream.use { it.readBytes().decodeToString() }, connection.getHeaderField("ETag"))
            else -> throw unexpected(connection, MANIFEST, status)
        }
    }

    override fun openFile(fileName: String, offset: Long): DownloadStream {
        val connection = connect(fileName)
        if (offset > 0) {
            connection.setRequestProperty("Range", "bytes=$offset-")
        }
        return when (val status = connection.responseCode) {
            HttpURLConnection.HTTP_PARTIAL -> DownloadStream(offset, connection.inputStream)
            HttpURLConnection.HTTP_OK -> DownloadStream(0, connection.inputStream)
            else -> throw unexpected(connection, fileName, status)
        }
    }

    private fun connect(fileName: String): HttpURLConnection =
        (URI(baseUrl).resolve(fileName).toURL().openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MILLIS
            readTimeout = TIMEOUT_MILLIS
            // Сжатый файл должен прийти байт в байт: его sha256 сверяется с описанием.
            setRequestProperty("Accept-Encoding", "identity")
        }

    private fun unexpected(connection: HttpURLConnection, fileName: String, status: Int): IOException {
        connection.disconnect()
        return IOException("Сайт словаря ответил $status на ${URI(baseUrl).resolve(fileName)}")
    }

    private companion object {
        const val MANIFEST = "manifest.json"
        const val TIMEOUT_MILLIS = 30_000
    }
}
