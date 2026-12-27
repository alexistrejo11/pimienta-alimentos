package io.github.alexistrejo11.pimienta.module.pos.core.port.input;

import io.github.alexistrejo11.pimienta.module.pos.core.application.PosDesktopLinuxReleaseResult;

/** Public latest Desktop Linux POS package download metadata. */
public interface PosDesktopLinuxReleaseUseCases {

  PosDesktopLinuxReleaseResult getLatestLinuxRelease();

  /** First-install zip (.deb + install.sh + README). In-app updates keep using the .deb. */
  PosDesktopLinuxReleaseResult getLatestLinuxInstaller();
}
