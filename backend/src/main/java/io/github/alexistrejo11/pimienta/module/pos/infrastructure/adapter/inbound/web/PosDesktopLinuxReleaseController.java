package io.github.alexistrejo11.pimienta.module.pos.infrastructure.adapter.inbound.web;

import static io.github.alexistrejo11.pimienta.shared.web.ApiPaths.BASE;

import io.github.alexistrejo11.pimienta.module.pos.core.application.PosDesktopLinuxReleaseResult;
import io.github.alexistrejo11.pimienta.module.pos.core.port.input.PosDesktopLinuxReleaseUseCases;
import io.github.alexistrejo11.pimienta.module.pos.infrastructure.adapter.inbound.web.doc.DocPosDesktopLinuxInstallerLatest;
import io.github.alexistrejo11.pimienta.module.pos.infrastructure.adapter.inbound.web.doc.DocPosDesktopLinuxReleaseLatest;
import io.github.alexistrejo11.pimienta.module.pos.infrastructure.adapter.inbound.web.doc.DocPosDesktopLinuxReleases;
import io.github.alexistrejo11.pimienta.module.pos.infrastructure.adapter.inbound.web.dto.PosDesktopLinuxReleaseResponse;
import io.github.alexistrejo11.pimienta.shared.ratelimit.RateLimit;
import io.github.alexistrejo11.pimienta.shared.ratelimit.RateLimitProfile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(BASE + "/pos/releases")
@RateLimit(profile = RateLimitProfile.STANDARD)
@DocPosDesktopLinuxReleases
public class PosDesktopLinuxReleaseController {

  private final PosDesktopLinuxReleaseUseCases posDesktopLinuxReleaseUseCases;

  public PosDesktopLinuxReleaseController(
      PosDesktopLinuxReleaseUseCases posDesktopLinuxReleaseUseCases) {
    this.posDesktopLinuxReleaseUseCases = posDesktopLinuxReleaseUseCases;
  }

  @GetMapping("/desktop/linux/latest")
  @RateLimit(profile = RateLimitProfile.READ_HEAVY)
  @DocPosDesktopLinuxReleaseLatest
  public PosDesktopLinuxReleaseResponse latestLinux() {
    PosDesktopLinuxReleaseResult result = posDesktopLinuxReleaseUseCases.getLatestLinuxRelease();
    return new PosDesktopLinuxReleaseResponse(
        result.versionName(),
        result.versionCode(),
        result.url(),
        result.expiresInSeconds(),
        result.uploadedAt());
  }

  @GetMapping("/desktop/linux/installer")
  @RateLimit(profile = RateLimitProfile.READ_HEAVY)
  @DocPosDesktopLinuxInstallerLatest
  public PosDesktopLinuxReleaseResponse latestLinuxInstaller() {
    PosDesktopLinuxReleaseResult result = posDesktopLinuxReleaseUseCases.getLatestLinuxInstaller();
    return new PosDesktopLinuxReleaseResponse(
        result.versionName(),
        result.versionCode(),
        result.url(),
        result.expiresInSeconds(),
        result.uploadedAt());
  }
}
