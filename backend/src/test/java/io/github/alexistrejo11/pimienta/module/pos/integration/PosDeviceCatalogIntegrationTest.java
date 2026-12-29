package io.github.alexistrejo11.pimienta.module.pos.integration;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
class PosDeviceCatalogIntegrationTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private UserJpaRepository userJpaRepository;

  @Test
  void updateOffer_onlyChangesThisSedeOffer() throws Exception {
    String staff = obtainAccessToken();
    long hqA = sede(staff, "A");
    long hqB = sede(staff, "B");
    String barcode = "750" + ThreadLocalRandom.current().nextLong(1_000_000_000L, 9_999_999_999L);
    long productId = createProduct(staff, "Agua natural", barcode, false);
    putOffer(staff, hqA, productId, "20.00", true);
    long offerB = putOffer(staff, hqB, productId, "15.00", false);
    String before = master(staff, productId);
    String device = enrollDevice(staff, hqB, "Caja B");

    mockMvc
        .perform(offerEdit(device, productId, "{\"salePriceCentavos\": 1800, \"stockPolicy\": \"NOT_CONTROLLED\", \"name\": \"Otro\", \"barcode\": \"999\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("Agua natural"))
        .andExpect(jsonPath("$.barcode").value(barcode))
        .andExpect(jsonPath("$.priceCentavos").value(1800))
        .andExpect(jsonPath("$.available").value(false))
        .andExpect(jsonPath("$.stockPolicy").value("NOT_CONTROLLED"))
        .andExpect(jsonPath("$.saleCategory").value("Bebidas"));

    createSaleCategory(staff, hqB, "Snacks");
    mockMvc
        .perform(offerEdit(device, productId, "{\"salePriceCentavos\": 1900, \"stockPolicy\": \"NOT_CONTROLLED\", \"saleCategory\": \"Snacks\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.saleCategory").value("Snacks"))
        .andExpect(jsonPath("$.available").value(false));

    assertEquals(before, master(staff, productId));
    mockMvc
        .perform(AccountTestRequests.getBearer(offerUrl(hqA, productId), staff))
        .andExpect(jsonPath("$.salePrice").value(20.00))
        .andExpect(jsonPath("$.saleCategory").value("Bebidas"))
        .andExpect(jsonPath("$.available").value(true));
    mockMvc
        .perform(AccountTestRequests.getBearer(offerUrl(hqB, productId), staff))
        .andExpect(jsonPath("$.id").value(offerB))
        .andExpect(jsonPath("$.salePrice").value(19.00))
        .andExpect(jsonPath("$.available").value(false));
  }

  @Test
  void updateOffer_missingForeignOrRetired_returns404WithoutInserting() throws Exception {
    String staff = obtainAccessToken();
    long ownerHq = sede(staff, "OWN");
    long otherHq = sede(staff, "OTH");
    long productId = createProduct(staff, "Agua", null, false);
    putOffer(staff, ownerHq, productId, "10.00", true);
    String owner = enrollDevice(staff, ownerHq, "Caja dueña");
    String other = enrollDevice(staff, otherHq, "Caja ajena");
    String body = "{\"salePriceCentavos\": 1200, \"stockPolicy\": \"NOT_CONTROLLED\"}";

    mockMvc
        .perform(offerEdit(other, productId, body))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("HEADQUARTER_ITEM_NOT_FOUND"));
    mockMvc
        .perform(AccountTestRequests.getBearer(offerUrl(otherHq, productId), staff))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(offerEdit(other, 999_999_999L, body))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("HEADQUARTER_ITEM_NOT_FOUND"));

    mockMvc
        .perform(AccountTestRequests.deleteBearer(offerUrl(ownerHq, productId), staff))
        .andExpect(status().isOk());
    mockMvc
        .perform(offerEdit(owner, productId, body))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("HEADQUARTER_ITEM_NOT_FOUND"));
    mockMvc
        .perform(AccountTestRequests.getBearer(offerUrl(ownerHq, productId), staff))
        .andExpect(status().isNotFound());
  }

  @Test
  void updateOffer_controlledWithoutStock_returns409AndKeepsMaster() throws Exception {
    String staff = obtainAccessToken();
    long hqId = sede(staff, "CTRL");
    long productId = createProduct(staff, "Chapata", null, false);
    putOffer(staff, hqId, productId, "10.00", true);
    String before = master(staff, productId);
    String device = enrollDevice(staff, hqId, "Caja stock");

    mockMvc
        .perform(offerEdit(device, productId, "{\"salePriceCentavos\": 1100, \"stockPolicy\": \"CONTROLLED\"}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("PRODUCT_STOCK_REQUIRED"));

    assertEquals(before, master(staff, productId));
    mockMvc
        .perform(AccountTestRequests.getBearer(offerUrl(hqId, productId), staff))
        .andExpect(jsonPath("$.stockPolicy").value("NOT_CONTROLLED"))
        .andExpect(jsonPath("$.salePrice").value(10.00));
  }

  @Test
  void updateOffer_controlledWithStock_isAccepted() throws Exception {
    String staff = obtainAccessToken();
    long hqId = sede(staff, "CTRL-OK");
    long productId = createProduct(staff, "Galleta", null, true);
    putOffer(staff, hqId, productId, "10.00", true);
    String before = master(staff, productId);
    String device = enrollDevice(staff, hqId, "Caja stock ok");

    mockMvc
        .perform(offerEdit(device, productId, "{\"salePriceCentavos\": 1100, \"stockPolicy\": \"CONTROLLED\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.stockPolicy").value("CONTROLLED"));
    assertEquals(before, master(staff, productId));
  }

  @Test
  void updateOffer_foreignCategory_returns404() throws Exception {
    String staff = obtainAccessToken();
    long hqId = sede(staff, "MISS");
    long otherHq = sede(staff, "MISS-O");
    createSaleCategory(staff, otherHq, "Ajena");
    long productId = createProduct(staff, "Jugo", null, false);
    putOffer(staff, hqId, productId, "10.00", true);
    String device = enrollDevice(staff, hqId, "Caja miss");

    mockMvc
        .perform(offerEdit(device, productId, "{\"salePriceCentavos\": 1800, \"stockPolicy\": \"NOT_CONTROLLED\", \"saleCategory\": \"Ajena\"}"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("POS_SALE_CATEGORY_NOT_FOUND"));
  }

  @Test
  void updateOffer_staffJwt_returns403() throws Exception {
    String staffToken = obtainAccessToken();
    mockMvc
        .perform(
            put("/api/v1/pos/sync/products/1/offer")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + staffToken)
                .content("{\"salePriceCentavos\": 100, \"stockPolicy\": \"CONTROLLED\"}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void legacyDeviceWrites_areGone() throws Exception {
    String staff = obtainAccessToken();
    long hqId = sede(staff, "LEG");
    long productId = createProduct(staff, "Tamal", null, false);
    putOffer(staff, hqId, productId, "10.00", true);
    String before = master(staff, productId);
    String device = enrollDevice(staff, hqId, "Caja legacy");

    mockMvc
        .perform(
            AccountTestRequests.postJsonBearer(
                "/api/v1/pos/sync/products",
                device,
                "{\"name\": \"Legado\", \"salePriceCentavos\": 1500, \"saleCategory\": \"Bebidas\"}"))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(
            AccountTestRequests.putJsonBearer(
                "/api/v1/pos/sync/products/" + productId, device, "{\"name\": \"Renombrado\"}"))
        .andExpect(status().isNotFound());

    assertEquals(before, master(staff, productId));
    mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/pos/sync/bootstrap", device))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.products", hasSize(1)))
        .andExpect(jsonPath("$.products[0].name").value("Tamal"));
  }

  private long sede(String staff, String prefix) throws Exception {
    long hqId = createHeadquarter(staff, "POS-DEV-" + prefix + "-" + UUID.randomUUID());
    putPosSettings(staff, hqId);
    createSaleCategory(staff, hqId, "Bebidas");
    return hqId;
  }

  private static MockHttpServletRequestBuilder offerEdit(String device, long productId, String body) {
    return AccountTestRequests.putJsonBearer(
        "/api/v1/pos/sync/products/" + productId + "/offer", device, body);
  }

  private static String offerUrl(long hqId, long productId) {
    return "/api/v1/headquarters/" + hqId + "/pos-catalog/" + productId;
  }

  private long createProduct(String token, String name, String barcode, boolean trackStock)
      throws Exception {
    String barcodeField = barcode == null ? "" : ", \"barcode\": \"%s\"".formatted(barcode);
    MvcResult r =
        mockMvc
            .perform(
                AccountTestRequests.postJsonBearer(
                    "/api/v1/products",
                    token,
                    "{\"name\": \"%s\", \"unit\": \"PIECE\", \"trackStock\": %s%s}"
                        .formatted(name, trackStock, barcodeField)))
            .andExpect(status().isCreated())
            .andReturn();
    Number n = JsonPath.read(r.getResponse().getContentAsString(), "$.id");
    return n.longValue();
  }

  private long putOffer(String token, long hqId, long productId, String price, boolean available)
      throws Exception {
    MvcResult r =
        mockMvc
            .perform(
                AccountTestRequests.putJsonBearer(
                    offerUrl(hqId, productId),
                    token,
                    "{\"saleCategory\": \"Bebidas\", \"salePrice\": %s, \"available\": %s, \"stockPolicy\": \"NOT_CONTROLLED\"}"
                        .formatted(price, available)))
            .andExpect(status().isOk())
            .andReturn();
    Number n = JsonPath.read(r.getResponse().getContentAsString(), "$.id");
    return n.longValue();
  }

  private String master(String token, long productId) throws Exception {
    return mockMvc
        .perform(AccountTestRequests.getBearer("/api/v1/products/" + productId, token))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  private void createSaleCategory(String token, long hqId, String name) throws Exception {
    mockMvc
        .perform(
            AccountTestRequests.postJsonBearer(
                "/api/v1/headquarters/" + hqId + "/pos-categories",
                token,
                "{\"name\": \"%s\"}".formatted(name)))
        .andExpect(status().isCreated());
  }

  private String enrollDevice(String staffToken, long hqId, String deviceName) throws Exception {
    MvcResult codeResult =
        mockMvc
            .perform(
                AccountTestRequests.postJsonBearer(
                    "/api/v1/pos/admin/enrollment-codes",
                    staffToken,
                    "{\"headquarterId\": %d}".formatted(hqId)))
            .andExpect(status().isOk())
            .andReturn();
    String code = JsonPath.read(codeResult.getResponse().getContentAsString(), "$.code");
    MvcResult enroll =
        mockMvc
            .perform(
                AccountTestRequests.postJson(
                    "/api/v1/pos/devices/enroll",
                    """
                    {
                      "enrollmentCode": "%s",
                      "devicePublicId": "%s",
                      "deviceName": "%s",
                      "appVersion": "1.0.0"
                    }
                    """
                        .formatted(code, UUID.randomUUID(), deviceName)))
            .andExpect(status().isOk())
            .andReturn();
    return JsonPath.read(enroll.getResponse().getContentAsString(), "$.accessToken");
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

  private long createHeadquarter(String token, String name) throws Exception {
    MvcResult r =
        mockMvc
            .perform(
                AccountTestRequests.postJson(
                        "/api/v1/headquarters",
                        """
                        {"name": "%s", "address": "Addr", "description": "d"}
                        """
                            .formatted(name))
                    .header("Authorization", "Bearer " + token))
            .andExpect(status().isCreated())
            .andReturn();
    Number n = JsonPath.read(r.getResponse().getContentAsString(), "$.id");
    return n.longValue();
  }

  private String obtainAccessToken() throws Exception {
    String email = "it-pos-dev-cat-" + UUID.randomUUID() + "@mail.com";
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
