package io.github.alexistrejo11.pimienta.module.product.core.application;

import io.github.alexistrejo11.pimienta.module.inventory.core.domain.Item;
import io.github.alexistrejo11.pimienta.module.inventory.core.domain.Item.ItemCategory;
import io.github.alexistrejo11.pimienta.module.inventory.core.domain.Item.ItemUnit;
import io.github.alexistrejo11.pimienta.module.inventory.core.domain.exception.ItemHasStockException;
import io.github.alexistrejo11.pimienta.module.inventory.core.port.output.InventoryRepository;
import io.github.alexistrejo11.pimienta.module.inventory.core.port.output.ItemRepository;
import io.github.alexistrejo11.pimienta.module.product.core.application.command.CreateProductCommand;
import io.github.alexistrejo11.pimienta.module.product.core.application.command.UpdateProductCommand;
import io.github.alexistrejo11.pimienta.module.product.core.application.query.ProductSearchCriteria;
import io.github.alexistrejo11.pimienta.module.product.core.domain.Product;
import io.github.alexistrejo11.pimienta.module.product.core.domain.Product.Status;
import io.github.alexistrejo11.pimienta.module.product.core.domain.exception.ProductBarcodeConflictException;
import io.github.alexistrejo11.pimienta.module.product.core.domain.exception.ProductNotFoundException;
import io.github.alexistrejo11.pimienta.module.product.core.domain.exception.ProductSkuConflictException;
import io.github.alexistrejo11.pimienta.module.product.core.domain.exception.ProductSkuReservedException;
import io.github.alexistrejo11.pimienta.module.product.core.domain.exception.ProductStockRequiredException;
import io.github.alexistrejo11.pimienta.module.product.core.port.input.ProductManagementUseCases;
import io.github.alexistrejo11.pimienta.module.product.core.port.output.ProductCatalogPolicy;
import io.github.alexistrejo11.pimienta.module.product.core.port.output.ProductIdentityChangePort;
import io.github.alexistrejo11.pimienta.module.product.core.port.output.ProductRepository;
import io.github.alexistrejo11.pimienta.shared.exception.BusinessValidationException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import io.github.alexistrejo11.pimienta.shared.util.Strings;

@Service
public class ProductManagementUseCasesImpl implements ProductManagementUseCases {

  /** Range owned by product_sku_seq; manual edits must not take a number from it. */
  private static final Pattern GENERATED_SKU = Pattern.compile("(?i)caf-\\d+");

  private final ProductRepository productRepository;
  private final ItemRepository itemRepository;
  private final InventoryRepository inventoryRepository;
  private final ProductCatalogPolicy catalogPolicy;
  private final ProductIdentityChangePort productIdentityChangePort;

  public ProductManagementUseCasesImpl(
      ProductRepository productRepository,
      ItemRepository itemRepository,
      InventoryRepository inventoryRepository,
      ProductCatalogPolicy catalogPolicy,
      ProductIdentityChangePort productIdentityChangePort) {
    this.productRepository = productRepository;
    this.itemRepository = itemRepository;
    this.inventoryRepository = inventoryRepository;
    this.catalogPolicy = catalogPolicy;
    this.productIdentityChangePort = productIdentityChangePort;
  }

  @Override
  public Page<Product> search(ProductSearchCriteria criteria, Pageable pageable) {
    ProductSearchCriteria effective = criteria != null ? criteria : ProductSearchCriteria.empty();
    return productRepository.search(effective, pageable);
  }

  @Override
  public Product getById(long id) {
    return productRepository.findById(id).orElseThrow(() -> new ProductNotFoundException(id));
  }

  @Override
  public Product getBySkuOrBarcode(String skuOrBarcode) {
    return productRepository
        .findBySkuOrBarcode(skuOrBarcode)
        .orElseThrow(() -> new ProductNotFoundException(skuOrBarcode));
  }

  @Override
  @Transactional
  public Product create(CreateProductCommand command) {
    String barcode = Strings.blankToNull(command.barcode());
    assertBarcodeUnique(barcode, null);
    assertNewBarcodeDoesNotMatchSku(barcode, null);

    Long inventoryItemId = null;
    if (command.trackStock()) {
      Item stockItem = createStockItem(command.name(), command.description(), command.unit());
      inventoryItemId = stockItem.getId();
    }

    Product product =
        Product.builder()
            .withName(command.name())
            .withDescription(command.description())
            .withUnit(command.unit())
            .withBarcode(barcode)
            .withStatus(Status.ACTIVE)
            .withInventoryItemId(inventoryItemId)
            .register();
    return productRepository.save(product);
  }

  @Override
  @Transactional
  public Product update(long id, UpdateProductCommand command) {
    Product existing = getById(id);
    String barcode = Strings.blankToNull(command.barcode());
    String nextName = command.name() == null ? "" : command.name().strip();
    String nextSku = resolveSku(existing, command.sku());
    boolean identityChanged =
        !existing.getName().equals(nextName)
            || !Objects.equals(existing.getBarcode(), barcode)
            || !existing.getSku().equals(nextSku);
    assertBarcodeUnique(barcode, id);
    if (!Objects.equals(existing.getBarcode(), barcode)) {
      assertNewBarcodeDoesNotMatchSku(barcode, id);
    }

    Long inventoryItemId = existing.getInventoryItemId();
    if (command.trackStock() && inventoryItemId == null) {
      Item stockItem = createStockItem(command.name(), command.description(), command.unit());
      inventoryItemId = stockItem.getId();
    }
    if (!command.trackStock() && inventoryItemId != null) {
      if (catalogPolicy.isControlledAtAnyHeadquarter(id)) {
        throw new ProductStockRequiredException(id);
      }
      archiveStockItem(inventoryItemId);
      inventoryItemId = null;
    }

    existing.setSku(nextSku);
    existing.setName(nextName);
    existing.setDescription(command.description() != null ? command.description() : "");
    existing.setUnit(command.unit());
    existing.setBarcode(barcode);
    existing.setStatus(command.status() != null ? command.status() : existing.getStatus());
    existing.setInventoryItemId(inventoryItemId);
    existing.touch();

    if (inventoryItemId != null) {
      syncLinkedItem(inventoryItemId, existing);
    }
    Product saved = productRepository.save(existing);
    if (identityChanged) {
      productIdentityChangePort.publish(saved.getId());
    }
    return saved;
  }

  @Override
  public List<Product> findPosCandidates(long headquarterId) {
    return productRepository.findPosCandidates(headquarterId);
  }

  private Item createStockItem(String name, String description, Product.Unit unit) {
    Item item =
        Item.create(
            name,
            description,
            BigDecimal.ZERO,
            ItemCategory.FINISHED_GOOD,
            ItemUnit.valueOf(unit.name()),
            0,
            0);
    return itemRepository.save(item);
  }

  /** An unlinked item would otherwise surface as an editable warehouse item. */
  private void archiveStockItem(long inventoryItemId) {
    boolean hasStock =
        inventoryRepository.findByItemId(inventoryItemId).stream()
            .anyMatch(row -> row.getTotalQuantity() != 0);
    if (hasStock) {
      throw new ItemHasStockException(inventoryItemId);
    }
    itemRepository
        .findById(inventoryItemId)
        .ifPresent(
            item -> {
              item.delete();
              itemRepository.save(item);
            });
  }

  private void syncLinkedItem(long inventoryItemId, Product product) {
    Item item =
        itemRepository
            .findById(inventoryItemId)
            .orElseThrow(() -> new ProductStockRequiredException(product.getId()));
    item.setName(product.getName());
    item.setDescription(product.getDescription());
    item.setUnit(ItemUnit.valueOf(product.getUnit().name()));
    itemRepository.save(item);
  }

  private String resolveSku(Product existing, String requested) {
    if (requested == null) {
      return existing.getSku();
    }
    String sku = requested.strip();
    if (sku.isEmpty()) {
      throw new BusinessValidationException(
          "The product SKU cannot be empty.",
          Map.of("productId", existing.getId()),
          "Blank SKU on product update: id=" + existing.getId());
    }
    if (sku.equals(existing.getSku())) {
      return sku;
    }
    if (GENERATED_SKU.matcher(sku).matches()) {
      throw new ProductSkuReservedException(sku);
    }
    long id = existing.getId();
    if (productRepository.existsBySkuIgnoreCaseExcludingId(sku, id)
        || productRepository.existsByBarcodeIgnoreCaseExcludingId(sku, id)) {
      throw new ProductSkuConflictException(sku);
    }
    return sku;
  }

  private void assertNewBarcodeDoesNotMatchSku(String barcode, Long excludeId) {
    if (barcode == null) {
      return;
    }
    if (productRepository.existsBySkuIgnoreCaseExcludingId(barcode, excludeId)) {
      throw new ProductBarcodeConflictException(barcode);
    }
  }

  private void assertBarcodeUnique(String barcode, Long excludeId) {
    if (barcode == null) {
      return;
    }
    if (productRepository.existsByBarcodeIgnoreCaseExcludingId(barcode, excludeId)) {
      throw new ProductBarcodeConflictException(barcode);
    }
  }

}
