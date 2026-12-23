package com.ordersaga.payment.messaging;

import com.ordersaga.common.event.EventEnvelope;
import com.ordersaga.common.event.EventTypes;
import com.ordersaga.common.event.Topics;
import com.ordersaga.common.inbox.IdempotentEventProcessor;
import com.ordersaga.common.kafka.EventCodec;
import com.ordersaga.payment.domain.PaymentService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class PaymentCommandListener {

  private final EventCodec codec;
  private final IdempotentEventProcessor processor;
  private final PaymentService paymentService;

  public PaymentCommandListener(
      EventCodec codec, IdempotentEventProcessor processor, PaymentService paymentService) {
    this.codec = codec;
    this.processor = processor;
    this.paymentService = paymentService;
  }

  @KafkaListener(topics = Topics.PAYMENT_COMMANDS, groupId = "${spring.kafka.consumer.group-id}")
  public void onCommand(String json) {
    EventEnvelope envelope = codec.read(json);
    processor.processOnce(
        envelope,
        () -> {
          switch (envelope.eventType()) {
            case EventTypes.CHARGE_PAYMENT -> paymentService.charge(envelope);
            case EventTypes.REFUND_PAYMENT -> paymentService.refund(envelope);
            default ->
                throw new IllegalArgumentException(
                    "Unsupported payment command " + envelope.eventType());
          }
        });
  }
}
