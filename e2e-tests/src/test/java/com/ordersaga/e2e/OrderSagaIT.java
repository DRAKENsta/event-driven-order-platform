package com.ordersaga.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

@Testcontainers
class OrderSagaIT {

  @Container
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

  @Container
  static KafkaContainer kafka = new KafkaContainer(DockerImageName.parse("apache/kafka:3.9.1"));

  static final List<Process> PROCESSES = new ArrayList<>();
  static final HttpClient HTTP = HttpClient.newHttpClient();
  static final ObjectMapper MAPPER = new ObjectMapper();

  @BeforeAll
  static void startPlatform() throws Exception {
    createDatabases();
    startService("order-service", 18081, "orders");
    startService("payment-service", 18082, "payments");
    startService("inventory-service", 18083, "inventory");
    startService("notification-service", 18084, "notifications");
    awaitHealthy(18081);
    awaitHealthy(18082);
    awaitHealthy(18083);
    awaitHealthy(18084);
  }

  @AfterAll
  static void stopPlatform() {
    for (Process process : PROCESSES) {
      process.destroy();
      try {
        process.waitFor(10, TimeUnit.SECONDS);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
      process.destroyForcibly();
    }
  }

  @Test
  void happyPathConfirmsOrderAndNotifies() throws Exception {
    JsonNode created = placeOrder("cust-happy", "SKU-WIDGET", 1, "it-happy-" + UUID.randomUUID());
    String orderId = created.get("id").asText();

    JsonNode confirmed = awaitStatus(orderId, "CONFIRMED");
    assertThat(confirmed.get("status").asText()).isEqualTo("CONFIRMED");

    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(
            () -> {
              JsonNode notes =
                  getJson("http://localhost:18084/api/v1/notifications?orderId=" + orderId);
              assertThat(notes.isArray()).isTrue();
              assertThat(notes.toString()).contains("ORDER_CONFIRMED");
            });
  }

  @Test
  void inventoryFailureCancelsOrderWithoutCharging() throws Exception {
    JsonNode created = placeOrder("cust-oos", "SKU-OUT-OF-STOCK", 1, "it-oos-" + UUID.randomUUID());
    String orderId = created.get("id").asText();

    JsonNode cancelled = awaitStatus(orderId, "CANCELLED");
    assertThat(cancelled.get("failureReason").asText()).contains("Insufficient stock");

    HttpResponse<String> paymentResponse =
        HTTP.send(
            HttpRequest.newBuilder(
                    URI.create("http://localhost:18082/api/v1/payments/by-order/" + orderId))
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(paymentResponse.statusCode()).isEqualTo(404);
  }

  @Test
  void paymentFailureReleasesInventoryAndCancelsOrder() throws Exception {
    int before = stock("SKU-PAYMENT-DECLINE");
    JsonNode created =
        placeOrder("cust-pay", "SKU-PAYMENT-DECLINE", 2, "it-pay-" + UUID.randomUUID());
    String orderId = created.get("id").asText();

    JsonNode cancelled = awaitStatus(orderId, "CANCELLED");
    assertThat(cancelled.get("failureReason").asText()).contains("declined");

    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() -> assertThat(stock("SKU-PAYMENT-DECLINE")).isEqualTo(before));

    JsonNode payment = getJson("http://localhost:18082/api/v1/payments/by-order/" + orderId);
    assertThat(payment.get("status").asText()).isEqualTo("FAILED");
  }

  @Test
  void duplicateIdempotencyKeyReturnsSameOrder() throws Exception {
    String key = "it-idem-" + UUID.randomUUID();
    JsonNode first = placeOrder("cust-idem", "SKU-WIDGET", 1, key);
    JsonNode second = placeOrder("cust-idem", "SKU-WIDGET", 1, key);
    assertThat(second.get("id").asText()).isEqualTo(first.get("id").asText());
  }

  private static JsonNode placeOrder(String customerId, String sku, int qty, String idempotencyKey)
      throws Exception {
    String body =
        """
        {"customerId":"%s","currency":"USD","items":[{"sku":"%s","quantity":%d,"unitPrice":19.99}]}
        """
            .formatted(customerId, sku, qty);
    HttpResponse<String> response =
        HTTP.send(
            HttpRequest.newBuilder(URI.create("http://localhost:18081/api/v1/orders"))
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", idempotencyKey)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(response.statusCode()).isIn(200, 201);
    return MAPPER.readTree(response.body());
  }

  private static JsonNode awaitStatus(String orderId, String status) {
    final JsonNode[] holder = new JsonNode[1];
    await()
        .atMost(Duration.ofSeconds(40))
        .untilAsserted(
            () -> {
              JsonNode order = getJson("http://localhost:18081/api/v1/orders/" + orderId);
              assertThat(order.get("status").asText()).isEqualTo(status);
              holder[0] = order;
            });
    return holder[0];
  }

  private static int stock(String sku) throws Exception {
    return getJson("http://localhost:18083/api/v1/inventory/" + sku).get("available").asInt();
  }

  private static JsonNode getJson(String url) throws Exception {
    HttpResponse<String> response =
        HTTP.send(
            HttpRequest.newBuilder(URI.create(url)).GET().build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(response.statusCode()).isEqualTo(200);
    return MAPPER.readTree(response.body());
  }

  private static boolean healthy(int port) {
    try {
      HttpResponse<String> response =
          HTTP.send(
              HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/actuator/health"))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      return response.statusCode() == 200;
    } catch (Exception ex) {
      return false;
    }
  }

  private static void startService(String module, int port, String database) throws IOException {
    Path jar =
        Path.of("..", module, "target", module + "-1.0.0-SNAPSHOT-exec.jar").toAbsolutePath();
    if (!Files.exists(jar)) {
      throw new IllegalStateException("Missing executable jar: " + jar);
    }
    Path log = Path.of("target", module + "-e2e.log");
    Files.createDirectories(log.getParent());
    String jdbc =
        "jdbc:postgresql://%s:%d/%s"
            .formatted(postgres.getHost(), postgres.getMappedPort(5432), database);
    ProcessBuilder builder =
        new ProcessBuilder(
            "java",
            "-jar",
            jar.toString(),
            "--server.port=" + port,
            "--spring.datasource.url=" + jdbc,
            "--spring.datasource.username=" + postgres.getUsername(),
            "--spring.datasource.password=" + postgres.getPassword(),
            "--spring.kafka.bootstrap-servers=" + kafka.getBootstrapServers(),
            "--management.tracing.enabled=false",
            "--platform.outbox.poll-interval-ms=100",
            "--platform.security.enabled=false",
            "--payment.gateway.latency-ms=0");
    builder.redirectErrorStream(true);
    builder.redirectOutput(log.toFile());
    PROCESSES.add(builder.start());
  }

  private static void createDatabases() throws Exception {
    try (Connection connection =
            DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        Statement statement = connection.createStatement()) {
      statement.execute("CREATE DATABASE orders");
      statement.execute("CREATE DATABASE payments");
      statement.execute("CREATE DATABASE inventory");
      statement.execute("CREATE DATABASE notifications");
    }
  }

  private static void awaitHealthy(int port) {
    await().atMost(Duration.ofSeconds(90)).until(() -> healthy(port));
  }
}
