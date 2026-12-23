package com.ordersaga.common.event;

import java.util.UUID;

public record InventoryReleasedPayload(UUID orderId, UUID reservationId) {}
