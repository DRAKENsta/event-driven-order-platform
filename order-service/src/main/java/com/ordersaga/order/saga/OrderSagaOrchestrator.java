package com.ordersaga.order.saga;

import com.ordersaga.common.event.ChargePaymentPayload;
import com.ordersaga.common.event.EventEnvelope;
import com.ordersaga.common.event.EventTypes;
import com.ordersaga.common.event.InventoryReservationFailedPayload;
import com.ordersaga.common.event.InventoryReservedPayload;
import com.ordersaga.common.event.OrderCancelledPayload;
import com.ordersaga.common.event.OrderConfirmedPayload;
import com.ordersaga.common.event.OrderLine;
import com.ordersaga.common.event.PaymentFailedPayload;
import com.ordersaga.common.event.RefundPaymentPayload;
import com.ordersaga.common.event.ReleaseInventoryPayload;
import com.ordersaga.common.event.Topics;
import com.ordersaga.common.kafka.EventCodec;
import com.ordersaga.common.outbox.OutboxWriter;
import com.ordersaga.order.domain.CustomerOrder;
import com.ordersaga.order.domain.OrderRepository;
import com.ordersaga.order.domain.OrderStatus;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderSagaOrchestrator {

  private static final Logger log = LoggerFactory.getLogger(OrderSagaOrchestrator.class);

  private final OrderRepository orderRepository;
  private final SagaInstanceRepository sagaRepository;
  private final OutboxWriter outboxWriter;
  private final EventCodec codec;
  private final Counter completed;
  private final Counter cancelledInventory;
  private final Counter cancelledPayment;
  private final Counter cancelledTimeout;
  private final Timer sagaDuration;

  public OrderSagaOrchestrator(
      OrderRepository orderRepository,
      SagaInstanceRepository sagaRepository,
      OutboxWriter outboxWriter,
      EventCodec codec,
      MeterRegistry meterRegistry) {
    this.orderRepository = orderRepository;
    this.sagaRepository = sagaRepository;
    this.outboxWriter = outboxWriter;
    this.codec = codec;
    this.completed = meterRegistry.counter("saga_outcomes_total", "outcome", "completed");
    this.cancelledInventory =
        meterRegistry.counter("saga_outcomes_total", "outcome", "inventory_failed");
    this.cancelledPayment =
        meterRegistry.counter("saga_outcomes_total", "outcome", "payment_failed");
    this.cancelledTimeout = meterRegistry.counter("saga_outcomes_total", "outcome", "timeout");
    this.sagaDuration =
        Timer.builder("saga_duration")
            .description("End-to-end saga duration from start to terminal state")
            .publishPercentiles(0.5, 0.95, 0.99)
            .register(meterRegistry);
  }

  @Transactional
  public void onInventoryReserved(EventEnvelope envelope) {
    InventoryReservedPayload payload = codec.payload(envelope, InventoryReservedPayload.class);
    SagaInstance saga = requireSaga(payload.orderId());
    if (saga.getState() != SagaState.AWAITING_INVENTORY) {
      log.info(
          "Ignoring InventoryReserved for order {} in state {}",
          payload.orderId(),
          saga.getState());
      return;
    }
    CustomerOrder order = requireOrder(payload.orderId());
    saga.setState(SagaState.AWAITING_PAYMENT);
    saga.setUpdatedAt(Instant.now());
    List<OrderLine> lines =
        order.getItems().stream()
            .map(item -> new OrderLine(item.getSku(), item.getQuantity(), item.getUnitPrice()))
            .toList();
    ChargePaymentPayload charge =
        new ChargePaymentPayload(
            order.getId(),
            order.getCustomerId(),
            order.getTotalAmount(),
            order.getCurrency(),
            lines);
    outboxWriter.enqueue(
        Topics.PAYMENT_COMMANDS,
        "payment",
        EventEnvelope.of(
            EventTypes.CHARGE_PAYMENT,
            order.getId().toString(),
            envelope.correlationId(),
            envelope.eventId(),
            codec.tree(charge)));
    log.info("Saga {} reserved inventory; charging payment", saga.getId());
  }

  @Transactional
  public void onInventoryReservationFailed(EventEnvelope envelope) {
    InventoryReservationFailedPayload payload =
        codec.payload(envelope, InventoryReservationFailedPayload.class);
    SagaInstance saga = requireSaga(payload.orderId());
    if (saga.getState() != SagaState.AWAITING_INVENTORY) {
      return;
    }
    cancel(saga, payload.reason(), envelope, cancelledInventory);
  }

  @Transactional
  public void onPaymentCharged(EventEnvelope envelope) {
    UUID orderId = UUID.fromString(envelope.aggregateId());
    SagaInstance saga = requireSaga(orderId);
    if (saga.getState() != SagaState.AWAITING_PAYMENT) {
      log.info("Ignoring PaymentCharged for order {} in state {}", orderId, saga.getState());
      if (saga.getState() != SagaState.COMPLETED) {
        refund(orderId, envelope, "late payment after saga left awaiting-payment");
      }
      return;
    }
    CustomerOrder order = requireOrder(orderId);
    Instant now = Instant.now();
    order.setStatus(OrderStatus.CONFIRMED);
    order.setUpdatedAt(now);
    saga.setState(SagaState.COMPLETED);
    saga.setUpdatedAt(now);
    outboxWriter.enqueue(
        Topics.ORDER_EVENTS,
        "order",
        EventEnvelope.of(
            EventTypes.ORDER_CONFIRMED,
            order.getId().toString(),
            envelope.correlationId(),
            envelope.eventId(),
            codec.tree(
                new OrderConfirmedPayload(
                    order.getId(),
                    order.getCustomerId(),
                    order.getTotalAmount(),
                    order.getCurrency()))));
    completed.increment();
    sagaDuration.record(Duration.between(saga.getCreatedAt(), now));
    log.info("Saga {} completed for order {}", saga.getId(), orderId);
  }

  @Transactional
  public void onPaymentFailed(EventEnvelope envelope) {
    PaymentFailedPayload payload = codec.payload(envelope, PaymentFailedPayload.class);
    SagaInstance saga = requireSaga(payload.orderId());
    if (saga.getState() != SagaState.AWAITING_PAYMENT) {
      return;
    }
    saga.setState(SagaState.COMPENSATING_INVENTORY);
    saga.setFailureReason(payload.reason());
    saga.setUpdatedAt(Instant.now());
    outboxWriter.enqueue(
        Topics.INVENTORY_COMMANDS,
        "inventory",
        EventEnvelope.of(
            EventTypes.RELEASE_INVENTORY,
            payload.orderId().toString(),
            envelope.correlationId(),
            envelope.eventId(),
            codec.tree(new ReleaseInventoryPayload(payload.orderId(), payload.reason()))));
    log.info("Saga {} payment failed; releasing inventory", saga.getId());
  }

  @Transactional
  public void onInventoryReleased(EventEnvelope envelope) {
    UUID orderId = UUID.fromString(envelope.aggregateId());
    SagaInstance saga = requireSaga(orderId);
    if (saga.getState() != SagaState.COMPENSATING_INVENTORY) {
      return;
    }
    String reason = saga.getFailureReason() == null ? "compensated" : saga.getFailureReason();
    Counter counter = reason.contains("timeout") ? cancelledTimeout : cancelledPayment;
    cancel(saga, reason, envelope, counter);
  }

  @Transactional
  public void timeout(SagaInstance saga) {
    if (saga.getState() == SagaState.AWAITING_INVENTORY) {
      beginCompensation(saga, "saga timeout waiting for inventory", true);
      return;
    }
    if (saga.getState() == SagaState.AWAITING_PAYMENT) {
      beginCompensation(saga, "saga timeout waiting for payment", true);
      return;
    }
    if (saga.getState() == SagaState.COMPENSATING_INVENTORY) {
      beginCompensation(
          saga,
          saga.getFailureReason() == null ? "saga compensation retry" : saga.getFailureReason(),
          true);
    }
  }

  private void beginCompensation(SagaInstance saga, String reason, boolean refundIfCharged) {
    saga.setState(SagaState.COMPENSATING_INVENTORY);
    saga.setFailureReason(reason);
    saga.setUpdatedAt(Instant.now());
    EventEnvelope causation =
        EventEnvelope.of(
            EventTypes.RELEASE_INVENTORY,
            saga.getOrderId().toString(),
            saga.getOrderId(),
            saga.getId(),
            codec.tree(new ReleaseInventoryPayload(saga.getOrderId(), reason)));
    outboxWriter.enqueue(Topics.INVENTORY_COMMANDS, "inventory", causation);
    if (refundIfCharged) {
      refund(saga.getOrderId(), causation, reason);
    }
    log.info("Saga {} compensating: {}", saga.getId(), reason);
  }

  private void refund(UUID orderId, EventEnvelope causation, String reason) {
    outboxWriter.enqueue(
        Topics.PAYMENT_COMMANDS,
        "payment",
        EventEnvelope.of(
            EventTypes.REFUND_PAYMENT,
            orderId.toString(),
            causation.correlationId(),
            causation.eventId(),
            codec.tree(new RefundPaymentPayload(orderId, reason))));
  }

  private void cancel(SagaInstance saga, String reason, EventEnvelope causation, Counter counter) {
    CustomerOrder order = requireOrder(saga.getOrderId());
    Instant now = Instant.now();
    order.setStatus(OrderStatus.CANCELLED);
    order.setFailureReason(reason);
    order.setUpdatedAt(now);
    saga.setState(SagaState.CANCELLED);
    saga.setFailureReason(reason);
    saga.setUpdatedAt(now);
    outboxWriter.enqueue(
        Topics.ORDER_EVENTS,
        "order",
        EventEnvelope.of(
            EventTypes.ORDER_CANCELLED,
            order.getId().toString(),
            causation.correlationId(),
            causation.eventId(),
            codec.tree(new OrderCancelledPayload(order.getId(), order.getCustomerId(), reason))));
    counter.increment();
    sagaDuration.record(Duration.between(saga.getCreatedAt(), now));
    MDC.put("orderId", order.getId().toString());
    log.info("Saga {} cancelled for order {}: {}", saga.getId(), order.getId(), reason);
    MDC.remove("orderId");
  }

  private SagaInstance requireSaga(UUID orderId) {
    return sagaRepository
        .findByOrderId(orderId)
        .orElseThrow(() -> new IllegalStateException("Saga not found for order " + orderId));
  }

  private CustomerOrder requireOrder(UUID orderId) {
    return orderRepository
        .findById(orderId)
        .orElseThrow(() -> new IllegalStateException("Order not found " + orderId));
  }
}
