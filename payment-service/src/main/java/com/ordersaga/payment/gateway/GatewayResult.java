package com.ordersaga.payment.gateway;

public record GatewayResult(boolean approved, String reference, String reason) {

  public static GatewayResult approved(String reference) {
    return new GatewayResult(true, reference, null);
  }

  public static GatewayResult declined(String reason) {
    return new GatewayResult(false, null, reason);
  }
}
