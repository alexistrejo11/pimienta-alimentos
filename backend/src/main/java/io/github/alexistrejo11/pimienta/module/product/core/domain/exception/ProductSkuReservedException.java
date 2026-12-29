package io.github.alexistrejo11.pimienta.module.product.core.domain.exception;

import io.github.alexistrejo11.pimienta.shared.exception.BusinessValidationException;
import io.github.alexistrejo11.pimienta.shared.exception.ErrorCode;
import java.util.Map;

public class ProductSkuReservedException extends BusinessValidationException {

  public ProductSkuReservedException(String sku) {
    super(
        ErrorCode.PRODUCT_SKU_RESERVED,
        "Numbered CAF- SKUs are reserved for automatic assignment.",
        Map.of("sku", sku),
        "Reserved product SKU range: " + sku);
  }
}
