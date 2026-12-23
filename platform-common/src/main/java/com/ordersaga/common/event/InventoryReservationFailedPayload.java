package com.ordersaga.common.event;

import java.util.UUID;

public record InventoryReservationFailedPayload(UUID orderId, String reason) {}
