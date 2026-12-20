package io.github.alexistrejo11.pimienta.module.operatingexpense.infrastructure.adapter.outbound.storage;

import io.github.alexistrejo11.pimienta.shared.storage.ModuleStorageKeys;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

public final class OperatingExpenseObjectKeys {

  public static final String STORAGE_MODULE = "operating-expenses";

  private static final DateTimeFormatter YEAR_MONTH = DateTimeFormatter.ofPattern("yyyy-MM");

  private OperatingExpenseObjectKeys() {}

  public static String build(
      ModuleStorageKeys storageKeys, long headquarterId, LocalDate occurredOn, UUID id) {
    return storageKeys.key(
        STORAGE_MODULE, headquarterId, occurredOn.format(YEAR_MONTH), id + ".jpg");
  }
}
