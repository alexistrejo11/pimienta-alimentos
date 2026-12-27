package io.github.alexistrejo11.pimienta.module.pos.infrastructure.adapter.outbound.storage;

import io.github.alexistrejo11.pimienta.module.pos.core.domain.PosDesktopLinuxManifest;
import io.github.alexistrejo11.pimienta.module.pos.core.port.output.PosDesktopLinuxReleaseStoragePort;
import io.github.alexistrejo11.pimienta.shared.storage.S3PresignService;
import java.io.InputStream;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
public class S3PosDesktopLinuxReleaseStorageAdapter implements PosDesktopLinuxReleaseStoragePort {

  private static final Logger log =
      LoggerFactory.getLogger(S3PosDesktopLinuxReleaseStorageAdapter.class);

  private final S3Client s3Client;
  private final S3PresignService s3PresignService;
  private final ObjectMapper objectMapper;
  private final String bucketName;
  private final String defaultDebKey;
  private final String defaultInstallerKey;

  public S3PosDesktopLinuxReleaseStorageAdapter(
      S3Client s3Client,
      S3PresignService s3PresignService,
      ObjectMapper objectMapper,
      @Value("${aws.s3.bucket}") String bucketName,
      @Value("${aws.s3.pos-desktop-linux-key}") String defaultDebKey,
      @Value("${aws.s3.pos-desktop-linux-installer-key}") String defaultInstallerKey) {
    this.s3Client = s3Client;
    this.s3PresignService = s3PresignService;
    this.objectMapper = objectMapper;
    this.bucketName = bucketName;
    this.defaultDebKey = defaultDebKey;
    this.defaultInstallerKey = defaultInstallerKey;
  }

  @Override
  public Optional<PosDesktopLinuxManifest> readManifest(String manifestKey) {
    try (InputStream in =
        s3Client.getObject(
            GetObjectRequest.builder().bucket(bucketName).key(manifestKey).build())) {
      JsonNode root = objectMapper.readTree(in);
      String versionName = textOrEmpty(root, "versionName");
      int versionCode = root.path("versionCode").asInt(0);
      String s3Key = textOrEmpty(root, "s3Key");
      String installerS3Key = textOrEmpty(root, "installerS3Key");
      String uploadedAt = textOrEmpty(root, "uploadedAt");
      if (!StringUtils.hasText(versionName) || versionCode <= 0) {
        log.warn("POS Desktop Linux manifest incomplete key={}", manifestKey);
        return Optional.empty();
      }
      if (!StringUtils.hasText(s3Key)) {
        s3Key = defaultDebKey;
      }
      if (!StringUtils.hasText(installerS3Key)) {
        installerS3Key = defaultInstallerKey;
      }
      return Optional.of(
          new PosDesktopLinuxManifest(
              versionName,
              versionCode,
              s3Key,
              installerS3Key,
              StringUtils.hasText(uploadedAt) ? uploadedAt : null));
    } catch (NoSuchKeyException e) {
      log.info("POS Desktop Linux manifest missing key={}", manifestKey);
      return Optional.empty();
    } catch (S3Exception e) {
      if (e.statusCode() == 404) {
        log.info("POS Desktop Linux manifest missing key={}", manifestKey);
        return Optional.empty();
      }
      throw e;
    } catch (Exception e) {
      throw new RuntimeException("Failed to read POS Desktop Linux manifest: " + manifestKey, e);
    }
  }

  @Override
  public String presignedDownloadUrl(String s3Key) {
    return s3PresignService.presign24h(s3Key);
  }

  private static String textOrEmpty(JsonNode root, String field) {
    JsonNode node = root.get(field);
    return node == null || node.isNull() ? "" : node.asText("").trim();
  }
}
