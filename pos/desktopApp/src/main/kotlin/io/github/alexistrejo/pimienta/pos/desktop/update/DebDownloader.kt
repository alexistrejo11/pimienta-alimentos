package io.github.alexistrejo.pimienta.pos.desktop.update

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/** Downloads a release .deb from a pre-signed URL into the register data directory. */
class DebDownloader(
    private val client: OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.MINUTES)
            .build(),
) {
    fun download(url: String, targetFile: Path): Result<Path> =
        runCatching {
            if (url.isBlank()) error("URL de descarga vacía.")
            targetFile.parent?.let { Files.createDirectories(it) }
            Files.deleteIfExists(targetFile)
            val response = client.newCall(Request.Builder().url(url).get().build()).execute()
            response.use {
                if (!it.isSuccessful) {
                    throw IOException("Descarga fallida (${it.code}).")
                }
                val body = it.body ?: throw IOException("Respuesta de descarga vacía.")
                body.byteStream().use { input ->
                    Files.newOutputStream(targetFile).use { output -> input.copyTo(output) }
                }
            }
            if (!Files.exists(targetFile) || Files.size(targetFile) <= 0L) {
                throw IOException("Paquete descargado vacío.")
            }
            targetFile
        }
}
