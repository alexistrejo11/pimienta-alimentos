package io.github.alexistrejo11.pimienta.module.pos.core.domain;

/** Parsed POS Desktop Linux release manifest stored next to the .deb in S3. */
public record PosDesktopLinuxManifest(
    String versionName,
    int versionCode,
    String s3Key,
    String installerS3Key,
    String uploadedAt) {}
