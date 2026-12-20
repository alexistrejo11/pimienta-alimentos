package io.github.alexistrejo11.pimienta.module.files.core.application;

import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.alexistrejo11.pimienta.module.files.core.domain.enums.FileCategory;
import io.github.alexistrejo11.pimienta.shared.storage.ModuleStorageKeys;
import org.junit.jupiter.api.Test;

class FileAssetKeyBuilderTest {

  private final ModuleStorageKeys keys = new ModuleStorageKeys("app");

  @Test
  void companyCategoriesLiveUnderFilesModule() {
    String key =
        FileAssetKeyBuilder.buildKey(keys, FileCategory.TEMPLATE, null, null, "inv.xlsx", "inv");
    assertTrue(key.matches("app/files/templates/inv_\\d+_\\d+\\.xlsx"), key);
  }

  @Test
  void resourcesLiveUnderOwningModule() {
    String withEntity =
        FileAssetKeyBuilder.buildKey(keys, FileCategory.RESOURCE, "inventory", 42L, "a.pdf", "a");
    assertTrue(withEntity.matches("app/inventory/42/a_\\d+_\\d+\\.pdf"), withEntity);

    String noEntity =
        FileAssetKeyBuilder.buildKey(keys, FileCategory.RESOURCE, "inventory", null, "a.pdf", "a");
    assertTrue(noEntity.matches("app/inventory/a_\\d+_\\d+\\.pdf"), noEntity);
  }
}
