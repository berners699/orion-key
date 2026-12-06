package com.orionkey;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import com.orionkey.utils.JwtUtils;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class OrionKeyApplicationTests {
    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;

    @Test
    void contextLoads() {
    }

    @Test
    void localTestDeliveryIsOffByDefault() throws Exception {
        mvc.perform(get("/api/site/config").contextPath("/api"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.local_test_delivery_enabled").doesNotExist())
                .andExpect(jsonPath("$.data.local_test_guest_delivery_enabled").doesNotExist());

        String token = jwt.generateToken(UUID.randomUUID(), "admin-fixture", "ADMIN");
        mvc.perform(post("/api/orders").contextPath("/api")
                        .header("Authorization", "Bearer " + token).contentType("application/json")
                        .content("{\"payment_method\":\"local_test\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/orders").contextPath("/api")
                        .header("X-Session-Token", UUID.randomUUID()).contentType("application/json")
                        .content("{\"payment_method\":\"local_test\"}"))
                .andExpect(status().isForbidden());
    }
}
