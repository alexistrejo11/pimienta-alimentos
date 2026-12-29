package io.github.alexistrejo11.pimienta.module.pos.core.application;

import io.github.alexistrejo11.pimienta.module.headquarter.core.application.command.UpdateHeadquarterItemCommand;
import io.github.alexistrejo11.pimienta.module.headquarter.core.domain.HeadquarterItem;
import io.github.alexistrejo11.pimienta.module.headquarter.core.domain.HeadquarterItem.StockPolicy;
import io.github.alexistrejo11.pimienta.module.headquarter.core.domain.exception.PosSaleCategoryNotFoundException;
import io.github.alexistrejo11.pimienta.module.headquarter.core.port.input.HeadquarterPosCatalogUseCases;
import io.github.alexistrejo11.pimienta.module.headquarter.core.port.output.PosSaleCategoryRepository;
import io.github.alexistrejo11.pimienta.module.pos.core.domain.PosDevice;
import io.github.alexistrejo11.pimienta.module.pos.core.domain.exception.PosDeviceNotFoundException;
import io.github.alexistrejo11.pimienta.module.pos.core.domain.exception.PosDeviceRevokedException;
import io.github.alexistrejo11.pimienta.module.pos.core.port.input.PosDeviceCatalogUseCases;
import io.github.alexistrejo11.pimienta.module.pos.core.port.input.PosSyncBootstrapUseCases.ProductRow;
import io.github.alexistrejo11.pimienta.module.pos.core.port.output.PosDeviceRepository;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PosDeviceCatalogUseCasesImpl implements PosDeviceCatalogUseCases {

  private final PosDeviceRepository deviceRepository;
  private final PosSaleCategoryRepository saleCategories;
  private final PosSyncCatalogProjector projector;
  private final HeadquarterPosCatalogUseCases headquarterPosCatalogUseCases;

  public PosDeviceCatalogUseCasesImpl(
      PosDeviceRepository deviceRepository,
      PosSaleCategoryRepository saleCategories,
      PosSyncCatalogProjector projector,
      HeadquarterPosCatalogUseCases headquarterPosCatalogUseCases) {
    this.deviceRepository = deviceRepository;
    this.saleCategories = saleCategories;
    this.projector = projector;
    this.headquarterPosCatalogUseCases = headquarterPosCatalogUseCases;
  }

  @Override
  @Transactional
  public ProductRow updateProductOffer(
      UUID deviceId, long itemId, long salePriceCentavos, StockPolicy stockPolicy, String saleCategory) {
    long hqId = requireActiveDevice(deviceId).getHeadquarterId();
    headquarterPosCatalogUseCases.get(hqId, itemId);
    String category = resolveOfferCategory(hqId, saleCategory);

    HeadquarterItem saved =
        headquarterPosCatalogUseCases.updateExisting(
            hqId,
            itemId,
            new UpdateHeadquarterItemCommand(
                category, BigDecimal.valueOf(salePriceCentavos, 2), stockPolicy));
    return project(saved);
  }

  /** Blank keeps the stored category. A name must match an active sale category of the sede. */
  private String resolveOfferCategory(long headquarterId, String saleCategory) {
    if (saleCategory == null || saleCategory.isBlank()) {
      return null;
    }
    return saleCategories
        .findActiveByName(headquarterId, saleCategory.strip())
        .orElseThrow(() -> new PosSaleCategoryNotFoundException(saleCategory.strip()))
        .getName();
  }

  private PosDevice requireActiveDevice(UUID deviceId) {
    PosDevice device =
        deviceRepository.findById(deviceId).orElseThrow(() -> new PosDeviceNotFoundException(deviceId));
    if (device.isRevoked()) {
      throw new PosDeviceRevokedException(deviceId);
    }
    return device;
  }

  private ProductRow project(HeadquarterItem catalog) {
    return projector
        .toProductRow(catalog)
        .orElseThrow(() -> new IllegalStateException("POS product could not be projected"));
  }
}
