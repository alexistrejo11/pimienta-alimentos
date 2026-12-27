package io.github.alexistrejo11.pimienta.module.pos.core.application;

import io.github.alexistrejo11.pimienta.module.pos.core.domain.PosDesktopLinuxManifest;
import io.github.alexistrejo11.pimienta.module.pos.core.domain.exception.PosDesktopLinuxNotFoundException;
import io.github.alexistrejo11.pimienta.module.pos.core.port.input.PosDesktopLinuxReleaseUseCases;
import io.github.alexistrejo11.pimienta.module.pos.core.port.output.PosDesktopLinuxReleaseStoragePort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class PosDesktopLinuxReleaseUseCasesImpl implements PosDesktopLinuxReleaseUseCases {

  static final long PRESIGN_TTL_SECONDS = 86_400L;

  private final PosDesktopLinuxReleaseStoragePort storagePort;
  private final String defaultDebKey;
  private final String defaultInstallerKey;
  private final String manifestKey;

  public PosDesktopLinuxReleaseUseCasesImpl(
      PosDesktopLinuxReleaseStoragePort storagePort,
      @Value("${aws.s3.pos-desktop-linux-key}") String defaultDebKey,
      @Value("${aws.s3.pos-desktop-linux-installer-key}") String defaultInstallerKey,
      @Value("${aws.s3.pos-desktop-linux-manifest-key}") String manifestKey) {
    this.storagePort = storagePort;
    this.defaultDebKey = defaultDebKey;
    this.defaultInstallerKey = defaultInstallerKey;
    this.manifestKey = manifestKey;
  }

  @Override
  public PosDesktopLinuxReleaseResult getLatestLinuxRelease() {
    PosDesktopLinuxManifest manifest = requireManifest();
    String debKey =
        StringUtils.hasText(manifest.s3Key()) ? manifest.s3Key().trim() : defaultDebKey;
    return toResult(manifest, storagePort.presignedDownloadUrl(debKey));
  }

  @Override
  public PosDesktopLinuxReleaseResult getLatestLinuxInstaller() {
    PosDesktopLinuxManifest manifest = requireManifest();
    String zipKey =
        StringUtils.hasText(manifest.installerS3Key())
            ? manifest.installerS3Key().trim()
            : defaultInstallerKey;
    return toResult(manifest, storagePort.presignedDownloadUrl(zipKey));
  }

  private PosDesktopLinuxManifest requireManifest() {
    return storagePort
        .readManifest(manifestKey)
        .orElseThrow(() -> new PosDesktopLinuxNotFoundException(manifestKey));
  }

  private static PosDesktopLinuxReleaseResult toResult(
      PosDesktopLinuxManifest manifest, String url) {
    return new PosDesktopLinuxReleaseResult(
        manifest.versionName(),
        manifest.versionCode(),
        url,
        PRESIGN_TTL_SECONDS,
        manifest.uploadedAt());
  }
}
