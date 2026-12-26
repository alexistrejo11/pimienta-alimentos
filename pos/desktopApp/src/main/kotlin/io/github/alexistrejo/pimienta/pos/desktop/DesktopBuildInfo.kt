package io.github.alexistrejo.pimienta.pos.desktop

import java.util.Properties

// Desktop counterpart of Mobile BuildConfig: version from the Gradle-generated resource and the
// debug flag that `./gradlew :desktopApp:run` sets (installed packages run as release).
object DesktopBuildInfo {
    private val properties: Properties by lazy {
        Properties().apply {
            DesktopBuildInfo::class.java.getResourceAsStream("/build-info.properties")?.use { load(it) }
        }
    }

    val versionName: String get() = properties.getProperty("versionName", "0.0.0")

    // Monotonic release number used by CI as the immutable S3 folder, like Mobile versionCode.
    val versionCode: Int get() = properties.getProperty("versionCode")?.toIntOrNull() ?: 0

    val isDebug: Boolean get() = System.getProperty("pimienta.debug").toBoolean()
}
