package io.github.alexistrejo11.pimienta.shared.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ModuleStorageKeysTest {

  @Test
  void prefixesAppRootAndModuleSlug() {
    ModuleStorageKeys keys = new ModuleStorageKeys("/app/");
    assertEquals("app/employees/photos/a.jpg", keys.key("employees", "photos", "/a.jpg"));
    assertEquals("app/inventory_items/42/x.pdf", keys.key("Inventory Items", 42L, "x.pdf"));
  }

  @Test
  void skipsBlankSegmentsAndDefaultsRoot() {
    ModuleStorageKeys keys = new ModuleStorageKeys(" ");
    assertEquals("app/files/x.pdf", keys.key("files", null, "", "x.pdf"));
  }
}
