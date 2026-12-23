package com.ordersaga.order.saga;

public enum SagaState {
  AWAITING_INVENTORY,
  AWAITING_PAYMENT,
  COMPENSATING_INVENTORY,
  COMPLETED,
  CANCELLED
}
