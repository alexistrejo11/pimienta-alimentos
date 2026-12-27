package io.github.alexistrejo.pimienta.pos.desktop.update

import retrofit2.http.GET

/** Public POS Desktop Linux release metadata (no JWT). */
interface PosDesktopReleaseApi {
    @GET("api/v1/pos/releases/desktop/linux/latest")
    suspend fun latestLinux(): PosDesktopReleaseDto
}
