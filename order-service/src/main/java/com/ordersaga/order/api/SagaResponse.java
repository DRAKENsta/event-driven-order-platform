package com.ordersaga.order.api;

import com.ordersaga.order.saga.SagaInstance;
import com.ordersaga.order.saga.SagaState;
import java.time.Instant;
import java.util.UUID;

public record SagaResponse(
    UUID sagaId,
    UUID orderId,
    SagaState state,
    String failureReason,
    Instant createdAt,
    Instant updatedAt) {

  public static SagaResponse from(SagaInstance saga) {
    return new SagaResponse(
        saga.getId(),
        saga.getOrderId(),
        saga.getState(),
        saga.getFailureReason(),
        saga.getCreatedAt(),
        saga.getUpdatedAt());
  }
}
