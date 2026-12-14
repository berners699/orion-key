package com.orionkey;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.orionkey.config.DataMigrationRunner;
import com.orionkey.constant.CardKeyStatus;
import com.orionkey.constant.OrderStatus;
import com.orionkey.constant.OrderType;
import com.orionkey.constant.UserRole;
import com.orionkey.entity.CardKey;
import com.orionkey.entity.Order;
import com.orionkey.entity.OrderItem;
import com.orionkey.entity.User;
import com.orionkey.entity.Product;
import com.orionkey.entity.ProductCategory;
import com.orionkey.repository.CardKeyRepository;
import com.orionkey.repository.OrderItemRepository;
import com.orionkey.repository.OrderRepository;
import com.orionkey.license.CardLicenseSecret;
import com.orionkey.license.CardLicenseType;
import com.orionkey.repository.ProductCategoryRepository;
import com.orionkey.repository.ProductRepository;
import com.orionkey.repository.UserRepository;
import com.orionkey.utils.JwtUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "card-license.api-key=integration-test-key",
        "card-license.encryption-key=isolated-integration-test-encryption-key",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "ORION_LICENSE_PG_TEST", matches = "true")
class CardLicenseIntegrationTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired ProductCategoryRepository categories;
    @Autowired ProductRepository products;
    @Autowired CardKeyRepository cards;
    @Autowired OrderRepository orders;
    @Autowired OrderItemRepository orderItems;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository users;
    @Autowired JwtUtils jwt;
    @Autowired DataMigrationRunner migration;
    @MockitoSpyBean CardLicenseSecret secrets;

    private static final AtomicInteger TEST_IP = new AtomicInteger();
    private String clientIp;
    private String adminToken;

    private UUID categoryId;

    @BeforeEach
    void createCategory() {
        clientIp = "192.0.2." + TEST_IP.incrementAndGet();
        categoryId = categories.findByIsDeletedOrderBySortOrderAsc(0).stream()
                .filter(category -> "挂机卡密".equals(category.getName()))
                .findFirst().orElseGet(() -> {
                    var category = new ProductCategory();
                    category.setName("挂机卡密");
                    return categories.save(category);
                }).getId();

        var admin = new User();
        admin.setUsername("test-admin-" + UUID.randomUUID());
        admin.setEmail(admin.getUsername() + "@example.test");
        admin.setPasswordHash("fixture-not-used-for-login");
        admin.setRole(UserRole.ADMIN);
        admin = users.saveAndFlush(admin);
        adminToken = jwt.generateToken(admin.getId(), admin.getUsername(), "ADMIN");
    }

    @Test
    void initializationCreatesOneCategoryAndKeepsItsIdOnRerun() {
        String name = "挂机卡密";
        jdbc.update("UPDATE product_categories SET name = 'old fixture' WHERE name = ?", name);
        migration.run(null);
        var seeded = categories.findByIsDeletedOrderBySortOrderAsc(0).stream()
                .filter(category -> name.equals(category.getName())).map(ProductCategory::getId).toList();
        assertThat(seeded).hasSize(1);
        migration.run(null);
        assertThat(categories.findByIsDeletedOrderBySortOrderAsc(0).stream()
                .filter(category -> name.equals(category.getName())).map(ProductCategory::getId).toList())
                .containsExactlyElementsOf(seeded);
    }

    @Test
    void cardProductTitleUsesTypeOnCreateAndUpdate() throws Exception {
        Product product = createProduct("D01");
        assertThat(product.getTitle()).isEqualTo("天卡");

        mvc.perform(put("/api/admin/products/{id}", product.getId()).contextPath("/api")
                        .header("Authorization", "Bearer " + adminToken).contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("card_license_type", "PER", "title", "ignore supplied name"))))
                .andExpect(status().isOk());
        assertThat(products.findById(product.getId()).orElseThrow().getTitle()).isEqualTo("永久卡");
    }

    @Test
    void guestCanSearchCardConfigurationsWithoutSeeingPrivateProductData() throws Exception {
        var otherCategory = new ProductCategory();
        otherCategory.setName("其他测试分类");
        var otherCategoryId = categories.saveAndFlush(otherCategory).getId();
        var first = configuration("列表测试 周卡", categoryId, 10, 0);
        var second = configuration("列表测试 月卡", categoryId, 11, 0);
        configuration("列表测试 已删除", categoryId, 0, 1);
        configuration("列表测试 其他分类", otherCategoryId, 0, 0);

        var endpoint = "/api/card-key-configurations";
        var firstPage = mvc.perform(get(endpoint).contextPath("/api")
                        .param("keyword", " 列表测试 ").param("page_size", "1"))
                .andExpect(status().isOk()).andReturn().getResponse();
        var data = json.readTree(firstPage.getContentAsByteArray()).path("data");
        assertThat(data.at("/pagination/total").asInt()).isEqualTo(2);
        assertThat(data.path("list")).hasSize(1);
        assertThat(data.at("/list/0")).isEqualTo(json.valueToTree(Map.of(
                "id", first.getId(), "title", first.getTitle(), "description", "公开简介", "card_license_type", "W07")));

        var nextPage = mvc.perform(get(endpoint).contextPath("/api").param("keyword", "列表测试")
                        .param("page", "2").param("page_size", "1"))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertThat(json.readTree(nextPage.getContentAsByteArray()).at("/data/list/0/id").asText())
                .isEqualTo(second.getId().toString());
    }

    @Test
    void guestCannotCreateEditOrGenerateCardKeys() throws Exception {
        UUID id = createProduct("W07").getId();
        mvc.perform(post("/api/admin/products").contextPath("/api")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/admin/products/{id}", id).contextPath("/api")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/admin/card-keys/generate").contextPath("/api")).andExpect(status().isUnauthorized());
    }

    @Test
    void guestManagesOnlyCardConfigurationsThroughTheDedicatedRoutes() throws Exception {
        String endpoint = "/api/card-key-configurations";
        byte[] configuration = json.writeValueAsBytes(Map.of("card_license_type", "D01", "description", "免登录测试", "title", "  自定义天卡  "));
        mvc.perform(post(endpoint).contextPath("/api").contentType("application/json").content(configuration))
                .andExpect(status().isOk());
        var response = mvc.perform(get(endpoint).contextPath("/api").param("keyword", "自定义天卡"))
                .andExpect(status().isOk()).andReturn().getResponse();
        var configurations = json.readTree(response.getContentAsByteArray()).path("data").path("list");
        String productId = null;
        for (var item : configurations) {
            if ("免登录测试".equals(item.path("description").asText())) {
                assertThat(item.path("title").asText()).isEqualTo("自定义天卡");
                productId = item.path("id").asText();
                break;
            }
        }
        assertThat(productId).isNotNull();
        String productPath = endpoint + "/" + productId;
        mvc.perform(put(productPath).contextPath("/api").contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("card_license_type", "D01", "title", "改名后的天卡"))))
                .andExpect(status().isOk());
        assertThat(products.findById(UUID.fromString(productId)).orElseThrow().getTitle()).isEqualTo("改名后的天卡");
        mvc.perform(get(productPath + "/specs").contextPath("/api")).andExpect(status().isOk());
        var generated = mvc.perform(post(productPath + "/keys").contextPath("/api").contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("card_type", "D01", "quantity", 1))))
                .andExpect(status().isOk()).andReturn().getResponse();
        var card = json.readTree(generated.getContentAsByteArray()).at("/data/0");
        assertThat(card.path("status").asText()).isEqualTo("SOLD");
        String cardId = card.path("id").asText();

        var other = new ProductCategory();
        other.setName("其他分类权限测试");
        var unrelated = configuration("其他商品", categories.saveAndFlush(other).getId(), 0, 0);
        String otherPath = endpoint + "/" + unrelated.getId();
        mvc.perform(put(otherPath).contextPath("/api").contentType("application/json").content(configuration))
                .andExpect(status().isNotFound());
        mvc.perform(get(otherPath + "/keys").contextPath("/api")).andExpect(status().isNotFound());
        mvc.perform(delete(endpoint + "/" + createProduct("W07").getId() + "/keys/" + cardId).contextPath("/api"))
                .andExpect(status().isNotFound());

        var history = mvc.perform(get(productPath + "/keys").contextPath("/api"))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertThat(history.getHeader("Cache-Control")).contains("no-store");
        assertThat(json.readTree(history.getContentAsByteArray()).at("/data/list/0/content"))
                .isEqualTo(card.path("card_key"));
        mvc.perform(post(productPath + "/keys/" + cardId + "/invalidate").contextPath("/api"))
                .andExpect(status().isOk());
        mvc.perform(delete(productPath + "/keys/" + cardId).contextPath("/api")).andExpect(status().isOk());
        assertThat(cards.findById(UUID.fromString(cardId))).isEmpty();
    }

    @Test
    void guestCanDeleteOnlyEmptyConfigurationsAndReadOptionalAssignedUser() throws Exception {
        var empty = createProduct("D01");
        var product = createProduct("D01");
        String base = "/api/card-key-configurations/";
        mvc.perform(delete(base + empty.getId()).contextPath("/api")).andExpect(status().isOk());
        assertThat(products.findById(empty.getId()).orElseThrow().getIsDeleted()).isEqualTo(1);
        String path = base + product.getId();
        for (String name : List.of("  测试使用人  ", "  ")) {
            mvc.perform(post(path + "/keys").contextPath("/api").contentType("application/json")
                            .content(json.writeValueAsBytes(Map.of("card_type", "D01", "assigned_user", name))))
                    .andExpect(status().isOk());
        }
        var response = mvc.perform(get(path + "/keys").contextPath("/api"))
                .andExpect(status().isOk()).andReturn().getResponse();
        var rows = json.readTree(response.getContentAsByteArray()).at("/data/list");
        assertThat(rows).hasSize(2);
        assertThat(rows.findValuesAsText("assigned_user")).contains("测试使用人");
        assertThat(rows.get(0).path("assigned_user").isMissingNode() || rows.get(0).path("assigned_user").isNull()).isTrue();
        mvc.perform(delete(path).contextPath("/api")).andExpect(status().isConflict());
        assertThat(products.findById(product.getId()).orElseThrow().getIsDeleted()).isZero();
    }

    private Product configuration(String title, UUID category, int sortOrder, int deleted) {
        var product = new Product();
        product.setTitle(title);
        product.setDescription("公开简介");
        product.setDetailMd("仅供后台查看的内容");
        product.setCategoryId(category);
        product.setBasePrice(BigDecimal.ONE);
        product.setCardLicenseType(CardLicenseType.W07);
        product.setEnabled(false);
        product.setIsDeleted(deleted);
        product.setSortOrder(sortOrder);
        return products.saveAndFlush(product);
    }

    @Test
    void legacyDayCardGeneratesDirectlyWithDefaults() throws Exception {
        var product = new Product();
        product.setTitle("日卡");
        product.setCategoryId(categoryId);
        product.setBasePrice(BigDecimal.ONE);
        product = products.saveAndFlush(product);

        byte[] response = mvc.perform(adminRequest("/admin/card-keys/generate").contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("product_id", product.getId()))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        var cards = json.readTree(response).path("data");
        assertThat(cards.size()).isEqualTo(1);
        assertThat(cards.get(0).get("card_key").asText()).matches("XY-D01(?:-[A-HJ-NP-Z2-9]{5}){4}");
        assertThat(cards.get(0).get("duration_minutes").asInt()).isEqualTo(1440);
        assertThat(cards.get(0).get("max_activations").asInt()).isEqualTo(1);
        assertThat(products.findById(product.getId()).orElseThrow().getCardLicenseType()).isEqualTo(CardLicenseType.D01);
    }

    @Test
    void directlyIssuedCardActivatesWithoutAnOrder() throws Exception {
        Product product = createProduct("D01");
        byte[] response = mvc.perform(adminRequest("/admin/card-keys/generate").contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("product_id", product.getId(), "issue_immediately", true, "unlimited_activations", true))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        var issued = json.readTree(response).path("data").get(0);
        assertThat(issued.get("status").asText()).isEqualTo("SOLD");
        var card = cards.findById(UUID.fromString(issued.get("id").asText())).orElseThrow();
        assertThat(card.getOrderId()).isNull();
        var activation = UUID.randomUUID();
        var result = call("activate", issued.get("card_key").asText(), activation);
        assertThat(result.path("valid").asBoolean()).isTrue();
        assertThat(result.path("activation_count").asInt()).isEqualTo(1);
        assertThat(call("validate", issued.get("card_key").asText(), activation).path("valid").asBoolean()).isTrue();
        var historyPath = "/api/admin/card-keys/list";
        mvc.perform(get(historyPath).contextPath("/api").param("product_id", product.getId().toString()))
                .andExpect(status().isUnauthorized());
        var historyResponse = mvc.perform(get(historyPath).contextPath("/api")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("product_id", product.getId().toString()))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertThat(historyResponse.getHeader("Cache-Control")).contains("no-store");
        var history = json.readTree(historyResponse.getContentAsByteArray()).at("/data/list/0");
        assertThat(history.path("content").asText()).isEqualTo(issued.get("card_key").asText());
        assertThat(history.path("activation_count").asInt()).isEqualTo(1);
        assertThat(history.path("expires_at").isTextual()).isTrue();
    }

    @Test
    void batchGeneratesUniqueEncryptedStock() throws Exception {
        Product product = createProduct("M30");
        var rows = generate(product, "M30", 40, 1, false, null);
        var seen = new HashSet<String>();
        assertThat(rows.size()).isEqualTo(40);
        for (var row : rows) {
            String code = row.get("card_key").asText();
            assertThat(code).matches("XY-M30(?:-[A-HJ-NP-Z2-9]{5}){4}");
            assertThat(seen.add(code)).isTrue();
            var stored = cards.findById(UUID.fromString(row.get("id").asText())).orElseThrow();
            assertThat(stored.getContent()).doesNotContain(code);
            assertThat(stored.getStatus()).isEqualTo(CardKeyStatus.AVAILABLE);
        }
        assertThat(cards.countByProductIdAndStatus(product.getId(), CardKeyStatus.AVAILABLE)).isEqualTo(40);
    }

    @Test
    void firstActivationSetsExpiryAndRetriesDoNotSpendOrExtend() throws Exception {
        var card = generate(createProduct("T01"), "T01", 1, 2, false, 45).get(0);
        String code = card.get("card_key").asText();
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();
        assertThat(call("activate", code, firstId).get("status").asText()).isEqualTo("IN_STOCK");
        var locked = cards.findById(UUID.fromString(card.get("id").asText())).orElseThrow();
        locked.setStatus(CardKeyStatus.LOCKED);
        cards.saveAndFlush(locked);
        assertThat(call("validate", code, firstId).get("status").asText()).isEqualTo("LOCKED");
        assertThat(call("activate", code, firstId).get("valid").asBoolean()).isFalse();
        locked.setStatus(CardKeyStatus.AVAILABLE);
        cards.saveAndFlush(locked);
        deliver(card);

        var first = call("activate", code, firstId);
        Instant activated = Instant.parse(first.get("first_activated_at").asText());
        Instant expiry = Instant.parse(first.get("expires_at").asText());
        assertThat(expiry).isEqualTo(activated.plusSeconds(2700));
        assertThat(call("activate", code, firstId).get("activation_count").asInt()).isEqualTo(1);
        assertThat(call("validate", code, firstId).get("valid").asBoolean()).isTrue();
        var second = call("activate", code, secondId);
        assertThat(second.get("activation_count").asInt()).isEqualTo(2);
        assertThat(Instant.parse(second.get("expires_at").asText())).isEqualTo(expiry);
        assertThat(call("activate", code, UUID.randomUUID()).get("status").asText()).isEqualTo("LIMIT_REACHED");
        assertThat(call("validate", code, firstId).get("status").asText()).isEqualTo("LIMIT_REACHED");
    }

    @Test
    void permanentAndCountCardsHaveNoExpiryAndEnforceTheirOwnLimits() throws Exception {
        var permanent = generate(createProduct("PER"), "PER", 1, 1, true, null).get(0);
        deliver(permanent);
        String permanentCode = permanent.get("card_key").asText();
        var first = call("activate", permanentCode, UUID.randomUUID());
        assertThat(first.path("expires_at").isMissingNode() || first.path("expires_at").isNull()).isTrue();
        assertThat(call("activate", permanentCode, UUID.randomUUID()).get("activation_count").asInt()).isEqualTo(2);

        var count = generate(createProduct("CNT"), "CNT", 1, 1, false, null).get(0);
        deliver(count);
        String countCode = count.get("card_key").asText();
        var used = call("activate", countCode, UUID.randomUUID());
        assertThat(used.path("expires_at").isMissingNode() || used.path("expires_at").isNull()).isTrue();
        assertThat(call("activate", countCode, UUID.randomUUID()).get("status").asText()).isEqualTo("LIMIT_REACHED");
    }

    @Test
    void concurrentRequestsConsumeOnlyOneActivationAndRetryRemainsValid() throws Exception {
        var card = generate(createProduct("D01"), "D01", 1, 1, false, null).get(0);
        deliver(card);
        String code = card.get("card_key").asText();
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(3)) {
            var one = pool.submit(() -> { start.await(); return call("activate", code, firstId); });
            var retry = pool.submit(() -> { start.await(); return call("activate", code, firstId); });
            var other = pool.submit(() -> { start.await(); return call("activate", code, secondId); });
            start.countDown();
            var first = one.get(10, TimeUnit.SECONDS);
            assertThat(first).isEqualTo(retry.get(10, TimeUnit.SECONDS));
            assertThat(first.get("valid").asBoolean()).isNotEqualTo(other.get(10, TimeUnit.SECONDS).get("valid").asBoolean());
            assertThat(call("validate", code, null).get("activation_count").asInt()).isEqualTo(1);
        }
    }

    @Test
    void activationAndValidationRequireIntegrationCredentials() throws Exception {
        mvc.perform(request("/card-licenses/validate")
                .contentType("application/json").content("{\"card_key\":\"unsigned\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void expiredCardsCannotAuthorizeOrConsumeAnotherActivation() throws Exception {
        var card = generate(createProduct("W07"), "W07", 1, 2, false, null).get(0);
        deliver(card);
        String code = card.get("card_key").asText();
        UUID id = UUID.randomUUID();
        var result = call("activate", code, id);
        assertThat(Instant.parse(result.get("expires_at").asText()))
                .isEqualTo(Instant.parse(result.get("first_activated_at").asText()).plusSeconds(604800));

        var stored = cards.findById(UUID.fromString(card.get("id").asText())).orElseThrow();
        stored.setLicenseExpiresAt(Instant.now().minusSeconds(10));
        cards.saveAndFlush(stored);
        assertThat(call("validate", code, id).get("valid").asBoolean()).isFalse();
        var expired = call("activate", code, UUID.randomUUID());
        assertThat(expired.get("status").asText()).isEqualTo("EXPIRED");
        assertThat(expired.get("activation_count").asInt()).isEqualTo(1);
    }

    @Test
    void retriesCollisionWithLegacyStockAndDatabaseEnforcesGeneratedUniqueness() throws Exception {
        Product product = createProduct("M30");
        String collision = "XY-M30-K7M9P-2X8Q4-R6T3N-5W8JA";
        var legacyCard = new CardKey();
        legacyCard.setProductId(product.getId());
        legacyCard.setContent(collision);
        cards.saveAndFlush(legacyCard);
        var first = new AtomicBoolean(true);
        doAnswer(invocation -> first.getAndSet(false) ? collision : invocation.callRealMethod())
                .when(secrets).generate(CardLicenseType.M30);

        var result = generate(product, "M30", 2, 1, false, null);
        assertThat(result.get(0).get("card_key").asText()).isNotEqualTo(collision);
        assertThat(result.get(1).get("card_key").asText()).isNotEqualTo(collision);
        UUID firstId = UUID.fromString(result.get(0).get("id").asText());
        UUID secondId = UUID.fromString(result.get(1).get("id").asText());
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE card_keys SET license_digest = (SELECT license_digest FROM card_keys WHERE id = ?) WHERE id = ?",
                firstId, secondId)).isInstanceOf(DuplicateKeyException.class);

        String existing = result.get(0).get("card_key").asText();
        byte[] reimport = mvc.perform(adminRequest("/admin/card-keys/import").contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("product_id", createProduct("M30").getId(), "content", existing))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        var summary = json.readTree(reimport).get("data");
        assertThat(summary.get("success_count").asInt()).isZero();
        assertThat(summary.get("fail_detail").asText()).doesNotContain(existing);
    }

    @Test
    void existingOrderDeliveryAndExportRevealTheOriginalGeneratedCard() throws Exception {
        Product product = createProduct("Q90");
        var card = generate(product, "Q90", 1, 1, false, null).get(0);
        String code = card.get("card_key").asText();
        var order = new Order();
        order.setStatus(OrderStatus.PAID);
        order.setOrderType(OrderType.DIRECT);
        order = orders.saveAndFlush(order);
        var item = new OrderItem();
        item.setOrderId(order.getId());
        item.setProductId(product.getId());
        item.setProductTitle(product.getTitle());
        item.setQuantity(1);
        item.setUnitPrice(BigDecimal.ONE);
        item.setSubtotal(BigDecimal.ONE);
        orderItems.saveAndFlush(item);

        byte[] delivered = mvc.perform(request("/orders/deliver").contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("order_ids", List.of(order.getId())))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(json.readTree(delivered).at("/data/0/groups/0/card_keys/0").asText()).isEqualTo(code);
        String exported = mvc.perform(get("/api/orders/{id}/export", order.getId()).contextPath("/api")
                        .with(incoming -> { incoming.setRemoteAddr(clientIp); return incoming; }))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(exported).contains(code);
        var activated = call("activate", code, UUID.randomUUID());
        assertThat(activated.get("valid").asBoolean()).isTrue();
        assertThat(Instant.parse(activated.get("expires_at").asText()))
                .isEqualTo(Instant.parse(activated.get("first_activated_at").asText()).plusSeconds(7776000));
    }

    @Test
    void adminCanInvalidateAndPermanentlyDeleteAnActivatedOrderCard() throws Exception {
        var generated = generate(createProduct("CNT"), "CNT", 1, 1, false, null).get(0);
        var id = UUID.fromString(generated.path("id").asText());
        var card = cards.findById(id).orElseThrow();
        card.setOrderId(UUID.randomUUID());
        card.setStatus(CardKeyStatus.SOLD);
        cards.saveAndFlush(card);
        var code = generated.path("card_key").asText();
        var activationId = UUID.randomUUID();
        assertThat(call("activate", code, activationId).path("valid").asBoolean()).isTrue();
        assertThat(call("validate", code, activationId).path("status").asText()).isEqualTo("LIMIT_REACHED");

        mvc.perform(adminRequest("/admin/card-keys/" + id + "/invalidate")).andExpect(status().isOk());
        assertThat(call("validate", code, activationId).path("status").asText()).isEqualTo("INVALID");
        mvc.perform(delete("/api/admin/card-keys/{id}", id).contextPath("/api"))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/admin/card-keys/{id}", id).contextPath("/api")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        assertThat(cards.findById(id)).isEmpty();
        assertThat(call("validate", code, activationId).path("status").asText()).isEqualTo("NOT_FOUND");
    }

    @Test
    void shortageLeavesAllCardsInStockAndDoesNotAuthorizeThem() throws Exception {
        Product product = createProduct("D01");
        var card = generate(product, "D01", 1, 1, false, null).get(0);
        var order = new Order();
        order.setStatus(OrderStatus.PAID);
        order.setOrderType(OrderType.CART);
        order = orders.saveAndFlush(order);
        for (Product itemProduct : List.of(product, createProduct("D01"))) {
            var item = new OrderItem();
            item.setOrderId(order.getId());
            item.setProductId(itemProduct.getId());
            item.setProductTitle(itemProduct.getTitle());
            item.setQuantity(1);
            item.setUnitPrice(BigDecimal.ONE);
            item.setSubtotal(BigDecimal.ONE);
            orderItems.saveAndFlush(item);
        }

        byte[] delivered = mvc.perform(request("/orders/deliver").contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("order_ids", List.of(order.getId())))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(json.readTree(delivered).at("/data/0/status").asText()).isEqualTo("PAID");
        assertThat(cards.findById(UUID.fromString(card.get("id").asText())).orElseThrow().getStatus())
                .isEqualTo(CardKeyStatus.AVAILABLE);
        assertThat(call("activate", card.get("card_key").asText(), UUID.randomUUID()).get("valid").asBoolean())
                .isFalse();
    }

    private MockHttpServletRequestBuilder adminRequest(String path) {
        return request(path).header("Authorization", "Bearer " + adminToken);
    }

    private MockHttpServletRequestBuilder request(String path) {
        return post("/api" + path).contextPath("/api")
                .with(incoming -> { incoming.setRemoteAddr(clientIp); return incoming; });
    }

    private Product createProduct(String type) throws Exception {
        byte[] body = mvc.perform(adminRequest("/admin/products").contentType("application/json").content(json.writeValueAsBytes(
                Map.of("title", "测试 " + type, "category_id", categoryId, "base_price", BigDecimal.ONE, "card_license_type", type))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        return products.findById(UUID.fromString(json.readTree(body).get("data").get("id").asText())).orElseThrow();
    }

    private JsonNode generate(Product product, String type, int quantity, int limit, boolean unlimited, Integer minutes) throws Exception {
        var body = json.createObjectNode().put("product_id", product.getId().toString()).put("card_type", type)
                .put("quantity", quantity).put("max_activations", limit).put("unlimited_activations", unlimited);
        if (minutes != null) body.put("trial_minutes", minutes);
        byte[] response = mvc.perform(adminRequest("/admin/card-keys/generate").contentType("application/json").content(json.writeValueAsBytes(body)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        return json.readTree(response).get("data");
    }

    private JsonNode call(String operation, String card, UUID activationId) throws Exception {
        var body = json.createObjectNode().put("card_key", card);
        if (activationId != null) body.put("activation_id", activationId.toString());
        byte[] response = mvc.perform(request("/card-licenses/" + operation).header("X-Card-License-Key", "integration-test-key")
                        .contentType("application/json").content(json.writeValueAsBytes(body)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        return json.readTree(response).get("data");
    }

    private void deliver(JsonNode card) {
        var stored = cards.findById(UUID.fromString(card.get("id").asText())).orElseThrow();
        stored.setStatus(CardKeyStatus.SOLD);
        cards.saveAndFlush(stored);
    }
}
