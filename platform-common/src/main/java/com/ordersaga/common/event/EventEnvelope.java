package com.ordersaga.common.event;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.UUID;

public record EventEnvelope(
    UUID eventId,
    String eventType,
    String aggregateId,
    UUID correlationId,
    UUID causationId,
    Instant occurredAt,
    int schemaVersion,
    JsonNode payload) {

  public static final int CURRENT_SCHEMA_VERSION = 1;

  public static EventEnvelope of(
      String eventType,
      String aggregateId,
      UUID correlationId,
      UUID causationId,
      JsonNode payload) {
    return new EventEnvelope(
        UUID.randomUUID(),
        eventType,
        aggregateId,
        correlationId,
        causationId,
        Instant.now(),
        CURRENT_SCHEMA_VERSION,
        payload);
  }
}
