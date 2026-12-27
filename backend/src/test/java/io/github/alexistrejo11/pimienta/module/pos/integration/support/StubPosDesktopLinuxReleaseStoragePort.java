package io.github.alexistrejo11.pimienta.module.pos.integration.support;

import io.github.alexistrejo11.pimienta.module.pos.core.domain.PosDesktopLinuxManifest;
import io.github.alexistrejo11.pimienta.module.pos.core.port.output.PosDesktopLinuxReleaseStoragePort;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/** In-memory POS Desktop Linux release storage for integration tests (no real S3). */
public class StubPosDesktopLinuxReleaseStoragePort implements PosDesktopLinuxReleaseStoragePort {

  public static final String PRESIGN_BASE = "https://example.test/presigned/";

  private final AtomicReference<PosDesktopLinuxManifest> manifest =
      new AtomicReference<>(
          new PosDesktopLinuxManifest(
              "1.0.0",
              1,
              "desktop/linux/latest.deb",
              "desktop/linux/latest.zip",
              "2026-01-01T00:00:00Z"));

  public void setManifest(PosDesktopLinuxManifest value) {
    manifest.set(value);
  }

  public void clearManifest() {
    manifest.set(null);
  }

  @Override
  public Optional<PosDesktopLinuxManifest> readManifest(String manifestKey) {
    return Optional.ofNullable(manifest.get());
  }

  @Override
  public String presignedDownloadUrl(String s3Key) {
    return PRESIGN_BASE + s3Key;
  }
}
