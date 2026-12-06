package com.orionkey;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orionkey.constant.CardKeyStatus;
import com.orionkey.constant.ErrorCode;
import com.orionkey.constant.UserRole;
import com.orionkey.entity.CardKey;
import com.orionkey.entity.Product;
import com.orionkey.entity.ProductCategory;
import com.orionkey.entity.User;
import com.orionkey.repository.CardKeyRepository;
import com.orionkey.repository.OrderRepository;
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
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"checkout.local-test-delivery=true", "checkout.local-test-guest-delivery=true"})
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "ORION_LICENSE_PG_TEST", matches = "true")
class LocalTestDeliveryTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired ProductRepository products;
    @Autowired ProductCategoryRepository categories;
    @Autowired CardKeyRepository cards;
    @Autowired OrderRepository orders;
    @Autowired UserRepository users;
    @Autowired JwtUtils jwt;

    private Product product;
    private CardKey card;
    private String email;
    private String key;

    @BeforeEach
    void setUp() {
        key = UUID.randomUUID().toString();
        email = key + "@example.test";
        var category = new ProductCategory();
        category.setName(key);
        product = new Product();
        product.setTitle("Local test product");
        product.setCategoryId(categories.save(category).getId());
        product.setBasePrice(new BigDecimal("1.00"));
        product = products.save(product);

        card = new CardKey();
        card.setProductId(product.getId());
        card.setContent("test-card-" + key);
        card = cards.save(card);
    }

    @Test
    void adminReceivesOneCardWithoutPaymentAndCanFindItAgain() throws Exception {
        String token = token(UserRole.ADMIN);
        var result = mvc.perform(post("/api/orders").contextPath("/api")
                        .header("Authorization", "Bearer " + token).contentType("application/json")
                        .content(orderBody("local_test", 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.order.status").value("DELIVERED"))
                .andExpect(jsonPath("$.data.order.actual_amount").value(0))
                .andExpect(jsonPath("$.data.payment").doesNotExist())
                .andReturn();
        String orderId = json.readTree(result.getResponse().getContentAsString()).at("/data/order/id").asText();
        var order = orders.findById(UUID.fromString(orderId)).orElseThrow();
        assertThat(order.getPaidAt()).isNull();
        assertThat(cards.findByOrderId(order.getId())).extracting(CardKey::getId).containsExactly(card.getId());

        mvc.perform(post("/api/orders").contextPath("/api")
                        .header("Authorization", "Bearer " + token).contentType("application/json")
                        .content(orderBody("local_test", 1)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.order.id").value(orderId));
        mvc.perform(post("/api/orders/query").contextPath("/api").contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("order_ids", List.of(orderId)))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].status").value("DELIVERED"));
        mvc.perform(post("/api/orders/deliver").contextPath("/api").contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("order_ids", List.of(orderId)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].groups[0].card_keys[0]").value(card.getContent()));
    }

    @Test
    void guestCanReceiveAndLookUpOneCardAndRetryInTheSameSession() throws Exception {
        String guestSession = UUID.randomUUID().toString();
        byte[] body = orderBody("local_test", 1);
        var response = mvc.perform(post("/api/orders").contextPath("/api").contentType("application/json")
                        .header("X-Session-Token", guestSession).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.order.status").value("DELIVERED"))
                .andExpect(jsonPath("$.data.order.actual_amount").value(0))
                .andExpect(jsonPath("$.data.payment").doesNotExist())
                .andReturn().getResponse();
        String orderId = json.readTree(response.getContentAsString()).at("/data/order/id").asText();

        mvc.perform(post("/api/orders").contextPath("/api").contentType("application/json")
                        .header("X-Session-Token", guestSession).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.order.id").value(orderId));
        mvc.perform(post("/api/orders").contextPath("/api").contentType("application/json")
                        .header("X-Session-Token", UUID.randomUUID()).content(body))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/orders/query").contextPath("/api").contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("emails", List.of(email)))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].id").value(orderId));
        mvc.perform(post("/api/orders/deliver").contextPath("/api").contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("order_ids", List.of(orderId)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].groups[0].card_keys[0]").value(card.getContent()));
        var order = orders.findById(UUID.fromString(orderId)).orElseThrow();
        assertThat(order.getUserId()).isNull();
        assertThat(order.getPaidAt()).isNull();
        assertThat(cards.findByOrderId(order.getId())).extracting(CardKey::getId).containsExactly(card.getId());
    }

    @Test
    void guestWithoutSessionCannotConsumeStock() throws Exception {
        mvc.perform(post("/api/orders").contextPath("/api").contentType("application/json")
                        .content(orderBody("local_test", 1)))
                .andExpect(status().isBadRequest());
        assertThat(cards.findById(card.getId()).orElseThrow().getStatus()).isEqualTo(CardKeyStatus.AVAILABLE);
        assertThat(orders.findByIdempotencyKey(key)).isEmpty();
    }

    @Test
    void normalUsersCannotCreateFreeOrdersAndStockIsStillCheckedForAdmins() throws Exception {
        mvc.perform(post("/api/orders").contextPath("/api")
                        .header("Authorization", "Bearer " + token(UserRole.USER)).contentType("application/json")
                        .content(orderBody("local_test", 1)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/orders").contextPath("/api")
                        .header("Authorization", "Bearer " + token(UserRole.ADMIN)).contentType("application/json")
                        .content(orderBody("local_test", 2)))
                .andExpect(jsonPath("$.code").value(ErrorCode.INSUFFICIENT_STOCK));
        assertThat(cards.findById(card.getId()).orElseThrow().getStatus()).isEqualTo(CardKeyStatus.AVAILABLE);
        assertThat(orders.findByIdempotencyKey(key)).isEmpty();
    }

    @Test
    void regularCheckoutStillRejectsUnavailableChannels() throws Exception {
        mvc.perform(post("/api/orders").contextPath("/api")
                        .header("Authorization", "Bearer " + token(UserRole.ADMIN)).contentType("application/json")
                        .content(orderBody("missing-channel", 1)))
                .andExpect(jsonPath("$.code").value(ErrorCode.CHANNEL_UNAVAILABLE));
        assertThat(orders.findByIdempotencyKey(key)).isEmpty();
    }

    @Test
    void manualDeliveryProductsStayOutOfTheTestFlow() throws Exception {
        product.setDeliveryType("MANUAL");
        products.save(product);

        mvc.perform(post("/api/orders").contextPath("/api")
                        .header("Authorization", "Bearer " + token(UserRole.ADMIN)).contentType("application/json")
                        .content(orderBody("local_test", 1)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(ErrorCode.BAD_REQUEST));
        assertThat(cards.findById(card.getId()).orElseThrow().getStatus()).isEqualTo(CardKeyStatus.AVAILABLE);
        assertThat(orders.findByIdempotencyKey(key)).isEmpty();
    }

    private byte[] orderBody(String method, int quantity) throws Exception {
        return json.writeValueAsBytes(Map.of("product_id", product.getId(), "quantity", quantity,
                "email", email, "payment_method", method, "idempotency_key", key));
    }

    private String token(UserRole role) {
        var user = new User();
        user.setUsername("test-" + UUID.randomUUID());
        user.setEmail(user.getUsername() + "@example.test");
        user.setPasswordHash("fixture-not-used-for-login");
        user.setRole(role);
        user = users.save(user);
        return jwt.generateToken(user.getId(), user.getUsername(), role.name());
    }
}
