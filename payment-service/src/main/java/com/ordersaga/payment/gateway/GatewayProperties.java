package com.ordersaga.payment.gateway;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "payment.gateway")
public class GatewayProperties {

  private final AtomicReference<Double> failureRate = new AtomicReference<>(0.0);
  private final AtomicLong latencyMs = new AtomicLong(40);
  private final AtomicInteger timeoutMs = new AtomicInteger(2000);

  public double getFailureRate() {
    return failureRate.get();
  }

  public void setFailureRate(double failureRate) {
    this.failureRate.set(Math.max(0.0, Math.min(1.0, failureRate)));
  }

  public long getLatencyMs() {
    return latencyMs.get();
  }

  public void setLatencyMs(long latencyMs) {
    this.latencyMs.set(Math.max(0, latencyMs));
  }

  public int getTimeoutMs() {
    return timeoutMs.get();
  }

  public void setTimeoutMs(int timeoutMs) {
    this.timeoutMs.set(Math.max(1, timeoutMs));
  }
}
