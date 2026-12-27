package io.github.alexistrejo11.pimienta.module.pos.core.domain.exception;

import io.github.alexistrejo11.pimienta.shared.exception.ErrorCode;
import io.github.alexistrejo11.pimienta.shared.exception.ResourceNotFoundException;
import java.util.Map;

public class PosDesktopLinuxNotFoundException extends ResourceNotFoundException {

  public PosDesktopLinuxNotFoundException(String manifestKey) {
    super(
        ErrorCode.POS_DESKTOP_LINUX_NOT_FOUND,
        "The POS Desktop Linux package release was not found.",
        Map.of("manifestKey", manifestKey),
        "POS Desktop Linux release not found: manifestKey=" + manifestKey);
  }
}
