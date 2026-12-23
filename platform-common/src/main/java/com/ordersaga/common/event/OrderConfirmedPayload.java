package com.ordersaga.common.event;

import java.math.BigDecimal;
import java.util.UUID;

public record OrderConfirmedPayload(
    UUID orderId, String customerId, BigDecimal totalAmount, String currency) {}
