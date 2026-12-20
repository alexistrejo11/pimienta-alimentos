package io.github.alexistrejo11.pimienta.shared.storage;

import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Single source of S3 object keys for anything the API writes: {@code {appRoot}/{module}/...}.
 *
 * <p>Persist the returned key and read through it; never rebuild keys of existing objects. POS APK
 * releases are published by CI under {@code mobile/} and do not go through this class.
 */
@Component
public class ModuleStorageKeys {

  public static final String DEFAULT_APP_ROOT = "app";

  private final String appRoot;

  public ModuleStorageKeys(@Value("${aws.s3.app-root:" + DEFAULT_APP_ROOT + "}") String appRoot) {
    String root = trimSlashes(appRoot);
    this.appRoot = root.isEmpty() ? DEFAULT_APP_ROOT : root;
  }

  public String appRoot() {
    return appRoot;
  }

  /** {@code {appRoot}/{moduleSlug}/{segment...}}; blank segments are skipped. */
  public String key(String module, Object... segments) {
    StringBuilder key = new StringBuilder(appRoot).append('/').append(moduleSlug(module));
    for (Object segment : segments) {
      String part = segment == null ? "" : trimSlashes(segment.toString());
      if (!part.isEmpty()) {
        key.append('/').append(part);
      }
    }
    return key.toString();
  }

  public static String moduleSlug(String module) {
    return StorageFileNaming.sanitize(module).toLowerCase(Locale.ROOT);
  }

  private static String trimSlashes(String value) {
    return value == null ? "" : value.strip().replaceAll("^/+|/+$", "");
  }
}
