package com.ordersaga.common.event;

import java.util.UUID;

public record InventoryReservedPayload(UUID orderId, UUID reservationId) {}
