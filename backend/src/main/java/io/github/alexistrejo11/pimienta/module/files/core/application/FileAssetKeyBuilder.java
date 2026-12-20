package io.github.alexistrejo11.pimienta.module.files.core.application;

import io.github.alexistrejo11.pimienta.module.files.core.domain.enums.FileCategory;
import io.github.alexistrejo11.pimienta.shared.storage.ModuleStorageKeys;
import io.github.alexistrejo11.pimienta.shared.storage.StorageFileNaming;

/**
 * Builds the S3 object key for a new file asset.
 *
 * <pre>
 * {appRoot}/files/templates/{filename}
 * {appRoot}/files/company/{filename}
 * {appRoot}/files/extras/{filename}
 * {appRoot}/{module}/{entityId}/{filename}   (RESOURCE, entityId optional)
 * </pre>
 */
final class FileAssetKeyBuilder {

  static final String STORAGE_MODULE = "files";

  private FileAssetKeyBuilder() {}

  static String buildKey(
      ModuleStorageKeys storageKeys,
      FileCategory category,
      String module,
      Long entityId,
      String originalFilename,
      String displayStem) {

    String filename = StorageFileNaming.buildFilename(displayStem, originalFilename);

    return switch (category) {
      case TEMPLATE, COMPANY, EXTRAS ->
          storageKeys.key(STORAGE_MODULE, category.getPathSegment(), filename);
      case RESOURCE -> storageKeys.key(module, entityId, filename);
    };
  }
}
