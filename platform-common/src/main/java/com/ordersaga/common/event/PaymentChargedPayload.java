package com.ordersaga.common.event;

import java.math.BigDecimal;
import java.util.UUID;

public record PaymentChargedPayload(
    UUID orderId, UUID paymentId, BigDecimal amount, String gatewayReference) {}
