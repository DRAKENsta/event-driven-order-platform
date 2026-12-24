package com.ordersaga.order.api;

import com.ordersaga.common.security.AuthenticatedCaller;
import com.ordersaga.order.domain.OrderService;
import com.ordersaga.order.domain.OrderStatus;
import com.ordersaga.order.saga.SagaInstanceRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.net.URI;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/orders")
@Validated
@Tag(name = "Orders")
public class OrderController {

  private final OrderService orderService;
  private final SagaInstanceRepository sagaInstanceRepository;
  private final AuthenticatedCaller caller;

  public OrderController(
      OrderService orderService,
      SagaInstanceRepository sagaInstanceRepository,
      AuthenticatedCaller caller) {
    this.orderService = orderService;
    this.sagaInstanceRepository = sagaInstanceRepository;
    this.caller = caller;
  }

  @PostMapping
  @PreAuthorize("hasAnyRole('customer','admin')")
  @Operation(
      summary = "Place an order",
      description = "Creates a pending order and starts the reserve-charge-confirm saga.")
  @ApiResponse(
      responseCode = "201",
      description = "Order accepted",
      headers = @Header(name = "Location", description = "Order resource"))
  @ApiResponse(
      responseCode = "409",
      description = "Idempotency key reused with a different body",
      content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
  public ResponseEntity<OrderResponse> create(
      @Parameter(required = true, description = "Client-generated idempotency key")
          @RequestHeader("Idempotency-Key")
          String idempotencyKey,
      @Valid @RequestBody CreateOrderRequest request,
      Authentication authentication) {
    if (idempotencyKey.isBlank() || idempotencyKey.length() > 128) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Idempotency-Key must be 1-128 characters");
    }
    CreateOrderRequest bound = bindCustomer(request, authentication);
    String owner =
        caller.securityEnabled() && !caller.isAdmin(authentication) ? bound.customerId() : null;
    OrderService.IdempotentResult result = orderService.create(bound, idempotencyKey, owner);
    return ResponseEntity.status(result.status())
        .location(URI.create("/api/v1/orders/" + result.body().id()))
        .header("Idempotent-Replayed", Boolean.toString(result.replayed()))
        .body(result.body());
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAnyRole('customer','admin')")
  @Operation(summary = "Get an order by id")
  public OrderResponse get(@PathVariable UUID id, Authentication authentication) {
    return orderService.get(id, visibleCustomerId(authentication));
  }

  @GetMapping("/{id}/saga")
  @PreAuthorize("hasAnyRole('customer','admin')")
  @Operation(summary = "Get saga state for an order")
  public SagaResponse saga(@PathVariable UUID id, Authentication authentication) {
    orderService.get(id, visibleCustomerId(authentication));
    return sagaInstanceRepository
        .findByOrderId(id)
        .map(SagaResponse::from)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Saga not found"));
  }

  @GetMapping
  @PreAuthorize("hasAnyRole('customer','admin')")
  @Operation(summary = "List orders with pagination")
  public PageResponse<OrderResponse> list(
      @RequestParam(required = false) OrderStatus status,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
      Authentication authentication) {
    return PageResponse.from(
        orderService.list(
            status,
            PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt")),
            visibleCustomerId(authentication)));
  }

  private CreateOrderRequest bindCustomer(
      CreateOrderRequest request, Authentication authentication) {
    if (!caller.securityEnabled()) {
      return request;
    }
    if (caller.isAdmin(authentication)
        && request.customerId() != null
        && !request.customerId().isBlank()) {
      return request;
    }
    String username = caller.username(authentication);
    if (username == null || username.isBlank()) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token is missing a username");
    }
    return new CreateOrderRequest(username, request.currency(), request.items());
  }

  private String visibleCustomerId(Authentication authentication) {
    if (!caller.securityEnabled() || caller.isAdmin(authentication)) {
      return null;
    }
    return caller.username(authentication);
  }
}
