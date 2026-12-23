package com.ordersaga.common.event;

import java.util.UUID;

public record RefundPaymentPayload(UUID orderId, String reason) {}
