package io.github.alexistrejo11.pimienta.module.inventory.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.alexistrejo11.pimienta.module.account.integration.AccountTestRequests;
import io.github.alexistrejo11.pimienta.module.account.user.core.domain.enums.AccountStatus;
import io.github.alexistrejo11.pimienta.module.account.user.core.domain.enums.Role;
import io.github.alexistrejo11.pimienta.module.account.user.infrastructure.adapter.out.persistence.UserJpaEntity;
import io.github.alexistrejo11.pimienta.module.account.user.infrastructure.adapter.out.persistence.UserJpaRepository;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
class InventoryIntegrationTest {

  @Autowired private MockMvc mockMvc;

  @Autowired private UserJpaRepository userJpaRepository;

  @Test
  void items_search_withoutToken_returns401() throws Exception {
    mockMvc.perform(get("/api/v1/inventory/items")).andExpect(status().isUnauthorized());
  }

  @Test
  void dashboard_withoutToken_returns401() throws Exception {
    mockMvc.perform(get("/api/v1/inventory/dashboard")).andExpect(status().isUnauthorized());
  }

  @Test
  void dashboard_admin_returnsStockKpis() throws Exception {
    String token = obtainAccessToken();
    MvcResult baseline =
        mockMvc
            .perform(AccountTestRequests.getBearer("/api/v1/inventory/dashboard", token))
            .andExpect(status().isOk())
            .andReturn();
    String baselineJson = baseline.getResponse().getContentAsString();
    long baseSkuCount = readLong(baselineJson, "$.skuCount");
    long baseLowStockCount = readLong(baselineJson, "$.lowStockCount");
    long baseOutOfStockCount = readLong(baselineJson, "$.outOfStockCount");
    long baseAvailableQty = readLong(baselineJson, "$.totalAvailableQuantity");
    double baseStockValue = readDouble(baselineJson, "$.totalStockValue");

    String suffix = UUID.randomUUID().toString().substring(0, 8);
    long locId = createWarehouseLocation(token, "WH-DASH-" + suffix, "Dash WH " + suffix);
    String itemBody =
        """
        {
          "sku": "SKU-DASH-%s",
          "name": "Dash item",
          "description": "IT",
          "costPrice": 10.00,
          "category": "CONSUMABLE",
          "unit": "PIECE",
          "reorderPoint": 10,
          "reorderQuantity": 20
        }
        """
            .formatted(suffix);
    MvcResult created =
        mockMvc
            .perform(
                AccountTestRequests.postJson("/api/v1/inventory/items", itemBody)
                    .header("Authorization", "Bearer " + token))
            .andExpect(status().isCreated())
            .andReturn();
    long itemId = extractLongId(created.getResponse().getContentAsString(), "$.id");
    createInitialStock(token, itemId, locId, 4);

    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/dashboard", token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.skuCount").value(baseSkuCount + 1))
        .andExpect(jsonPath("$.lowStockCount").value(baseLowStockCount + 1))
        .andExpect(jsonPath("$.outOfStockCount").value(baseOutOfStockCount))
        .andExpect(jsonPath("$.totalAvailableQuantity").value(baseAvailableQty + 4))
        .andExpect(jsonPath("$.totalStockValue").value(baseStockValue + 40.0));
  }

  @Test
  void items_create_withoutToken_returns401() throws Exception {
    mockMvc
        .perform(AccountTestRequests.postJson("/api/v1/inventory/items", minimalItemCreateJson("X", "N")))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void products_create_assignsSku() throws Exception {
    String token = obtainAccessToken();
    mockMvc
        .perform(
            AccountTestRequests.postJson(
                    "/api/v1/products",
                    """
                    {"name":"Chapata","unit":"PIECE","trackStock":false}
                    """)
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.sku").value(org.hamcrest.Matchers.startsWith("CAF-")))
        .andExpect(jsonPath("$.trackStock").value(false))
        .andExpect(jsonPath("$.inventoryItemId").value(org.hamcrest.Matchers.nullValue()));
  }

  @Test
  void items_create_malformedJson_returns400() throws Exception {
    String token = obtainAccessToken();
    mockMvc
        .perform(
            post("/api/v1/inventory/items")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + token)
                .content("{bad"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("MALFORMED_PAYLOAD"));
  }

  @Test
  void items_getById_notFound_returns404() throws Exception {
    String token = obtainAccessToken();
    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/items/999999999", token))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("ITEM_NOT_FOUND"));
  }

  @Test
  void items_getById_invalidPath_returns400() throws Exception {
    String token = obtainAccessToken();
    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/items/not-id", token))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("TYPE_MISMATCH"));
  }

  @Test
  void products_lookup_missingQueryParam_returns400() throws Exception {
    String token = obtainAccessToken();
    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/products/lookup", token))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("MISSING_PARAMETER"));
  }

  @Test
  void products_duplicateBarcode_returns409() throws Exception {
    String token = obtainAccessToken();
    String barcode = "7500" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    String body =
        """
        {"name":"Boing","unit":"PIECE","barcode":"%s","trackStock":true}
        """
            .formatted(barcode);

    mockMvc
        .perform(
            AccountTestRequests.postJson("/api/v1/products", body)
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.inventoryItemId").isNumber());

    mockMvc
        .perform(
            AccountTestRequests.postJson("/api/v1/products", body)
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("PRODUCT_BARCODE_ALREADY_EXISTS"));
  }

  @Test
  void productItem_isReadOnlyIdentity_butAcceptsStockSettings() throws Exception {
    String token = obtainAccessToken();
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    MvcResult productRes =
        mockMvc
            .perform(
                AccountTestRequests.postJson(
                        "/api/v1/products",
                        """
                        {"name":"Boing %s","unit":"PIECE","trackStock":true}
                        """
                            .formatted(suffix))
                    .header("Authorization", "Bearer " + token))
            .andExpect(status().isCreated())
            .andReturn();
    String productJson = productRes.getResponse().getContentAsString();
    long productId = extractLongId(productJson, "$.id");
    long itemId = extractLongId(productJson, "$.inventoryItemId");
    String sku = JsonPath.read(productJson, "$.sku");

    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/items/" + itemId, token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.kind").value("PRODUCT"))
        .andExpect(jsonPath("$.productId").value(productId))
        .andExpect(jsonPath("$.saleSku").value(sku));

    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/inventory/items/" + itemId,
                token,
                """
                {"name":"Otro","category":"CONSUMABLE","unit":"PIECE"}
                """))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("ITEM_LINKED_TO_PRODUCT"));

    mockMvc
        .perform(AccountTestRequests.deleteBearer("/api/v1/inventory/items/" + itemId, token))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("ITEM_LINKED_TO_PRODUCT"));

    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/inventory/items/" + itemId + "/stock-settings",
                token,
                """
                {"costPrice": 8.25, "reorderPoint": 6, "reorderQuantity": 24, "status": "ACTIVE"}
                """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("Boing " + suffix))
        .andExpect(jsonPath("$.costPrice").value(8.25))
        .andExpect(jsonPath("$.reorderPoint").value(6))
        .andExpect(jsonPath("$.kind").value("PRODUCT"));
  }

  @Test
  void items_search_filtersByKind() throws Exception {
    String token = obtainAccessToken();
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    String term = "Kind" + suffix;
    long warehouseId = createItem(token, "SKU-" + suffix, term + " caja de pan");
    MvcResult productRes =
        mockMvc
            .perform(
                AccountTestRequests.postJson(
                        "/api/v1/products",
                        """
                        {"name":"%s boing","unit":"PIECE","trackStock":true}
                        """
                            .formatted(term))
                    .header("Authorization", "Bearer " + token))
            .andExpect(status().isCreated())
            .andReturn();
    long productItemId =
        extractLongId(productRes.getResponse().getContentAsString(), "$.inventoryItemId");

    mockMvc
        .perform(
            AccountTestRequests.getBearer(
                "/api/v1/inventory/items?search=" + term + "&kind=WAREHOUSE", token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].id").value(warehouseId))
        .andExpect(jsonPath("$.items[0].kind").value("WAREHOUSE"))
        .andExpect(jsonPath("$.items[0].productId").value(org.hamcrest.Matchers.nullValue()));

    mockMvc
        .perform(
            AccountTestRequests.getBearer(
                "/api/v1/inventory/items?search=" + term + "&kind=PRODUCT", token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].id").value(productItemId))
        .andExpect(jsonPath("$.items[0].kind").value("PRODUCT"));

    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/items?search=" + term, token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(2));
  }

  @Test
  void product_turnOffStock_archivesItem_andRejectsWhenStockOnHand() throws Exception {
    String token = obtainAccessToken();
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    long locId = createWarehouseLocation(token, "WH-UNL-" + suffix, "Unlink WH " + suffix);

    long emptyProductId = createStockedProduct(token, "Vacio " + suffix);
    long emptyItemId = productInventoryItemId(token, emptyProductId);
    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/products/" + emptyProductId,
                token,
                productUpdateJson("Vacio " + suffix, false)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.trackStock").value(false));
    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/items/" + emptyItemId, token))
        .andExpect(status().isNotFound());

    long stockedProductId = createStockedProduct(token, "Lleno " + suffix);
    long stockedItemId = productInventoryItemId(token, stockedProductId);
    createInitialStock(token, stockedItemId, locId, 3);
    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/products/" + stockedProductId,
                token,
                productUpdateJson("Lleno " + suffix, false)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("ITEM_HAS_STOCK"));
    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/items/" + stockedItemId, token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.kind").value("PRODUCT"));
  }

  private long createStockedProduct(String token, String name) throws Exception {
    MvcResult res =
        mockMvc
            .perform(
                AccountTestRequests.postJson(
                        "/api/v1/products",
                        """
                        {"name":"%s","unit":"PIECE","trackStock":true}
                        """
                            .formatted(name))
                    .header("Authorization", "Bearer " + token))
            .andExpect(status().isCreated())
            .andReturn();
    return extractLongId(res.getResponse().getContentAsString(), "$.id");
  }

  private long productInventoryItemId(String token, long productId) throws Exception {
    MvcResult res =
        mockMvc
            .perform(AccountTestRequests.getBearer("/api/v1/products/" + productId, token))
            .andExpect(status().isOk())
            .andReturn();
    return extractLongId(res.getResponse().getContentAsString(), "$.inventoryItemId");
  }

  private static String productUpdateJson(String name, boolean trackStock) {
    return """
        {"name":"%s","unit":"PIECE","status":"ACTIVE","trackStock":%s}
        """
        .formatted(name, trackStock);
  }

  @Test
  void locations_getById_notFound_returns404() throws Exception {
    String token = obtainAccessToken();
    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/locations/999999999", token))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("STORAGE_LOCATION_NOT_FOUND"));
  }

  @Test
  void stock_getById_notFound_returns404() throws Exception {
    String token = obtainAccessToken();
    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/stock/999999999", token))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("INVENTORY_NOT_FOUND"));
  }

  @Test
  void movements_getById_notFound_returns404() throws Exception {
    String token = obtainAccessToken();
    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/movements/999999999", token))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("INVENTORY_MOVEMENT_NOT_FOUND"));
  }

  @Test
  void transactions_getById_notFound_returns404() throws Exception {
    String token = obtainAccessToken();
    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/transactions/999999999", token))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("INVENTORY_TRANSACTION_NOT_FOUND"));
  }

  @Test
  void transactions_out_missingExitReason_returns400() throws Exception {
    String token = obtainAccessToken();
    mockMvc
        .perform(
            AccountTestRequests.postJson(
                    "/api/v1/inventory/transactions/out",
                    """
                    {"notes": "x", "lines": [{"itemId": 1, "locationId": 1, "quantity": 1, "unitCost": 1}]}
                    """)
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
  }

  @Test
  void transactions_out_persistsWasteReason() throws Exception {
    String token = obtainAccessToken();
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    long locId = createWarehouseLocation(token, "WH-SCRAP-" + suffix, "Scrap WH " + suffix);
    long itemId = createItem(token, "SKU-SCRAP-" + suffix, "Scrap item " + suffix);
    String stockBody = "{\"itemId\": %d, \"locationId\": %d, \"initialQuantity\": 5}".formatted(itemId, locId);
    mockMvc
        .perform(
            AccountTestRequests.postJson("/api/v1/inventory/stock", stockBody)
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isCreated());

    String scrapBody =
        """
        {
          "exitReason": "WASTE",
          "notes": "Empaque roto",
          "lines": [{"itemId": %d, "locationId": %d, "quantity": 1, "unitCost": 2.5}]
        }
        """
            .formatted(itemId, locId);

    mockMvc
        .perform(
            AccountTestRequests.postJson("/api/v1/inventory/transactions/out", scrapBody)
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.exitReason").value("WASTE"))
        .andExpect(jsonPath("$.type").value("OUT"));
  }

  @Test
  void transactions_in_emptyLines_returns400() throws Exception {
    String token = obtainAccessToken();
    mockMvc
        .perform(
            AccountTestRequests.postJson("/api/v1/inventory/transactions/in", "{\"lines\":[]}")
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
  }

  @Test
  void stock_createInitialStock_duplicate_returns409() throws Exception {
    String token = obtainAccessToken();
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    long locId = createWarehouseLocation(token, "WH-DUP-" + suffix, "Dup WH " + suffix);
    long itemId = createItem(token, "SKU-DUP-" + suffix, "Item dup " + suffix);

    String stockBody = "{\"itemId\": %d, \"locationId\": %d, \"initialQuantity\": 1}".formatted(itemId, locId);
    mockMvc
        .perform(
            AccountTestRequests.postJson("/api/v1/inventory/stock", stockBody)
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isCreated());

    mockMvc
        .perform(
            AccountTestRequests.postJson("/api/v1/inventory/stock", stockBody)
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("INVENTORY_ALREADY_EXISTS"));
  }

  @Test
  void storageLocation_delete_whenHasInventory_returns409() throws Exception {
    String token = obtainAccessToken();
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    long locId = createWarehouseLocation(token, "WH-NODEL-" + suffix, "No del " + suffix);
    long itemId = createItem(token, "SKU-NODEL-" + suffix, "Item " + suffix);
    String stockBody = "{\"itemId\": %d, \"locationId\": %d, \"initialQuantity\": 5}".formatted(itemId, locId);
    mockMvc
        .perform(
            AccountTestRequests.postJson("/api/v1/inventory/stock", stockBody)
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isCreated());

    mockMvc
        .perform(AccountTestRequests.deleteBearer("/api/v1/inventory/locations/" + locId, token))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("STORAGE_LOCATION_NOT_EMPTY"));
  }

  @Test
  void stock_createInBlockedLocation_returns400ValidationFailed() throws Exception {
    String token = obtainAccessToken();
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    long locId = createWarehouseLocation(token, "WH-BLK-" + suffix, "Blocked " + suffix);
    mockMvc
        .perform(
            put("/api/v1/inventory/locations/" + locId + "/block")
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isOk());

    long itemId = createItem(token, "SKU-BLK-" + suffix, "Item blk " + suffix);
    String stockBody = "{\"itemId\": %d, \"locationId\": %d, \"initialQuantity\": 1}".formatted(itemId, locId);
    mockMvc
        .perform(
            AccountTestRequests.postJson("/api/v1/inventory/stock", stockBody)
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
  }

  @Test
  void inventory_endToEnd_itemLocationStockPurchaseSaleMovements_flow() throws Exception {
    String token = obtainAccessToken();
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    String whCode = "WH-IT-" + suffix;
    String locBody =
        """
            {"code": "%s", "name": "Warehouse %s", "description": "IT", "type": "WAREHOUSE", "maxCapacity": 10000}
            """
            .formatted(whCode, suffix);

    MvcResult locRes =
        mockMvc
            .perform(
                AccountTestRequests.postJson("/api/v1/inventory/locations", locBody)
                    .header("Authorization", "Bearer " + token))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.code").value(whCode))
            .andReturn();
    long locationId = extractLongId(locRes.getResponse().getContentAsString(), "$.id");

    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/locations/tree", token))
        .andExpect(status().isOk());

    mockMvc
        .perform(
            AccountTestRequests.getBearer(
                "/api/v1/inventory/locations/parent/" + locationId + "/children", token))
        .andExpect(status().isOk());

    String zoneBody =
        """
            {
              "code": "ZN-%s",
              "name": "Cold zone",
              "description": "",
              "type": "ZONE",
              "parentId": %d,
              "maxCapacity": 5000
            }
            """
            .formatted(suffix, locationId);
    MvcResult zoneRes =
        mockMvc
            .perform(
                AccountTestRequests.postJson("/api/v1/inventory/locations", zoneBody)
                    .header("Authorization", "Bearer " + token))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.parentId").value(locationId))
            .andReturn();
    long zoneId = extractLongId(zoneRes.getResponse().getContentAsString(), "$.id");

    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/inventory/locations/" + zoneId,
                token,
                """
                    {
                      "code": "ZN-%s",
                      "name": "Cold zone updated",
                      "description": "",
                      "type": "ZONE",
                      "parentId": %d,
                      "maxCapacity": 5000,
                      "occupiedCapacity": 0,
                      "status": "ACTIVE"
                    }
                    """
                    .formatted(suffix, locationId)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("Cold zone updated"));

    String sku = "SKU-FLOW-" + suffix;
    String itemBody = minimalItemCreateJson(sku, "Flow item " + suffix);
    MvcResult itemRes =
        mockMvc
            .perform(
                AccountTestRequests.postJson("/api/v1/inventory/items", itemBody)
                    .header("Authorization", "Bearer " + token))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.name").value("Flow item " + suffix))
            .andReturn();
    long itemId = extractLongId(itemRes.getResponse().getContentAsString(), "$.id");

    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/products/lookup?q=" + sku, token))
        .andExpect(status().isNotFound());

    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/items?search=Flow&page=0&size=20", token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items").isArray())
        .andExpect(jsonPath("$.items[0].name").value("Flow item " + suffix))
        .andExpect(jsonPath("$.metadata").exists());

    mockMvc
        .perform(
            put("/api/v1/inventory/items/" + itemId + "/discontinue")
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("DISCONTINUED"));

    mockMvc
        .perform(
            put("/api/v1/inventory/items/" + itemId + "/activate")
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("ACTIVE"));

    String updateItem =
        """
            {
              "name": "Flow item updated",
              "description": "d",
              "category": "RAW_MATERIAL",
              "unit": "PIECE"
            }
            """;
    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer("/api/v1/inventory/items/" + itemId, token, updateItem))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("Flow item updated"))
        .andExpect(jsonPath("$.category").value("RAW_MATERIAL"))
        .andExpect(jsonPath("$.kind").value("WAREHOUSE"));

    String stockSettings =
        """
            {"costPrice": 11.50, "reorderPoint": 2, "reorderQuantity": 10, "status": "ACTIVE"}
            """;
    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/inventory/items/" + itemId + "/stock-settings", token, stockSettings))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("Flow item updated"))
        .andExpect(jsonPath("$.costPrice").value(11.5))
        .andExpect(jsonPath("$.reorderPoint").value(2))
        .andExpect(jsonPath("$.reorderQuantity").value(10));

    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/items/" + itemId, token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.category").value("RAW_MATERIAL"));

    String stockBody =
        "{\"itemId\": %d, \"locationId\": %d, \"initialQuantity\": 100}".formatted(itemId, locationId);
    MvcResult stockRes =
        mockMvc
            .perform(
                AccountTestRequests.postJson("/api/v1/inventory/stock", stockBody)
                    .header("Authorization", "Bearer " + token))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.availableQuantity").value(100))
            .andReturn();
    long inventoryId = extractLongId(stockRes.getResponse().getContentAsString(), "$.id");

    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/stock/" + inventoryId, token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(inventoryId));

    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/stock/item/" + itemId, token))
        .andExpect(status().isOk());

    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/stock/location/" + locationId, token))
        .andExpect(status().isOk());

    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/stock/summary?search=Flow&page=0&size=10", token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items").isArray())
        .andExpect(jsonPath("$.items[0].name").value("Flow item updated"))
        .andExpect(jsonPath("$.items[0].availableQuantity").value(100))
        .andExpect(jsonPath("$.items[0].totalQuantity").value(100));

    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/stock/low-stock?page=0&size=10", token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items").isArray());

    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/stock/out-of-stock?page=0&size=10", token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items").isArray());

    String extRef = "PO-IT-" + suffix;
    String purchaseBody =
        """
            {
              "externalReference": "%s",
              "notes": "IT purchase",
              "lines": [{"itemId": %d, "locationId": %d, "quantity": 20, "unitCost": 5.25}]
            }
            """
            .formatted(extRef, itemId, locationId);

    MvcResult purchaseRes =
        mockMvc
            .perform(
                AccountTestRequests.postJson(
                        "/api/v1/inventory/transactions/in", purchaseBody)
                    .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("COMPLETED"))
            .andExpect(jsonPath("$.type").value("IN"))
            .andReturn();
    long purchaseTxId = extractLongId(purchaseRes.getResponse().getContentAsString(), "$.id");

    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/transactions/" + purchaseTxId, token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(purchaseTxId));

    mockMvc
        .perform(
            AccountTestRequests.getBearer(
                "/api/v1/inventory/movements/by-reference?referenceNumber=" + extRef, token))
        .andExpect(status().isOk());

    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/movements/item/" + itemId, token))
        .andExpect(status().isOk());

    mockMvc
        .perform(
            AccountTestRequests.getBearer("/api/v1/inventory/movements/location/" + locationId, token))
        .andExpect(status().isOk());

    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/movements?page=0&size=20", token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items").isArray());

    String withdrawalBody =
        """
            {
              "externalReference": "SO-%s",
              "exitReason": "WITHDRAWAL",
              "lines": [{"itemId": %d, "locationId": %d, "quantity": 5, "unitCost": 5.00}]
            }
            """
            .formatted(suffix, itemId, locationId);
    mockMvc
        .perform(
            AccountTestRequests.postJson("/api/v1/inventory/transactions/out", withdrawalBody)
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("COMPLETED"))
        .andExpect(jsonPath("$.type").value("OUT"))
        .andExpect(jsonPath("$.exitReason").value("WITHDRAWAL"));

    mockMvc
        .perform(AccountTestRequests.deleteBearer("/api/v1/inventory/items/" + itemId, token))
        .andExpect(status().isNoContent());

    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/items/" + itemId, token))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("ITEM_NOT_FOUND"));
  }

  @Test
  void movements_searchByHeadquarterId_filtersToRequestedBranch() throws Exception {
    TokenPair admin = obtainToken(Set.of(Role.ADMIN));
    long hq1 = createHeadquarter(admin.token(), "MOV-HQ1-" + UUID.randomUUID());
    long hq2 = createHeadquarter(admin.token(), "MOV-HQ2-" + UUID.randomUUID());
    putPosSettings(admin.token(), hq1);
    putPosSettings(admin.token(), hq2);
    long loc1 = findPosLocationId(admin.token(), hq1);
    long loc2 = findPosLocationId(admin.token(), hq2);

    long item1 = createItem(admin.token(), "SKU-MOV1-" + UUID.randomUUID(), "Mov item 1");
    long item2 = createItem(admin.token(), "SKU-MOV2-" + UUID.randomUUID(), "Mov item 2");
    createInitialStock(admin.token(), item1, loc1, 5);
    createInitialStock(admin.token(), item2, loc2, 7);

    MvcResult hq1Movements =
        mockMvc
            .perform(
                AccountTestRequests.getBearer(
                    "/api/v1/inventory/movements?headquarterId=" + hq1 + "&page=0&size=50",
                    admin.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items").isArray())
            .andExpect(jsonPath("$.items.length()").value(greaterThanOrEqualTo(1)))
            .andReturn();

    MvcResult hq2Movements =
        mockMvc
            .perform(
                AccountTestRequests.getBearer(
                    "/api/v1/inventory/movements?headquarterId=" + hq2 + "&page=0&size=50",
                    admin.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items").isArray())
            .andExpect(jsonPath("$.items.length()").value(greaterThanOrEqualTo(1)))
            .andReturn();

    List<Number> hq1Dest =
        JsonPath.read(hq1Movements.getResponse().getContentAsString(), "$.items[*].destinationLocationId");
    List<Number> hq2Dest =
        JsonPath.read(hq2Movements.getResponse().getContentAsString(), "$.items[*].destinationLocationId");

    assertFalse(hq1Dest.isEmpty());
    assertFalse(hq2Dest.isEmpty());
    assertTrue(
        hq1Dest.stream().allMatch(id -> id != null && id.longValue() == loc1),
        "hq1 movements must only use loc1");
    assertTrue(
        hq2Dest.stream().allMatch(id -> id != null && id.longValue() == loc2),
        "hq2 movements must only use loc2");
    assertTrue(hq1Dest.stream().noneMatch(id -> id != null && id.longValue() == loc2));
    assertTrue(hq2Dest.stream().noneMatch(id -> id != null && id.longValue() == loc1));
  }

  @Test
  void directorWithoutAssignment_canQueryMovementsForConcreteHeadquarter() throws Exception {
    TokenPair admin = obtainToken(Set.of(Role.ADMIN));
    long hq = createHeadquarter(admin.token(), "MOV-DIR-" + UUID.randomUUID());
    putPosSettings(admin.token(), hq);
    long loc = findPosLocationId(admin.token(), hq);
    long itemId = createItem(admin.token(), "SKU-DIR-" + UUID.randomUUID(), "Director mov item");
    createInitialStock(admin.token(), itemId, loc, 3);

    TokenPair director = obtainToken(Set.of(Role.DIRECTOR));
    mockMvc
        .perform(
            AccountTestRequests.getBearer(
                "/api/v1/inventory/movements?headquarterId=" + hq + "&page=0&size=20",
                director.token()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items").isArray())
        .andExpect(jsonPath("$.items.length()").value(greaterThanOrEqualTo(1)));
  }

  @Test
  void managerForbiddenOnItemDelete_adminCanDelete() throws Exception {
    TokenPair admin = obtainToken(Set.of(Role.ADMIN));
    TokenPair manager = obtainToken(Set.of(Role.MANAGER));
    long itemId = createItem(admin.token(), "SKU-DEL-" + UUID.randomUUID(), "Global item");

    mockMvc
        .perform(AccountTestRequests.deleteBearer("/api/v1/inventory/items/" + itemId, manager.token()))
        .andExpect(status().isForbidden());

    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/inventory/items/" + itemId, admin.token()))
        .andExpect(status().isOk());

    mockMvc
        .perform(AccountTestRequests.deleteBearer("/api/v1/inventory/items/" + itemId, admin.token()))
        .andExpect(status().isNoContent());
  }

  @Test
  void managerForbiddenOnRawAdjustment_adminCanAdjust() throws Exception {
    TokenPair admin = obtainToken(Set.of(Role.ADMIN));
    TokenPair manager = obtainToken(Set.of(Role.MANAGER));
    long hq = createHeadquarter(admin.token(), "ADJ-HQ-" + UUID.randomUUID());
    assignHeadquarters(admin.token(), manager.userId(), hq);
    putPosSettings(admin.token(), hq);

    long locationId = findPosLocationId(admin.token(), hq);
    long itemId = createItem(admin.token(), "SKU-ADJ-" + UUID.randomUUID(), "Adjust item");
    createInitialStock(admin.token(), itemId, locationId, 10);

    String adjustmentBody =
        """
            {
              "lines": [{"itemId": %d, "locationId": %d, "countedQuantity": 12, "reason": "Audit fix"}]
            }
            """
            .formatted(itemId, locationId);

    mockMvc
        .perform(
            AccountTestRequests.postJson("/api/v1/inventory/transactions/adjustment", adjustmentBody)
                .header("Authorization", "Bearer " + manager.token()))
        .andExpect(status().isForbidden());

    mockMvc
        .perform(
            AccountTestRequests.postJson("/api/v1/inventory/transactions/adjustment", adjustmentBody)
                .header("Authorization", "Bearer " + admin.token()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.type").value("ADJUSTMENT"));
  }

  @Test
  void adjustment_setsCountedQuantity_andWasteAllowsNegative() throws Exception {
    TokenPair admin = obtainToken(Set.of(Role.ADMIN));
    long hq = createHeadquarter(admin.token(), "CNT-HQ-" + UUID.randomUUID());
    putPosSettings(admin.token(), hq);

    long locationId = findPosLocationId(admin.token(), hq);
    long itemId = createItem(admin.token(), "SKU-CNT-" + UUID.randomUUID(), "Count item");
    createInitialStock(admin.token(), itemId, locationId, 8);

    mockMvc
        .perform(
            AccountTestRequests.getBearer("/api/v1/inventory/movements/item/" + itemId, admin.token()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].type").value("IN"))
        .andExpect(jsonPath("$[0].quantity").value(8));

    mockMvc
        .perform(
            AccountTestRequests.postJson(
                    "/api/v1/inventory/transactions/adjustment",
                    """
                    {"lines":[{"itemId":%d,"locationId":%d,"countedQuantity":6,"reason":"Snapshot"}]}
                    """
                        .formatted(itemId, locationId))
                .header("Authorization", "Bearer " + admin.token()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.type").value("ADJUSTMENT"))
        .andExpect(jsonPath("$.status").value("COMPLETED"));

    mockMvc
        .perform(
            AccountTestRequests.getBearer("/api/v1/inventory/stock/item/" + itemId, admin.token()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].availableQuantity").value(6));

    mockMvc
        .perform(
            AccountTestRequests.postJson(
                    "/api/v1/inventory/transactions/out",
                    """
                    {"exitReason":"WASTE","notes":"short theoretical stock","lines":[{"itemId":%d,"locationId":%d,"quantity":10,"unitCost":1}]}
                    """
                        .formatted(itemId, locationId))
                .header("Authorization", "Bearer " + admin.token()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.type").value("OUT"))
        .andExpect(jsonPath("$.exitReason").value("WASTE"));

    mockMvc
        .perform(
            AccountTestRequests.getBearer("/api/v1/inventory/stock/item/" + itemId, admin.token()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].availableQuantity").value(-4));
  }

  private record TokenPair(String token, Long userId) {}

  private TokenPair obtainToken(Set<Role> roles) throws Exception {
    String email = "it-inv-role-" + UUID.randomUUID() + "@mail.com";
    String phone =
        "+52"
            + String.format(
                "%010d", Math.abs(ThreadLocalRandom.current().nextLong()) % 10_000_000_000L);
    String password = "Str0ngPass!";
    mockMvc
        .perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(AccountTestRequests.validRegisterJson(email, phone, password)))
        .andExpect(status().isCreated());

    UserJpaEntity user =
        userJpaRepository
            .findByEmailAndDeletedAtIsNull(email)
            .orElseThrow(() -> new AssertionError("user missing"));
    user.setAccountStatus(AccountStatus.ACTIVE);
    user.setRoles(new LinkedHashSet<>(roles));
    userJpaRepository.saveAndFlush(user);

    MvcResult login =
        mockMvc
            .perform(
                AccountTestRequests.postJson(
                    "/api/v1/auth/login", AccountTestRequests.loginJson(email, password)))
            .andExpect(status().isOk())
            .andReturn();
    return new TokenPair(
        JsonPath.read(login.getResponse().getContentAsString(), "$.accessToken"), user.getId());
  }

  private long createHeadquarter(String token, String name) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                AccountTestRequests.postJsonBearer(
                    "/api/v1/headquarters",
                    token,
                    """
                    {"name":"%s","address":"Test 1","description":"INV IT"}
                    """
                        .formatted(name)))
            .andExpect(status().isCreated())
            .andReturn();
    return extractLongId(result.getResponse().getContentAsString(), "$.id");
  }

  private void assignHeadquarters(String adminToken, long userId, long headquarterId)
      throws Exception {
    mockMvc
        .perform(
            AccountTestRequests.postJsonBearer(
                "/api/v1/users/management/" + userId + "/headquarters",
                adminToken,
                """
                {"headquarterIds":[%d]}
                """
                    .formatted(headquarterId)))
        .andExpect(status().isOk());
  }

  private void putPosSettings(String token, long hqId) throws Exception {
    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/headquarters/" + hqId + "/pos-settings",
                token,
                """
                {
                  "currency": "MXN",
                  "catalogStaleWarnHours": 24,
                  "catalogStaleBlockHours": 72,
                  "openAmountCategories": ["MISC"],
                  "defaultNegativeStockLimit": 10
                }
                """))
        .andExpect(status().isOk());
  }

  private long findPosLocationId(String token, long hqId) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                AccountTestRequests.getBearer(
                    "/api/v1/inventory/locations?type=POS&headquarterId=" + hqId + "&page=0&size=20",
                    token))
            .andExpect(status().isOk())
            .andReturn();
    return extractLongId(result.getResponse().getContentAsString(), "$.items[0].id");
  }

  private void createInitialStock(String token, long itemId, long locationId, int quantity)
      throws Exception {
    String body =
        """
            {"itemId": %d, "locationId": %d, "initialQuantity": %d}
            """
            .formatted(itemId, locationId, quantity);
    mockMvc
        .perform(
            AccountTestRequests.postJson("/api/v1/inventory/stock", body)
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isCreated());
  }

  private long createWarehouseLocation(String token, String code, String name) throws Exception {
    String body =
        """
            {"code": "%s", "name": "%s", "description": "", "type": "WAREHOUSE", "maxCapacity": 1000}
            """
            .formatted(code, name);
    MvcResult r =
        mockMvc
            .perform(
                AccountTestRequests.postJson("/api/v1/inventory/locations", body)
                    .header("Authorization", "Bearer " + token))
            .andExpect(status().isCreated())
            .andReturn();
    return extractLongId(r.getResponse().getContentAsString(), "$.id");
  }

  private long createItem(String token, String sku, String name) throws Exception {
    MvcResult r =
        mockMvc
            .perform(
                AccountTestRequests.postJson(
                        "/api/v1/inventory/items", minimalItemCreateJson(sku, name))
                    .header("Authorization", "Bearer " + token))
            .andExpect(status().isCreated())
            .andReturn();
    return extractLongId(r.getResponse().getContentAsString(), "$.id");
  }

  private static String minimalItemCreateJson(String sku, String name) {
    return """
        {
          "name": "%s",
          "description": "IT",
          "costPrice": 10.00,
          "category": "CONSUMABLE",
          "unit": "PIECE",
          "reorderPoint": 0,
          "reorderQuantity": 0
        }
        """
        .formatted(name.replace("\\", "\\\\").replace("\"", "\\\""));
  }

  private static long extractLongId(String json, String path) {
    Number n = JsonPath.read(json, path);
    return n.longValue();
  }

  private static long readLong(String json, String path) {
    return ((Number) JsonPath.read(json, path)).longValue();
  }

  private static double readDouble(String json, String path) {
    return ((Number) JsonPath.read(json, path)).doubleValue();
  }

  private String obtainAccessToken() throws Exception {
    String email = "it-inv-" + UUID.randomUUID() + "@mail.com";
    String phone =
        "+52"
            + String.format(
                "%010d", Math.abs(ThreadLocalRandom.current().nextLong()) % 10_000_000_000L);
    String password = "Str0ngPass!";
    mockMvc
        .perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(AccountTestRequests.validRegisterJson(email, phone, password)))
        .andExpect(status().isCreated());

    UserJpaEntity u =
        userJpaRepository
            .findByEmailAndDeletedAtIsNull(email)
            .orElseThrow(() -> new AssertionError("user missing"));
    u.setAccountStatus(AccountStatus.ACTIVE);
    u.setRoles(new LinkedHashSet<>(Set.of(Role.ADMIN)));
    userJpaRepository.saveAndFlush(u);

    MvcResult login =
        mockMvc
            .perform(
                AccountTestRequests.postJson(
                    "/api/v1/auth/login", AccountTestRequests.loginJson(email, password)))
            .andExpect(status().isOk())
            .andReturn();
    return JsonPath.read(login.getResponse().getContentAsString(), "$.accessToken");
  }
}
