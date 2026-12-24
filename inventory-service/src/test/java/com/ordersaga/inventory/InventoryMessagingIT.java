package com.ordersaga.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ordersaga.common.dlt.DltMessageRepository;
import com.ordersaga.common.event.EventEnvelope;
import com.ordersaga.common.event.EventTypes;
import com.ordersaga.common.event.OrderLine;
import com.ordersaga.common.event.ReserveInventoryPayload;
import com.ordersaga.common.event.Topics;
import com.ordersaga.inventory.domain.InventoryItemRepository;
import com.ordersaga.inventory.domain.ReservationRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest
@Testcontainers
class InventoryMessagingIT {

  @Container @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

  @Container @ServiceConnection
  static KafkaContainer kafka = new KafkaContainer(DockerImageName.parse("apache/kafka:3.9.1"));

  @DynamicPropertySource
  static void extraProperties(DynamicPropertyRegistry registry) {
    registry.add("management.tracing.enabled", () -> "false");
    registry.add("platform.outbox.poll-interval-ms", () -> "100");
    registry.add("platform.security.enabled", () -> "false");
  }

  @Autowired KafkaTemplate<String, String> kafkaTemplate;

  @Autowired ObjectMapper objectMapper;

  @Autowired InventoryItemRepository itemRepository;

  @Autowired ReservationRepository reservationRepository;

  @Autowired DltMessageRepository dltMessageRepository;

  @Test
  void duplicateReserveCommandReservesStockOnce() throws Exception {
    int before = itemRepository.findById("SKU-WIDGET").orElseThrow().getAvailable();
    UUID orderId = UUID.randomUUID();
    EventEnvelope envelope =
        EventEnvelope.of(
            EventTypes.RESERVE_INVENTORY,
            orderId.toString(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            objectMapper.valueToTree(
                new ReserveInventoryPayload(
                    orderId, List.of(new OrderLine("SKU-WIDGET", 2, new BigDecimal("19.99"))))));
    String json = objectMapper.writeValueAsString(envelope);

    kafkaTemplate.send(Topics.INVENTORY_COMMANDS, orderId.toString(), json).get();
    kafkaTemplate.send(Topics.INVENTORY_COMMANDS, orderId.toString(), json).get();

    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(
            () -> {
              assertThat(reservationRepository.findByOrderId(orderId)).isPresent();
              assertThat(itemRepository.findById("SKU-WIDGET").orElseThrow().getAvailable())
                  .isEqualTo(before - 2);
            });
  }

  @Test
  void poisonMessageIsRoutedToDeadLetterStore() {
    kafkaTemplate.send(Topics.INVENTORY_COMMANDS, "poison", "{not-valid-json");

    await()
        .atMost(Duration.ofSeconds(40))
        .untilAsserted(
            () ->
                assertThat(dltMessageRepository.findAll())
                    .anyMatch(message -> message.getPayload().contains("not-valid-json")));
  }
}
