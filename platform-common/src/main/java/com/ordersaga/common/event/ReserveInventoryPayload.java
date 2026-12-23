package com.ordersaga.common.event;

import java.util.List;
import java.util.UUID;

public record ReserveInventoryPayload(UUID orderId, List<OrderLine> items) {}
