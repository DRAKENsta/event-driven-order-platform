package com.ordersaga.order.api;

import com.ordersaga.order.domain.CustomerOrder;
import com.ordersaga.order.domain.OrderStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderResponse(
    UUID id,
    String customerId,
    OrderStatus status,
    String currency,
    BigDecimal totalAmount,
    String failureReason,
    Instant createdAt,
    Instant updatedAt,
    List<Item> items) {

  public record Item(String sku, int quantity, BigDecimal unitPrice) {}

  public static OrderResponse from(CustomerOrder order) {
    return new OrderResponse(
        order.getId(),
        order.getCustomerId(),
        order.getStatus(),
        order.getCurrency(),
        order.getTotalAmount(),
        order.getFailureReason(),
        order.getCreatedAt(),
        order.getUpdatedAt(),
        order.getItems().stream()
            .map(item -> new Item(item.getSku(), item.getQuantity(), item.getUnitPrice()))
            .toList());
  }
}
