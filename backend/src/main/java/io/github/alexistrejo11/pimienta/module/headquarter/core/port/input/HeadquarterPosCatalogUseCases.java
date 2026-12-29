package io.github.alexistrejo11.pimienta.module.headquarter.core.port.input;

import io.github.alexistrejo11.pimienta.module.headquarter.core.application.command.UpdateHeadquarterItemCommand;
import io.github.alexistrejo11.pimienta.module.headquarter.core.application.command.UpsertHeadquarterItemCommand;
import io.github.alexistrejo11.pimienta.module.headquarter.core.domain.HeadquarterItem;
import io.github.alexistrejo11.pimienta.module.headquarter.core.domain.HeadquarterItem.StockPolicy;
import io.github.alexistrejo11.pimienta.module.product.core.domain.Product;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface HeadquarterPosCatalogUseCases {

  Page<HeadquarterItem> list(long headquarterId, Pageable pageable);

  Page<HeadquarterItem> search(
      long headquarterId,
      String search,
      String saleCategory,
      Boolean available,
      StockPolicy stockPolicy,
      Boolean hasBarcode,
      Pageable pageable);

  HeadquarterItem get(long headquarterId, long productId);

  /**
   * Live offer when present; otherwise the latest retired row. Missing both still raises not-found.
   */
  HeadquarterItem getIncludingRetired(long headquarterId, long productId);

  /** Latest retired offers for products that are not currently offered in the sede. */
  List<HeadquarterItem> listRetired(long headquarterId);

  HeadquarterItem upsert(long headquarterId, long productId, UpsertHeadquarterItemCommand command);

  /** Updates an existing offer and never inserts one. Availability stays as stored. */
  HeadquarterItem updateExisting(
      long headquarterId, long productId, UpdateHeadquarterItemCommand command);

  List<Product> candidates(long headquarterId);

  HeadquarterItem softDelete(long headquarterId, long productId);
}
