package io.github.alexistrejo11.pimienta.module.product.core.application.command;

import io.github.alexistrejo11.pimienta.module.product.core.domain.Product.Status;
import io.github.alexistrejo11.pimienta.module.product.core.domain.Product.Unit;

public record UpdateProductCommand(
    String name,
    String description,
    Unit unit,
    String barcode,
    Status status,
    boolean trackStock,
    String sku) {

  /** Update that keeps the current SKU. */
  public UpdateProductCommand(
      String name,
      String description,
      Unit unit,
      String barcode,
      Status status,
      boolean trackStock) {
    this(name, description, unit, barcode, status, trackStock, null);
  }
}
