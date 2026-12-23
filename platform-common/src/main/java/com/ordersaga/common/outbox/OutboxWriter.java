package com.ordersaga.common.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ordersaga.common.event.EventEnvelope;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class OutboxWriter {

  private final OutboxEventRepository repository;
  private final ObjectMapper objectMapper;

  public OutboxWriter(OutboxEventRepository repository, ObjectMapper objectMapper) {
    this.repository = repository;
    this.objectMapper = objectMapper;
  }

  public void enqueue(String topic, String aggregateType, EventEnvelope envelope) {
    OutboxEvent event = new OutboxEvent();
    event.setId(envelope.eventId());
    event.setAggregateType(aggregateType);
    event.setAggregateId(envelope.aggregateId());
    event.setEventType(envelope.eventType());
    event.setTopic(topic);
    event.setPartitionKey(envelope.aggregateId());
    event.setPayload(write(envelope));
    event.setCreatedAt(Instant.now());
    event.setPublishAttempts(0);
    repository.save(event);
  }

  private String write(EventEnvelope envelope) {
    try {
      return objectMapper.writeValueAsString(envelope);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("Failed to serialize outbox event " + envelope.eventId(), e);
    }
  }
}
