package com.ordersaga.payment.domain;

import com.ordersaga.common.event.ChargePaymentPayload;
import com.ordersaga.common.event.EventEnvelope;
import com.ordersaga.common.event.EventTypes;
import com.ordersaga.common.event.PaymentChargedPayload;
import com.ordersaga.common.event.PaymentFailedPayload;
import com.ordersaga.common.event.PaymentRefundedPayload;
import com.ordersaga.common.event.RefundPaymentPayload;
import com.ordersaga.common.event.Topics;
import com.ordersaga.common.kafka.EventCodec;
import com.ordersaga.common.outbox.OutboxWriter;
import com.ordersaga.payment.gateway.GatewayResult;
import com.ordersaga.payment.gateway.SimulatedPaymentGateway;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentService {

  private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

  private final PaymentRepository paymentRepository;
  private final SimulatedPaymentGateway gateway;
  private final OutboxWriter outboxWriter;
  private final EventCodec codec;

  public PaymentService(
      PaymentRepository paymentRepository,
      SimulatedPaymentGateway gateway,
      OutboxWriter outboxWriter,
      EventCodec codec) {
    this.paymentRepository = paymentRepository;
    this.gateway = gateway;
    this.outboxWriter = outboxWriter;
    this.codec = codec;
  }

  @Transactional
  public void charge(EventEnvelope envelope) {
    ChargePaymentPayload payload = codec.payload(envelope, ChargePaymentPayload.class);
    if (paymentRepository.findByOrderId(payload.orderId()).isPresent()) {
      log.info("Payment already recorded for order {}", payload.orderId());
      return;
    }

    GatewayResult result;
    try {
      result = gateway.charge(payload.orderId(), payload.amount(), payload.items());
    } catch (Exception ex) {
      result = GatewayResult.declined("gateway timeout or error: " + ex.getMessage());
    }

    Instant now = Instant.now();
    Payment payment = new Payment();
    payment.setId(UUID.randomUUID());
    payment.setOrderId(payload.orderId());
    payment.setCustomerId(payload.customerId());
    payment.setAmount(payload.amount());
    payment.setCurrency(payload.currency());
    payment.setCreatedAt(now);
    payment.setUpdatedAt(now);

    if (result.approved()) {
      payment.setStatus(Payment.Status.CHARGED);
      payment.setGatewayReference(result.reference());
      paymentRepository.save(payment);
      outboxWriter.enqueue(
          Topics.PAYMENT_EVENTS,
          "payment",
          EventEnvelope.of(
              EventTypes.PAYMENT_CHARGED,
              payload.orderId().toString(),
              envelope.correlationId(),
              envelope.eventId(),
              codec.tree(
                  new PaymentChargedPayload(
                      payload.orderId(), payment.getId(), payload.amount(), result.reference()))));
      log.info("Charged payment for order {}", payload.orderId());
    } else {
      payment.setStatus(Payment.Status.FAILED);
      payment.setFailureReason(result.reason());
      paymentRepository.save(payment);
      outboxWriter.enqueue(
          Topics.PAYMENT_EVENTS,
          "payment",
          EventEnvelope.of(
              EventTypes.PAYMENT_FAILED,
              payload.orderId().toString(),
              envelope.correlationId(),
              envelope.eventId(),
              codec.tree(new PaymentFailedPayload(payload.orderId(), result.reason()))));
      log.info("Payment failed for order {}: {}", payload.orderId(), result.reason());
    }
  }

  @Transactional
  public void refund(EventEnvelope envelope) {
    RefundPaymentPayload payload = codec.payload(envelope, RefundPaymentPayload.class);
    Payment payment = paymentRepository.findByOrderId(payload.orderId()).orElse(null);
    if (payment == null || payment.getStatus() == Payment.Status.FAILED) {
      return;
    }
    if (payment.getStatus() == Payment.Status.REFUNDED) {
      return;
    }
    gateway.refund(payload.orderId(), payment.getGatewayReference());
    payment.setStatus(Payment.Status.REFUNDED);
    payment.setUpdatedAt(Instant.now());
    outboxWriter.enqueue(
        Topics.PAYMENT_EVENTS,
        "payment",
        EventEnvelope.of(
            EventTypes.PAYMENT_REFUNDED,
            payload.orderId().toString(),
            envelope.correlationId(),
            envelope.eventId(),
            codec.tree(new PaymentRefundedPayload(payload.orderId(), payment.getId()))));
    log.info("Refunded payment for order {}", payload.orderId());
  }
}
