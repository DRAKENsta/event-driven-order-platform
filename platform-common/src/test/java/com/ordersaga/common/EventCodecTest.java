package com.ordersaga.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.ordersaga.common.event.EventEnvelope;
import com.ordersaga.common.event.EventTypes;
import com.ordersaga.common.event.InventoryReservedPayload;
import com.ordersaga.common.kafka.EventCodec;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EventCodecTest {

  private EventCodec codec;
  private ObjectMapper mapper;

  @BeforeEach
  void setUp() {
    mapper = new ObjectMapper().registerModule(new JavaTimeModule());
    codec = new EventCodec(mapper);
  }

  @Test
  void roundTripsEnvelopeAndPayload() throws Exception {
    UUID orderId = UUID.randomUUID();
    UUID reservationId = UUID.randomUUID();
    EventEnvelope envelope =
        EventEnvelope.of(
            EventTypes.INVENTORY_RESERVED,
            orderId.toString(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            codec.tree(new InventoryReservedPayload(orderId, reservationId)));

    EventEnvelope decoded = codec.read(mapper.writeValueAsString(envelope));
    InventoryReservedPayload payload = codec.payload(decoded, InventoryReservedPayload.class);

    assertThat(decoded.eventType()).isEqualTo(EventTypes.INVENTORY_RESERVED);
    assertThat(payload.orderId()).isEqualTo(orderId);
    assertThat(payload.reservationId()).isEqualTo(reservationId);
  }

  @Test
  void rejectsMalformedJson() {
    assertThatThrownBy(() -> codec.read("{not-json"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Malformed");
  }
}
