package io.github.alexistrejo11.pimienta.module.product.core.domain.exception;

import io.github.alexistrejo11.pimienta.shared.exception.ConflictException;
import io.github.alexistrejo11.pimienta.shared.exception.ErrorCode;
import java.util.Map;

public class ProductSkuConflictException extends ConflictException {

  public ProductSkuConflictException(String sku) {
    super(
        ErrorCode.PRODUCT_SKU_ALREADY_EXISTS,
        "Another product already uses this code.",
        Map.of("sku", sku),
        "Conflicting product SKU: " + sku);
  }
}
