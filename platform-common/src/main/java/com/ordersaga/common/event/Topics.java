package com.ordersaga.common.event;

public final class Topics {

  public static final String ORDER_EVENTS = "order.events";
  public static final String INVENTORY_COMMANDS = "saga.inventory.commands";
  public static final String INVENTORY_EVENTS = "inventory.events";
  public static final String PAYMENT_COMMANDS = "saga.payment.commands";
  public static final String PAYMENT_EVENTS = "payment.events";

  public static final String ORDER_EVENTS_DLT = ORDER_EVENTS + ".DLT";
  public static final String INVENTORY_COMMANDS_DLT = INVENTORY_COMMANDS + ".DLT";
  public static final String INVENTORY_EVENTS_DLT = INVENTORY_EVENTS + ".DLT";
  public static final String PAYMENT_COMMANDS_DLT = PAYMENT_COMMANDS + ".DLT";
  public static final String PAYMENT_EVENTS_DLT = PAYMENT_EVENTS + ".DLT";

  private Topics() {}

  public static String dlt(String topic) {
    return topic + ".DLT";
  }
}
