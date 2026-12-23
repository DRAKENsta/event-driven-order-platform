package com.ordersaga.notification.domain;

import com.ordersaga.common.event.EventEnvelope;
import com.ordersaga.common.event.OrderCancelledPayload;
import com.ordersaga.common.event.OrderConfirmedPayload;
import com.ordersaga.common.kafka.EventCodec;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {

  private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

  private final NotificationRepository repository;
  private final EventCodec codec;

  public NotificationService(NotificationRepository repository, EventCodec codec) {
    this.repository = repository;
    this.codec = codec;
  }

  @Transactional
  public void onOrderConfirmed(EventEnvelope envelope) {
    OrderConfirmedPayload payload = codec.payload(envelope, OrderConfirmedPayload.class);
    persist(
        payload.orderId(),
        payload.customerId(),
        "ORDER_CONFIRMED",
        "Order "
            + payload.orderId()
            + " confirmed for "
            + payload.totalAmount()
            + " "
            + payload.currency());
  }

  @Transactional
  public void onOrderCancelled(EventEnvelope envelope) {
    OrderCancelledPayload payload = codec.payload(envelope, OrderCancelledPayload.class);
    persist(
        payload.orderId(),
        payload.customerId(),
        "ORDER_CANCELLED",
        "Order " + payload.orderId() + " cancelled: " + payload.reason());
  }

  private void persist(UUID orderId, String customerId, String template, String body) {
    if (repository.existsByOrderIdAndTemplate(orderId, template)) {
      return;
    }
    Notification notification = new Notification();
    notification.setId(UUID.randomUUID());
    notification.setOrderId(orderId);
    notification.setCustomerId(customerId);
    notification.setChannel("EMAIL");
    notification.setTemplate(template);
    notification.setBody(body);
    notification.setCreatedAt(Instant.now());
    repository.save(notification);
    log.info("Recorded {} notification for order {}", template, orderId);
  }
}
