package com.ordersaga.order.messaging;

import com.ordersaga.common.event.EventEnvelope;
import com.ordersaga.common.event.EventTypes;
import com.ordersaga.common.event.Topics;
import com.ordersaga.common.inbox.IdempotentEventProcessor;
import com.ordersaga.common.kafka.EventCodec;
import com.ordersaga.order.saga.OrderSagaOrchestrator;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class OrderSagaListener {

  private final EventCodec codec;
  private final IdempotentEventProcessor processor;
  private final OrderSagaOrchestrator orchestrator;

  public OrderSagaListener(
      EventCodec codec, IdempotentEventProcessor processor, OrderSagaOrchestrator orchestrator) {
    this.codec = codec;
    this.processor = processor;
    this.orchestrator = orchestrator;
  }

  @KafkaListener(topics = Topics.INVENTORY_EVENTS, groupId = "${spring.kafka.consumer.group-id}")
  public void onInventoryEvent(String json) {
    EventEnvelope envelope = codec.read(json);
    processor.processOnce(
        envelope,
        () -> {
          switch (envelope.eventType()) {
            case EventTypes.INVENTORY_RESERVED -> orchestrator.onInventoryReserved(envelope);
            case EventTypes.INVENTORY_RESERVATION_FAILED ->
                orchestrator.onInventoryReservationFailed(envelope);
            case EventTypes.INVENTORY_RELEASED -> orchestrator.onInventoryReleased(envelope);
            default -> {
              // Ignore unrelated inventory events.
            }
          }
        });
  }

  @KafkaListener(topics = Topics.PAYMENT_EVENTS, groupId = "${spring.kafka.consumer.group-id}")
  public void onPaymentEvent(String json) {
    EventEnvelope envelope = codec.read(json);
    processor.processOnce(
        envelope,
        () -> {
          switch (envelope.eventType()) {
            case EventTypes.PAYMENT_CHARGED -> orchestrator.onPaymentCharged(envelope);
            case EventTypes.PAYMENT_FAILED -> orchestrator.onPaymentFailed(envelope);
            default -> {
              // Refunds are recorded by payment-service; order is already cancelled.
            }
          }
        });
  }
}
