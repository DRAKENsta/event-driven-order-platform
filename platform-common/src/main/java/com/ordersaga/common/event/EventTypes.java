package com.ordersaga.common.event;

public final class EventTypes {

  public static final String ORDER_CREATED = "OrderCreated";
  public static final String ORDER_CONFIRMED = "OrderConfirmed";
  public static final String ORDER_CANCELLED = "OrderCancelled";

  public static final String RESERVE_INVENTORY = "ReserveInventory";
  public static final String RELEASE_INVENTORY = "ReleaseInventory";
  public static final String INVENTORY_RESERVED = "InventoryReserved";
  public static final String INVENTORY_RESERVATION_FAILED = "InventoryReservationFailed";
  public static final String INVENTORY_RELEASED = "InventoryReleased";

  public static final String CHARGE_PAYMENT = "ChargePayment";
  public static final String REFUND_PAYMENT = "RefundPayment";
  public static final String PAYMENT_CHARGED = "PaymentCharged";
  public static final String PAYMENT_FAILED = "PaymentFailed";
  public static final String PAYMENT_REFUNDED = "PaymentRefunded";

  private EventTypes() {}
}
