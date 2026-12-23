package com.ordersaga.common.event;

import java.util.UUID;

public record PaymentRefundedPayload(UUID orderId, UUID paymentId) {}
