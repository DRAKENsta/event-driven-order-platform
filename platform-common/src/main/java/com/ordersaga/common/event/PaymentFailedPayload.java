package com.ordersaga.common.event;

import java.util.UUID;

public record PaymentFailedPayload(UUID orderId, String reason) {}
