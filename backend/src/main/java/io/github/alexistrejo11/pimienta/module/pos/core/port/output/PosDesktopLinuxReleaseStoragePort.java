package io.github.alexistrejo11.pimienta.module.pos.core.port.output;

import io.github.alexistrejo11.pimienta.module.pos.core.domain.PosDesktopLinuxManifest;
import java.util.Optional;

/** Reads the POS Desktop Linux release manifest and produces download URLs from object storage. */
public interface PosDesktopLinuxReleaseStoragePort {

  Optional<PosDesktopLinuxManifest> readManifest(String manifestKey);

  String presignedDownloadUrl(String s3Key);
}
