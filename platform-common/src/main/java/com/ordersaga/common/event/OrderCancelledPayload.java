package com.ordersaga.common.event;

import java.util.UUID;

public record OrderCancelledPayload(UUID orderId, String customerId, String reason) {}
