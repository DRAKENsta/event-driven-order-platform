package com.ordersaga.inventory.messaging;

import com.ordersaga.common.event.EventEnvelope;
import com.ordersaga.common.event.EventTypes;
import com.ordersaga.common.event.Topics;
import com.ordersaga.common.inbox.IdempotentEventProcessor;
import com.ordersaga.common.kafka.EventCodec;
import com.ordersaga.inventory.domain.InventoryService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class InventoryCommandListener {

  private final EventCodec codec;
  private final IdempotentEventProcessor processor;
  private final InventoryService inventoryService;

  public InventoryCommandListener(
      EventCodec codec, IdempotentEventProcessor processor, InventoryService inventoryService) {
    this.codec = codec;
    this.processor = processor;
    this.inventoryService = inventoryService;
  }

  @KafkaListener(topics = Topics.INVENTORY_COMMANDS, groupId = "${spring.kafka.consumer.group-id}")
  public void onCommand(String json) {
    EventEnvelope envelope = codec.read(json);
    processor.processOnce(
        envelope,
        () -> {
          switch (envelope.eventType()) {
            case EventTypes.RESERVE_INVENTORY -> inventoryService.reserve(envelope);
            case EventTypes.RELEASE_INVENTORY -> inventoryService.release(envelope);
            default ->
                throw new IllegalArgumentException(
                    "Unsupported inventory command " + envelope.eventType());
          }
        });
  }
}
