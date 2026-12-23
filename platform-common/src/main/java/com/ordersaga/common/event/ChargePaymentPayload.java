package com.ordersaga.common.event;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record ChargePaymentPayload(
    UUID orderId, String customerId, BigDecimal amount, String currency, List<OrderLine> items) {}
