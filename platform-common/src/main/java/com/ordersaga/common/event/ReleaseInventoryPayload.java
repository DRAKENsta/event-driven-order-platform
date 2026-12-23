package com.ordersaga.common.event;

import java.util.UUID;

public record ReleaseInventoryPayload(UUID orderId, String reason) {}
