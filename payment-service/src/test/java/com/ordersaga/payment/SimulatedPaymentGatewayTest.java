package com.ordersaga.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.ordersaga.common.event.DemoSkus;
import com.ordersaga.common.event.OrderLine;
import com.ordersaga.payment.gateway.GatewayProperties;
import com.ordersaga.payment.gateway.GatewayResult;
import com.ordersaga.payment.gateway.SimulatedPaymentGateway;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SimulatedPaymentGatewayTest {

  @Test
  void declinesDemoSku() {
    GatewayProperties properties = new GatewayProperties();
    properties.setLatencyMs(0);
    SimulatedPaymentGateway gateway =
        new SimulatedPaymentGateway(properties, new SimpleMeterRegistry());

    GatewayResult result =
        gateway.charge(
            UUID.randomUUID(),
            new BigDecimal("10.00"),
            List.of(new OrderLine(DemoSkus.PAYMENT_DECLINE, 1, new BigDecimal("10.00"))));

    assertThat(result.approved()).isFalse();
    assertThat(result.reason()).contains(DemoSkus.PAYMENT_DECLINE);
  }

  @Test
  void approvesNormalSkuWhenFailureRateIsZero() {
    GatewayProperties properties = new GatewayProperties();
    properties.setLatencyMs(0);
    properties.setFailureRate(0);
    SimulatedPaymentGateway gateway =
        new SimulatedPaymentGateway(properties, new SimpleMeterRegistry());

    GatewayResult result =
        gateway.charge(
            UUID.randomUUID(),
            new BigDecimal("19.99"),
            List.of(new OrderLine(DemoSkus.WIDGET, 1, new BigDecimal("19.99"))));

    assertThat(result.approved()).isTrue();
    assertThat(result.reference()).startsWith("ch_");
  }
}
