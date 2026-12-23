package com.ordersaga.payment.gateway;

import com.ordersaga.common.event.DemoSkus;
import com.ordersaga.common.event.OrderLine;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Component;

@Component
public class SimulatedPaymentGateway {

  private final GatewayProperties properties;
  private final Timer timer;

  public SimulatedPaymentGateway(GatewayProperties properties, MeterRegistry meterRegistry) {
    this.properties = properties;
    this.timer =
        Timer.builder("payment_gateway_latency")
            .description("Simulated payment gateway latency")
            .publishPercentiles(0.5, 0.95, 0.99)
            .register(meterRegistry);
  }

  @CircuitBreaker(name = "paymentGateway", fallbackMethod = "chargeFallback")
  public GatewayResult charge(UUID orderId, BigDecimal amount, List<OrderLine> items) {
    Timer.Sample sample = Timer.start();
    try {
      long latency = properties.getLatencyMs();
      if (latency > properties.getTimeoutMs()) {
        sleep(properties.getTimeoutMs());
        throw new IllegalStateException(
            "payment gateway timed out after " + properties.getTimeoutMs() + "ms");
      }
      sleep(latency);
      boolean forcedDecline =
          items != null
              && items.stream().anyMatch(item -> DemoSkus.PAYMENT_DECLINE.equals(item.sku()));
      if (forcedDecline) {
        return GatewayResult.declined("card declined for demo SKU " + DemoSkus.PAYMENT_DECLINE);
      }
      if (ThreadLocalRandom.current().nextDouble() < properties.getFailureRate()) {
        return GatewayResult.declined("simulated gateway decline");
      }
      return GatewayResult.approved("ch_" + orderId.toString().substring(0, 8));
    } finally {
      sample.stop(timer);
    }
  }

  @CircuitBreaker(name = "paymentGateway")
  public GatewayResult refund(UUID orderId, String gatewayReference) {
    sleep(Math.min(properties.getLatencyMs(), properties.getTimeoutMs()));
    return GatewayResult.approved(
        gatewayReference == null ? "rfnd-" + orderId : "rfnd-" + gatewayReference);
  }

  @SuppressWarnings("unused")
  private GatewayResult chargeFallback(
      UUID orderId, BigDecimal amount, List<OrderLine> items, Throwable error) {
    return GatewayResult.declined(
        "payment gateway unavailable: " + error.getClass().getSimpleName());
  }

  private static void sleep(long latencyMs) {
    if (latencyMs <= 0) {
      return;
    }
    try {
      Thread.sleep(latencyMs);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Payment gateway interrupted", e);
    }
  }
}
