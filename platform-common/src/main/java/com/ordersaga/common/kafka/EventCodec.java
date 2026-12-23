package com.ordersaga.common.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ordersaga.common.event.EventEnvelope;
import org.springframework.stereotype.Component;

@Component
public class EventCodec {

  private final ObjectMapper objectMapper;

  public EventCodec(ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
  }

  public EventEnvelope read(String json) {
    try {
      EventEnvelope envelope = objectMapper.readValue(json, EventEnvelope.class);
      if (envelope.eventId() == null
          || envelope.eventType() == null
          || envelope.payload() == null) {
        throw new IllegalArgumentException("Event envelope is missing required fields");
      }
      return envelope;
    } catch (JsonProcessingException e) {
      throw new IllegalArgumentException("Malformed event payload", e);
    }
  }

  public <T> T payload(EventEnvelope envelope, Class<T> type) {
    try {
      return objectMapper.treeToValue(envelope.payload(), type);
    } catch (JsonProcessingException e) {
      throw new IllegalArgumentException("Malformed payload for " + envelope.eventType(), e);
    }
  }

  public JsonNode tree(Object value) {
    return objectMapper.valueToTree(value);
  }
}
