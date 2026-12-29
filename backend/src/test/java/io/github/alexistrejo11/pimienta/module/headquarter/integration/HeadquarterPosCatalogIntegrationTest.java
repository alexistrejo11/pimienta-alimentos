package io.github.alexistrejo11.pimienta.module.headquarter.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.alexistrejo11.pimienta.module.account.integration.AccountTestRequests;
import io.github.alexistrejo11.pimienta.module.account.user.core.domain.enums.AccountStatus;
import io.github.alexistrejo11.pimienta.module.account.user.core.domain.enums.Role;
import io.github.alexistrejo11.pimienta.module.account.user.infrastructure.adapter.out.persistence.UserJpaEntity;
import io.github.alexistrejo11.pimienta.module.account.user.infrastructure.adapter.out.persistence.UserJpaRepository;
import io.github.alexistrejo11.pimienta.module.pos.infrastructure.adapter.outbound.persistence.repository.PosChangeLogSpringDataRepository;
import java.util.LinkedHashSet;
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
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
class HeadquarterPosCatalogIntegrationTest {

  @Autowired private MockMvc mockMvc;

  @Autowired private UserJpaRepository userJpaRepository;

  @Autowired private PosChangeLogSpringDataRepository changeLogRepository;

  @Test
  void posSettings_withoutToken_returns401() throws Exception {
    mockMvc
        .perform(get("/api/v1/headquarters/1/pos-settings"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void posCatalog_withoutToken_returns401() throws Exception {
    mockMvc
        .perform(get("/api/v1/headquarters/1/pos-catalog"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void posSettings_upsertGet_ensuresPosLocation() throws Exception {
    String token = obtainAccessToken();
    long hqId = createHeadquarter(token, "POS-HQ-" + UUID.randomUUID());

    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/headquarters/" + hqId + "/pos-settings", token))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("HEADQUARTER_POS_SETTINGS_NOT_FOUND"));

    String body =
        """
        {
          "currency": "MXN",
          "catalogStaleWarnHours": 24,
          "catalogStaleBlockHours": 72,
          "openAmountCategories": [" MISC ", "misc", "SERVICE", ""],
          "allowOpenProducts": true,
          "defaultNegativeStockLimit": 10
        }
        """;

    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/headquarters/" + hqId + "/pos-settings", token, body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.headquarterId").value(hqId))
        .andExpect(jsonPath("$.currency").value("MXN"))
        .andExpect(jsonPath("$.catalogStaleWarnHours").value(24))
        .andExpect(jsonPath("$.openAmountCategories", hasSize(2)))
        .andExpect(jsonPath("$.openAmountCategories[0]").value("MISC"))
        .andExpect(jsonPath("$.openAmountCategories[1]").value("SERVICE"))
        .andExpect(jsonPath("$.allowOpenProducts").value(true))
        .andExpect(jsonPath("$.stockless").value(false))
        .andExpect(jsonPath("$.highSaleWarningCentavos").value(1000000))
        .andExpect(jsonPath("$.highChangeWarningCentavos").value(100000));

    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/headquarters/" + hqId + "/pos-settings",
                token,
                "{\"highSaleWarningCentavos\":500000,\"highChangeWarningCentavos\":50000}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.highSaleWarningCentavos").value(500000))
        .andExpect(jsonPath("$.highChangeWarningCentavos").value(50000));

    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/headquarters/" + hqId + "/pos-settings",
                token,
                "{\"currency\":\"MXN\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.highSaleWarningCentavos").value(500000))
        .andExpect(jsonPath("$.highChangeWarningCentavos").value(50000));

    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/headquarters/" + hqId + "/pos-settings",
                token,
                "{\"highSaleWarningCentavos\":0,\"highChangeWarningCentavos\":0}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.highSaleWarningCentavos").value(0))
        .andExpect(jsonPath("$.highChangeWarningCentavos").value(0));

    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/headquarters/" + hqId + "/pos-settings",
                token,
                "{\"highSaleWarningCentavos\":-1}"))
        .andExpect(status().isBadRequest());

    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/headquarters/" + hqId + "/pos-settings",
                token,
                "{\"highChangeWarningCentavos\":-1}"))
        .andExpect(status().isBadRequest());

    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/headquarters/" + hqId + "/pos-settings", token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.currency").value("MXN"))
        .andExpect(jsonPath("$.allowOpenProducts").value(true));

    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/headquarters/" + hqId + "/pos-settings",
                token,
                "{\"allowOpenProducts\":false}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.allowOpenProducts").value(false))
        .andExpect(jsonPath("$.openAmountCategories", hasSize(2)));

    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/headquarters/" + hqId + "/pos-settings",
                token,
                "{\"stockless\":true}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.stockless").value(true))
        .andExpect(jsonPath("$.allowOpenProducts").value(false));

    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/headquarters/" + hqId + "/pos-settings",
                token,
                "{\"allowOpenProducts\":true,\"openAmountCategories\":[]}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("INVALID_ARGUMENT"));

    String expectedCode = "POS-" + hqId;
    MvcResult locations =
        mockMvc
            .perform(
                AccountTestRequests.getBearer(
                    "/api/v1/inventory/locations?page=0&size=100&type=POS", token))
            .andExpect(status().isOk())
            .andReturn();
    String json = locations.getResponse().getContentAsString();
    org.junit.jupiter.api.Assertions.assertTrue(
        json.contains("\"code\":\"" + expectedCode + "\"")
            || json.contains("\"code\": \"" + expectedCode + "\""),
        "Expected POS location code " + expectedCode + " in: " + json);
    org.junit.jupiter.api.Assertions.assertTrue(
        json.contains("\"headquarterId\":" + hqId)
            || json.contains("\"headquarterId\": " + hqId),
        "Expected headquarterId " + hqId + " in: " + json);
  }

  @Test
  void posCatalog_putGetList_flow() throws Exception {
    String token = obtainAccessToken();
    long hqId = createHeadquarter(token, "CAT-HQ-" + UUID.randomUUID());
    long itemId = createItem(token, "SKU-POS-" + UUID.randomUUID(), "POS Item");

    String catalogBody =
        """
        {
          "saleCategory": "BEVERAGE",
          "salePrice": 25.50,
          "available": true,
          "stockPolicy": "CONTROLLED",
          "negativeStockLimit": 5
        }
        """;

    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/headquarters/" + hqId + "/pos-catalog/" + itemId, token, catalogBody))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.headquarterId").value(hqId))
        .andExpect(jsonPath("$.productId").value(itemId))
        .andExpect(jsonPath("$.saleCategory").value("BEVERAGE"))
        .andExpect(jsonPath("$.salePrice").value(25.50))
        .andExpect(jsonPath("$.stockPolicy").value("CONTROLLED"));

    mockMvc
        .perform(
            AccountTestRequests.getBearer(
                "/api/v1/headquarters/" + hqId + "/pos-catalog/" + itemId, token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.saleCategory").value("BEVERAGE"));

    mockMvc
        .perform(
            AccountTestRequests.getBearer(
                "/api/v1/headquarters/" + hqId + "/pos-catalog?page=0&size=20", token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items", hasSize(1)))
        .andExpect(jsonPath("$.items[0].productId").value(itemId));

    mockMvc
        .perform(
            AccountTestRequests.getBearer(
                "/api/v1/headquarters/" + hqId + "/pos-catalog?page=0&size=20&search=SKU", token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items", hasSize(1)))
        .andExpect(jsonPath("$.items[0].productId").value(itemId));
  }

  @Test
  void posCatalog_hasBarcodeFilter() throws Exception {
    String token = obtainAccessToken();
    long hqId = createHeadquarter(token, "BC-FILTER-" + UUID.randomUUID());
    String barcode = "750" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    long withBarcode = createProduct(token, "Boing", barcode, true);
    long withoutBarcode = createProduct(token, "Chilaquiles", null, true);
    String catalogBody =
        """
        {"saleCategory":"BEVERAGE","salePrice":18.00,"available":true,"stockPolicy":"CONTROLLED"}
        """;

    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/headquarters/" + hqId + "/pos-catalog/" + withBarcode, token, catalogBody))
        .andExpect(status().isOk());
    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/headquarters/" + hqId + "/pos-catalog/" + withoutBarcode,
                token,
                catalogBody))
        .andExpect(status().isOk());

    mockMvc
        .perform(
            AccountTestRequests.getBearer(
                "/api/v1/headquarters/" + hqId + "/pos-catalog?page=0&size=20&hasBarcode=true",
                token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items", hasSize(1)))
        .andExpect(jsonPath("$.items[0].productId").value(withBarcode));

    mockMvc
        .perform(
            AccountTestRequests.getBearer(
                "/api/v1/headquarters/" + hqId + "/pos-catalog?page=0&size=20&hasBarcode=false",
                token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items", hasSize(1)))
        .andExpect(jsonPath("$.items[0].productId").value(withoutBarcode));
  }

  @Test
  void posCatalog_candidates_returnsOnlySellableUnassignedItems() throws Exception {
    String token = obtainAccessToken();
    long hqId = createHeadquarter(token, "CANDIDATE-HQ-" + UUID.randomUUID());
    long candidateId = createItem(token, "SKU-CANDIDATE-" + UUID.randomUUID(), "Candidate");
    createWarehouseItem(token, "Plancha");

    String candidateMatch = "$[?(@.id == " + candidateId + ")]";
    mockMvc
        .perform(AccountTestRequests.getBearer(
            "/api/v1/headquarters/" + hqId + "/pos-catalog/candidates", token))
        .andExpect(status().isOk())
        .andExpect(jsonPath(candidateMatch, hasSize(1)))
        .andExpect(jsonPath(candidateMatch + ".name", hasItem("Candidate")))
        .andExpect(jsonPath(candidateMatch + ".trackStock", hasItem(true)));

    String catalogBody = """
        {"saleCategory":"BEVERAGE","salePrice":25.50,"available":true,"stockPolicy":"CONTROLLED"}
        """;
    mockMvc.perform(AccountTestRequests.putJsonBearer(
        "/api/v1/headquarters/" + hqId + "/pos-catalog/" + candidateId, token, catalogBody))
        .andExpect(status().isOk());

    mockMvc
        .perform(AccountTestRequests.getBearer(
            "/api/v1/headquarters/" + hqId + "/pos-catalog/candidates", token))
        .andExpect(status().isOk())
        .andExpect(jsonPath(candidateMatch, hasSize(0)));
  }

  @Test
  void posCatalog_retiredOffer_isVisibleOnlyWhenRequested() throws Exception {
    String token = obtainAccessToken();
    long hqId = createHeadquarter(token, "RETIRED-HQ-" + UUID.randomUUID());
    long productId = createProduct(token, "Cafe de olla", null, true);
    String catalogBody =
        """
        {"saleCategory":"BEVERAGE","salePrice":18.00,"available":true,"stockPolicy":"CONTROLLED"}
        """;

    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/headquarters/" + hqId + "/pos-catalog/" + productId, token, catalogBody))
        .andExpect(status().isOk());

    mockMvc
        .perform(AccountTestRequests.deleteBearer(
            "/api/v1/headquarters/" + hqId + "/pos-catalog/" + productId, token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.deletedAt").isNotEmpty());

    mockMvc
        .perform(
            AccountTestRequests.getBearer(
                "/api/v1/headquarters/" + hqId + "/pos-catalog/" + productId, token))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("HEADQUARTER_ITEM_NOT_FOUND"));

    mockMvc
        .perform(
            AccountTestRequests.getBearer(
                "/api/v1/headquarters/"
                    + hqId
                    + "/pos-catalog/"
                    + productId
                    + "?includeRetired=true",
                token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.productId").value(productId))
        .andExpect(jsonPath("$.salePrice").value(18.00))
        .andExpect(jsonPath("$.deletedAt").isNotEmpty());

    mockMvc
        .perform(
            AccountTestRequests.getBearer(
                "/api/v1/headquarters/" + hqId + "/pos-catalog/retired", token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].productId").value(productId))
        .andExpect(jsonPath("$[0].deletedAt").isNotEmpty());

    mockMvc
        .perform(
            AccountTestRequests.getBearer(
                "/api/v1/headquarters/" + hqId + "/pos-catalog?page=0&size=20", token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items", hasSize(0)));

    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/headquarters/" + hqId + "/pos-catalog/" + productId, token, catalogBody))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.deletedAt").value(nullValue()));

    mockMvc
        .perform(
            AccountTestRequests.getBearer(
                "/api/v1/headquarters/"
                    + hqId
                    + "/pos-catalog/"
                    + productId
                    + "?includeRetired=true",
                token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.deletedAt").value(nullValue()));

    mockMvc
        .perform(
            AccountTestRequests.getBearer(
                "/api/v1/headquarters/" + hqId + "/pos-catalog/retired", token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(0)));
  }

  @Test
  void posCatalog_retiredOffer_neverOffered_returns404() throws Exception {
    String token = obtainAccessToken();
    long hqId = createHeadquarter(token, "NEVER-HQ-" + UUID.randomUUID());
    long productId = createProduct(token, "Agua", null, true);

    mockMvc
        .perform(
            AccountTestRequests.getBearer(
                "/api/v1/headquarters/"
                    + hqId
                    + "/pos-catalog/"
                    + productId
                    + "?includeRetired=true",
                token))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("HEADQUARTER_ITEM_NOT_FOUND"));
  }

  @Test
  void posCatalog_controlledWithoutStock_returns409() throws Exception {
    String token = obtainAccessToken();
    long hqId = createHeadquarter(token, "NO-STOCK-" + UUID.randomUUID());
    long productId = createProduct(token, "Chapata", null, false);

    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/headquarters/" + hqId + "/pos-catalog/" + productId,
                token,
                """
                {"saleCategory":"BEVERAGE","salePrice":18.00,"available":true,"stockPolicy":"CONTROLLED"}
                """))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("PRODUCT_STOCK_REQUIRED"));
  }

  @Test
  void productBarcode_duplicate_returns409() throws Exception {
    String token = obtainAccessToken();
    String barcode = "BC-" + UUID.randomUUID();

    mockMvc
        .perform(
            AccountTestRequests.postJson(
                    "/api/v1/products", productJson("A", barcode, false))
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isCreated());

    mockMvc
        .perform(
            AccountTestRequests.postJson(
                    "/api/v1/products", productJson("B", barcode, false))
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("PRODUCT_BARCODE_ALREADY_EXISTS"));
  }

  @Test
  void productSku_omittedKeepsValue_blankAndReservedAreRejected() throws Exception {
    String token = obtainAccessToken();
    long id = createProduct(token, "SKU keep", "BAR-" + UUID.randomUUID(), false);
    String original = skuOf(token, id);

    mockMvc
        .perform(updateProductRequest(token, id, "SKU keep", null, null))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.sku").value(original));

    mockMvc
        .perform(updateProductRequest(token, id, "SKU keep", null, original))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.sku").value(original));

    mockMvc
        .perform(updateProductRequest(token, id, "SKU keep", null, "  "))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));

    mockMvc
        .perform(updateProductRequest(token, id, "SKU keep", null, "caf-999999"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("PRODUCT_SKU_RESERVED"));
  }

  @Test
  void productSku_duplicateAndBarcodeCross_return409() throws Exception {
    String token = obtainAccessToken();
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    long a = createProduct(token, "Cruzado A", "BAR-A-" + suffix, false);
    long b = createProduct(token, "Cruzado B", "BAR-B-" + suffix, false);
    String custom = "MENU-" + suffix;
    mockMvc
        .perform(updateProductRequest(token, a, "Cruzado A", "BAR-A-" + suffix, custom))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.sku").value(custom));

    mockMvc
        .perform(updateProductRequest(token, b, "Cruzado B", "BAR-B-" + suffix, custom.toLowerCase()))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("PRODUCT_SKU_ALREADY_EXISTS"));

    mockMvc
        .perform(updateProductRequest(token, b, "Cruzado B", "BAR-B-" + suffix, "BAR-A-" + suffix))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("PRODUCT_SKU_ALREADY_EXISTS"));

    mockMvc
        .perform(updateProductRequest(token, b, "Cruzado B", custom, null))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("PRODUCT_BARCODE_ALREADY_EXISTS"));

    mockMvc
        .perform(
            AccountTestRequests.postJson("/api/v1/products", productJson("Cruzado C", custom, false))
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("PRODUCT_BARCODE_ALREADY_EXISTS"));
  }

  @Test
  void productSku_changePublishesToEverySedeWithoutChangingOffers() throws Exception {
    String token = obtainAccessToken();
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    long hqA = createHeadquarter(token, "SKU-A-" + suffix);
    long hqB = createHeadquarter(token, "SKU-B-" + suffix);
    long id = createProduct(token, "Tamal", "BAR-" + suffix, false);
    long offerA = putOffer(token, hqA, id, "18.00");
    long offerB = putOffer(token, hqB, id, "22.00");
    long beforeA = changeLogRepository.findFirstByHeadquarterIdOrderBySequenceDesc(hqA).orElseThrow().getSequence();
    long beforeB = changeLogRepository.findFirstByHeadquarterIdOrderBySequenceDesc(hqB).orElseThrow().getSequence();

    String next = "TAMAL-" + suffix;
    mockMvc
        .perform(updateProductRequest(token, id, "Tamal", "BAR-" + suffix, next))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(id))
        .andExpect(jsonPath("$.sku").value(next));

    assertLatestChange(hqA, beforeA, id);
    assertLatestChange(hqB, beforeB, id);
    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/headquarters/" + hqB + "/pos-catalog/" + id, token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(offerB))
        .andExpect(jsonPath("$.productSku").value(next))
        .andExpect(jsonPath("$.salePrice").value(22.00));
    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/headquarters/" + hqA + "/pos-catalog/" + id, token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(offerA))
        .andExpect(jsonPath("$.salePrice").value(18.00));
  }

  private void assertLatestChange(long hqId, long previous, long productId) {
    var latest = changeLogRepository.findFirstByHeadquarterIdOrderBySequenceDesc(hqId).orElseThrow();
    assertThat(latest.getSequence()).isGreaterThan(previous);
    assertThat(latest.getEntityType()).isEqualTo("CATALOG_ITEM");
    assertThat(latest.getEntityId()).isEqualTo(String.valueOf(productId));
  }

  private long putOffer(String token, long hqId, long productId, String price) throws Exception {
    String body =
        """
        {"saleCategory": "Antojitos", "salePrice": %s, "available": true, "stockPolicy": "NOT_CONTROLLED"}
        """
            .formatted(price);
    MvcResult r =
        mockMvc
            .perform(
                AccountTestRequests.putJsonBearer(
                    "/api/v1/headquarters/" + hqId + "/pos-catalog/" + productId, token, body))
            .andExpect(status().isOk())
            .andReturn();
    return extractLongId(r.getResponse().getContentAsString(), "$.id");
  }

  private String skuOf(String token, long id) throws Exception {
    MvcResult r =
        mockMvc
            .perform(AccountTestRequests.getBearer("/api/v1/products/" + id, token))
            .andExpect(status().isOk())
            .andReturn();
    return JsonPath.read(r.getResponse().getContentAsString(), "$.sku");
  }

  private static RequestBuilder updateProductRequest(
      String token, long id, String name, String barcode, String sku) {
    String barcodeField = barcode == null ? "" : ", \"barcode\": \"%s\"".formatted(barcode);
    String skuField = sku == null ? "" : ", \"sku\": \"%s\"".formatted(sku);
    String body =
        """
        {"name": "%s", "unit": "PIECE", "status": "ACTIVE", "trackStock": false%s%s}
        """
            .formatted(name, barcodeField, skuField);
    return AccountTestRequests.putJsonBearer("/api/v1/products/" + id, token, body);
  }

  private long createHeadquarter(String token, String name) throws Exception {
    String body =
        """
        {"name": "%s", "address": "Addr", "description": "d"}
        """
            .formatted(name);
    MvcResult r =
        mockMvc
            .perform(
                AccountTestRequests.postJson("/api/v1/headquarters", body)
                    .header("Authorization", "Bearer " + token))
            .andExpect(status().isCreated())
            .andReturn();
    return extractLongId(r.getResponse().getContentAsString(), "$.id");
  }

  private long createItem(String token, String sku, String name) throws Exception {
    return createProduct(token, name, sku, true);
  }

  private long createProduct(String token, String name, String barcode, boolean trackStock)
      throws Exception {
    MvcResult r =
        mockMvc
            .perform(
                AccountTestRequests.postJson(
                        "/api/v1/products", productJson(name, barcode, trackStock))
                    .header("Authorization", "Bearer " + token))
            .andExpect(status().isCreated())
            .andReturn();
    return extractLongId(r.getResponse().getContentAsString(), "$.id");
  }

  private long createWarehouseItem(String token, String name) throws Exception {
    String body =
        """
        {
          "name": "%s",
          "costPrice": 10.00,
          "category": "MACHINE",
          "unit": "PIECE",
          "reorderPoint": 0,
          "reorderQuantity": 0
        }
        """
            .formatted(name);
    MvcResult r =
        mockMvc
            .perform(
                AccountTestRequests.postJson("/api/v1/inventory/items", body)
                    .header("Authorization", "Bearer " + token))
            .andExpect(status().isCreated())
            .andReturn();
    return extractLongId(r.getResponse().getContentAsString(), "$.id");
  }

  private static String productJson(String name, String barcode, boolean trackStock) {
    String barcodeField =
        barcode == null ? "" : ", \"barcode\": \"%s\"".formatted(barcode.replace("\"", "\\\""));
    return """
        {
          "name": "%s",
          "unit": "PIECE",
          "trackStock": %s
          %s
        }
        """
        .formatted(name, trackStock, barcodeField);
  }

  private static long extractLongId(String json, String path) {
    Number n = JsonPath.read(json, path);
    return n.longValue();
  }

  private String obtainAccessToken() throws Exception {
    String email = "it-hq-pos-" + UUID.randomUUID() + "@mail.com";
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
