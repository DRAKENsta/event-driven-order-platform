package com.ordersaga.common.event;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record OrderCreatedPayload(
    UUID orderId,
    String customerId,
    String currency,
    BigDecimal totalAmount,
    List<OrderLine> items) {}
