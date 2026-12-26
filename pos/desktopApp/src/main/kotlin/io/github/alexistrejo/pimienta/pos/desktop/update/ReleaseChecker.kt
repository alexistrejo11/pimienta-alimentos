package io.github.alexistrejo.pimienta.pos.desktop.update

import io.github.alexistrejo.pimienta.pos.data.sync.traceIdInterceptor
import io.github.alexistrejo.pimienta.pos.desktop.DesktopBuildInfo
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.IOException

/**
 * Fetches the public latest Desktop Linux release and compares it to the installed versionCode.
 * [force] bypasses the throttle window used for silent checks.
 */
class ReleaseChecker(
    private val cache: ReleaseCheckCache,
    private val localVersionCode: Int = DesktopBuildInfo.versionCode,
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
    private val apiFactory: (String) -> PosDesktopReleaseApi = ::defaultApi,
) {
    suspend fun check(baseUrl: String, force: Boolean = false): ReleaseCheckOutcome {
        val now = nowMillis()
        if (!force && now - cache.lastCheckAtMillis() < ReleaseCheckCache.THROTTLE_MS) {
            val cachedName = cache.availableVersionName()
            val cachedCode = cache.availableVersionCode()
            if (cachedName != null && VersionCompare.isNewer(cachedCode, localVersionCode)) {
                return ReleaseCheckOutcome.UpdateAvailable(
                    PosDesktopReleaseDto(
                        versionName = cachedName,
                        versionCode = cachedCode,
                        url = "",
                    ),
                )
            }
            if (cache.lastCheckAtMillis() > 0L && !cache.hasCachedUpdate(localVersionCode)) {
                return ReleaseCheckOutcome.UpToDate(
                    PosDesktopReleaseDto(
                        versionName = "",
                        versionCode = localVersionCode,
                        url = "",
                    ),
                )
            }
        }

        return try {
            val remote = apiFactory(normalizeBaseUrl(baseUrl)).latestLinux()
            cache.rememberCheck(now, remote, localVersionCode)
            if (VersionCompare.isNewer(remote.versionCode, localVersionCode)) {
                ReleaseCheckOutcome.UpdateAvailable(remote)
            } else {
                ReleaseCheckOutcome.UpToDate(remote)
            }
        } catch (e: HttpException) {
            val message =
                when (e.code()) {
                    404 -> "Aún no hay un paquete Desktop publicado en el servidor."
                    else -> "No se pudo consultar la versión remota (${e.code()})."
                }
            ReleaseCheckOutcome.Failed(message)
        } catch (_: IOException) {
            ReleaseCheckOutcome.Failed("Sin conexión para consultar actualizaciones.")
        } catch (e: Exception) {
            ReleaseCheckOutcome.Failed(e.message?.takeIf { it.isNotBlank() } ?: "Error al consultar actualizaciones.")
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun normalizeBaseUrl(baseUrl: String): String {
            val trimmed = baseUrl.trim()
            return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
        }

        private fun defaultApi(baseUrl: String): PosDesktopReleaseApi {
            val client = OkHttpClient.Builder()
                .addInterceptor(traceIdInterceptor())
                .build()
            return Retrofit.Builder()
                .baseUrl(normalizeBaseUrl(baseUrl))
                .client(client)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(PosDesktopReleaseApi::class.java)
        }
    }
}
