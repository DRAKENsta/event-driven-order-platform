package com.ordersaga.payment.api;

import com.ordersaga.payment.domain.Payment;
import com.ordersaga.payment.domain.PaymentRepository;
import com.ordersaga.payment.gateway.GatewayProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Payments")
@EnableConfigurationProperties(GatewayProperties.class)
public class PaymentController {

  private final PaymentRepository paymentRepository;
  private final GatewayProperties gatewayProperties;

  public PaymentController(
      PaymentRepository paymentRepository, GatewayProperties gatewayProperties) {
    this.paymentRepository = paymentRepository;
    this.gatewayProperties = gatewayProperties;
  }

  @GetMapping("/payments/by-order/{orderId}")
  @PreAuthorize("hasAnyRole('customer','admin')")
  @Operation(summary = "Get payment for an order")
  public PaymentView getByOrder(@PathVariable UUID orderId) {
    Payment payment =
        paymentRepository
            .findByOrderId(orderId)
            .orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment not found"));
    return PaymentView.from(payment);
  }

  @GetMapping("/admin/gateway")
  @PreAuthorize("hasRole('admin')")
  @Operation(summary = "Read simulated gateway settings")
  public GatewayView gateway() {
    return GatewayView.from(gatewayProperties);
  }

  @PutMapping("/admin/gateway")
  @PreAuthorize("hasRole('admin')")
  @Operation(summary = "Update simulated gateway failure rate and latency")
  public GatewayView updateGateway(@Valid @RequestBody GatewayUpdate update) {
    if (update.failureRate() != null) {
      gatewayProperties.setFailureRate(update.failureRate());
    }
    if (update.latencyMs() != null) {
      gatewayProperties.setLatencyMs(update.latencyMs());
    }
    if (update.timeoutMs() != null) {
      gatewayProperties.setTimeoutMs(update.timeoutMs());
    }
    return GatewayView.from(gatewayProperties);
  }

  public record PaymentView(
      UUID id,
      UUID orderId,
      BigDecimal amount,
      String currency,
      Payment.Status status,
      String gatewayReference,
      String failureReason,
      Instant createdAt) {
    static PaymentView from(Payment payment) {
      return new PaymentView(
          payment.getId(),
          payment.getOrderId(),
          payment.getAmount(),
          payment.getCurrency(),
          payment.getStatus(),
          payment.getGatewayReference(),
          payment.getFailureReason(),
          payment.getCreatedAt());
    }
  }

  public record GatewayView(double failureRate, long latencyMs, int timeoutMs) {
    static GatewayView from(GatewayProperties properties) {
      return new GatewayView(
          properties.getFailureRate(), properties.getLatencyMs(), properties.getTimeoutMs());
    }
  }

  public record GatewayUpdate(
      @DecimalMin("0.0") @DecimalMax("1.0") Double failureRate,
      @Min(0) Long latencyMs,
      @Min(1) Integer timeoutMs) {}
}
