package io.github.alexistrejo11.pimienta.module.pos.core.port.input;

import io.github.alexistrejo11.pimienta.module.headquarter.core.domain.HeadquarterItem.StockPolicy;
import io.github.alexistrejo11.pimienta.module.pos.core.port.input.PosSyncBootstrapUseCases.ProductRow;
import java.util.UUID;

public interface PosDeviceCatalogUseCases {

  /** Updates sale price, stock policy, and optionally the sale category of an existing offer of this device's headquarter. */
  ProductRow updateProductOffer(
      UUID deviceId, long itemId, long salePriceCentavos, StockPolicy stockPolicy, String saleCategory);
}
