package io.github.alexistrejo.pimienta.pos.desktop.update

import io.github.alexistrejo.pimienta.pos.desktop.DesktopBuildInfo
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopDataPaths
import io.github.alexistrejo.pimienta.pos.desktop.session.PRODUCTION_API_URL
import java.nio.file.Path

/**
 * UI-facing coordinator: throttled check, forced refresh, download + privileged .deb install.
 * Always re-fetches a fresh pre-signed URL before download (URLs expire).
 */
class PosDesktopUpdater(
    private val dataDir: Path = DesktopDataPaths.defaultDataDir(),
    private val cache: ReleaseCheckCache = ReleaseCheckCache(dataDir),
    private val checker: ReleaseChecker =
        ReleaseChecker(cache = cache, localVersionCode = DesktopBuildInfo.versionCode),
    private val downloader: DebDownloader = DebDownloader(),
    private val installer: DebInstaller = DebInstaller(),
    private val osName: String = System.getProperty("os.name").orEmpty(),
) {
    fun cachedUpdateVersionName(): String? =
        cache.availableVersionName()?.takeIf { cache.hasCachedUpdate(DesktopBuildInfo.versionCode) }

    suspend fun check(baseUrl: String = PRODUCTION_API_URL, force: Boolean = false): ReleaseCheckOutcome {
        if (!osName.lowercase().contains("linux")) {
            return ReleaseCheckOutcome.UpToDate(
                PosDesktopReleaseDto(
                    versionName = DesktopBuildInfo.versionName,
                    versionCode = DesktopBuildInfo.versionCode,
                    url = "",
                ),
            )
        }
        return checker.check(baseUrl, force)
    }

    suspend fun downloadAndInstall(baseUrl: String = PRODUCTION_API_URL): DebInstallOutcome {
        val outcome = checker.check(baseUrl, force = true)
        val remote =
            when (outcome) {
                is ReleaseCheckOutcome.UpdateAvailable -> outcome.remote
                is ReleaseCheckOutcome.UpToDate ->
                    return DebInstallOutcome.Failed(
                        "Ya tienes la última versión (${outcome.remote.versionName.ifBlank { DesktopBuildInfo.versionName }}).",
                    )
                is ReleaseCheckOutcome.Failed ->
                    return DebInstallOutcome.Failed(outcome.message)
            }
        if (remote.url.isBlank()) {
            return DebInstallOutcome.Failed("El servidor no devolvió URL de descarga.")
        }
        val target = dataDir.resolve(UPDATE_DIR).resolve(DEB_NAME)
        val downloaded =
            downloader.download(remote.url, target).getOrElse {
                return DebInstallOutcome.Failed(
                    it.message?.takeIf { msg -> msg.isNotBlank() } ?: "Error al descargar el paquete.",
                )
            }
        val installed = installer.startInstall(downloaded)
        if (installed is DebInstallOutcome.Installed) {
            cache.clearAvailable()
        }
        return installed
    }

    companion object {
        private const val UPDATE_DIR = "deb-updates"
        private const val DEB_NAME = "pimienta-pos-desktop-update.deb"
    }
}
