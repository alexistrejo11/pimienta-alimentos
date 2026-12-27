package io.github.alexistrejo11.pimienta.module.pos.integration;

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.alexistrejo11.pimienta.module.pos.core.domain.PosDesktopLinuxManifest;
import io.github.alexistrejo11.pimienta.module.pos.core.port.output.PosDesktopLinuxReleaseStoragePort;
import io.github.alexistrejo11.pimienta.module.pos.integration.support.StubPosDesktopLinuxReleaseStoragePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
@Import(PosDesktopLinuxReleaseIntegrationTest.StubPosDesktopLinuxStorageConfig.class)
class PosDesktopLinuxReleaseIntegrationTest {

  private static final String LATEST = "/api/v1/pos/releases/desktop/linux/latest";
  private static final String INSTALLER = "/api/v1/pos/releases/desktop/linux/installer";

  @Autowired private MockMvc mockMvc;

  @Autowired private PosDesktopLinuxReleaseStoragePort storagePort;

  @TestConfiguration
  static class StubPosDesktopLinuxStorageConfig {

    @Bean
    @Primary
    PosDesktopLinuxReleaseStoragePort posDesktopLinuxReleaseStoragePort() {
      return new StubPosDesktopLinuxReleaseStoragePort();
    }
  }

  @BeforeEach
  void resetStub() {
    StubPosDesktopLinuxReleaseStoragePort stub = (StubPosDesktopLinuxReleaseStoragePort) storagePort;
    stub.setManifest(
        new PosDesktopLinuxManifest(
            "1.0.0",
            1,
            "desktop/linux/latest.deb",
            "desktop/linux/latest.zip",
            "2026-01-01T00:00:00Z"));
  }

  @Test
  void latest_withoutAuth_returns200WithPresignedUrl() throws Exception {
    mockMvc
        .perform(get(LATEST))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.versionName").value("1.0.0"))
        .andExpect(jsonPath("$.versionCode").value(1))
        .andExpect(jsonPath("$.expiresInSeconds").value(86400))
        .andExpect(jsonPath("$.uploadedAt").value("2026-01-01T00:00:00Z"))
        .andExpect(
            jsonPath(
                "$.url",
                startsWith(StubPosDesktopLinuxReleaseStoragePort.PRESIGN_BASE + "desktop/linux/latest.deb")));
  }

  @Test
  void installer_withoutAuth_returns200WithPresignedZipUrl() throws Exception {
    mockMvc
        .perform(get(INSTALLER))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.versionName").value("1.0.0"))
        .andExpect(jsonPath("$.versionCode").value(1))
        .andExpect(jsonPath("$.expiresInSeconds").value(86400))
        .andExpect(jsonPath("$.uploadedAt").value("2026-01-01T00:00:00Z"))
        .andExpect(
            jsonPath(
                "$.url",
                startsWith(StubPosDesktopLinuxReleaseStoragePort.PRESIGN_BASE + "desktop/linux/latest.zip")));
  }

  @Test
  void latest_whenManifestMissing_returns404() throws Exception {
    ((StubPosDesktopLinuxReleaseStoragePort) storagePort).clearManifest();

    mockMvc
        .perform(get(LATEST))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("POS_DESKTOP_LINUX_NOT_FOUND"));
  }

  @Test
  void installer_whenManifestMissing_returns404() throws Exception {
    ((StubPosDesktopLinuxReleaseStoragePort) storagePort).clearManifest();

    mockMvc
        .perform(get(INSTALLER))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("POS_DESKTOP_LINUX_NOT_FOUND"));
  }
}
