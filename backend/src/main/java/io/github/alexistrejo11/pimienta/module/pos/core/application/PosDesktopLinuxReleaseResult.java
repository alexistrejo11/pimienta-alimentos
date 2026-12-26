package io.github.alexistrejo11.pimienta.module.pos.core.application;

/** Latest Desktop Linux POS .deb download payload for the public API. */
public record PosDesktopLinuxReleaseResult(
    String versionName,
    int versionCode,
    String url,
    long expiresInSeconds,
    String uploadedAt) {}
