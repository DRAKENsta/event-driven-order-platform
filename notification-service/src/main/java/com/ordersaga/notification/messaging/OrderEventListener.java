package com.ordersaga.notification.messaging;

import com.ordersaga.common.event.EventEnvelope;
import com.ordersaga.common.event.EventTypes;
import com.ordersaga.common.event.Topics;
import com.ordersaga.common.inbox.IdempotentEventProcessor;
import com.ordersaga.common.kafka.EventCodec;
import com.ordersaga.notification.domain.NotificationService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class OrderEventListener {

  private final EventCodec codec;
  private final IdempotentEventProcessor processor;
  private final NotificationService notificationService;

  public OrderEventListener(
      EventCodec codec,
      IdempotentEventProcessor processor,
      NotificationService notificationService) {
    this.codec = codec;
    this.processor = processor;
    this.notificationService = notificationService;
  }

  @KafkaListener(topics = Topics.ORDER_EVENTS, groupId = "${spring.kafka.consumer.group-id}")
  public void onOrderEvent(String json) {
    EventEnvelope envelope = codec.read(json);
    processor.processOnce(
        envelope,
        () -> {
          switch (envelope.eventType()) {
            case EventTypes.ORDER_CONFIRMED -> notificationService.onOrderConfirmed(envelope);
            case EventTypes.ORDER_CANCELLED -> notificationService.onOrderCancelled(envelope);
            default -> {
              // OrderCreated is informational for this consumer.
            }
          }
        });
  }
}
