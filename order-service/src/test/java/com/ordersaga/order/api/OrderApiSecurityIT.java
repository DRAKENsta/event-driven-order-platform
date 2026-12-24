package com.ordersaga.order.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureObservability
@Testcontainers
class OrderApiSecurityIT {

  private static final String HMAC_SECRET = "test-hmac-secret-test-hmac-secret";

  @Container @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

  @Container @ServiceConnection
  static KafkaContainer kafka = new KafkaContainer(DockerImageName.parse("apache/kafka:3.9.1"));

  @DynamicPropertySource
  static void securityProperties(DynamicPropertyRegistry registry) {
    registry.add("platform.security.enabled", () -> "true");
    registry.add("platform.security.hmac-secret", () -> HMAC_SECRET);
    registry.add("management.tracing.enabled", () -> "false");
    registry.add("platform.outbox.poll-interval-ms", () -> "1000");
  }

  @Autowired private MockMvc mockMvc;

  @Test
  void listOrdersWithoutTokenReturns401() throws Exception {
    mockMvc.perform(get("/api/v1/orders")).andExpect(status().isUnauthorized());
  }

  @Test
  void dltListAsCustomerReturns403() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/admin/dlt")
                .header("Authorization", "Bearer " + token("customer", "customer")))
        .andExpect(status().isForbidden());
  }

  @Test
  void dltListAsAdminReturns200() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/admin/dlt").header("Authorization", "Bearer " + token("admin", "admin")))
        .andExpect(status().isOk());
  }

  @Test
  void createAndListOrdersAsCustomerReturnsSuccess() throws Exception {
    String bearer = "Bearer " + token("customer", "customer");
    mockMvc
        .perform(
            post("/api/v1/orders")
                .header("Authorization", bearer)
                .header("Idempotency-Key", "sec-" + UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"currency":"USD","items":[{"sku":"SKU-WIDGET","quantity":1,"unitPrice":19.99}]}
                    """))
        .andExpect(status().isCreated());

    mockMvc
        .perform(get("/api/v1/orders").header("Authorization", bearer))
        .andExpect(status().isOk());
  }

  @Test
  void actuatorHealthAndPrometheusStayOpen() throws Exception {
    mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    mockMvc.perform(get("/actuator/prometheus")).andExpect(status().isOk());
  }

  private static String token(String username, String role) throws Exception {
    Instant now = Instant.now();
    JWTClaimsSet claims =
        new JWTClaimsSet.Builder()
            .subject(username)
            .claim("preferred_username", username)
            .claim("realm_access", Map.of("roles", List.of(role)))
            .issueTime(Date.from(now))
            .expirationTime(Date.from(now.plusSeconds(300)))
            .build();
    SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
    jwt.sign(new MACSigner(HMAC_SECRET.getBytes(StandardCharsets.UTF_8)));
    return jwt.serialize();
  }
}
