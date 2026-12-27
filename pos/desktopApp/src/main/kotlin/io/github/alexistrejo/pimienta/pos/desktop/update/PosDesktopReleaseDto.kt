package io.github.alexistrejo.pimienta.pos.desktop.update

import kotlinx.serialization.Serializable

/** Public API payload from GET /api/v1/pos/releases/desktop/linux/latest. */
@Serializable
data class PosDesktopReleaseDto(
    val versionName: String,
    val versionCode: Int,
    val url: String,
    val expiresInSeconds: Long = 86_400L,
    val uploadedAt: String? = null,
)
