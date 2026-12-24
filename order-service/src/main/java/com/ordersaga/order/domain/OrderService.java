package com.ordersaga.order.domain;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ordersaga.common.event.EventEnvelope;
import com.ordersaga.common.event.EventTypes;
import com.ordersaga.common.event.OrderCreatedPayload;
import com.ordersaga.common.event.OrderLine;
import com.ordersaga.common.event.ReserveInventoryPayload;
import com.ordersaga.common.event.Topics;
import com.ordersaga.common.kafka.EventCodec;
import com.ordersaga.common.outbox.OutboxWriter;
import com.ordersaga.common.web.CorrelationIdFilter;
import com.ordersaga.order.api.CreateOrderRequest;
import com.ordersaga.order.api.OrderResponse;
import com.ordersaga.order.saga.SagaInstance;
import com.ordersaga.order.saga.SagaInstanceRepository;
import com.ordersaga.order.saga.SagaState;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class OrderService {

  private final OrderRepository orderRepository;
  private final SagaInstanceRepository sagaRepository;
  private final IdempotencyRecordRepository idempotencyRecordRepository;
  private final OutboxWriter outboxWriter;
  private final EventCodec codec;
  private final ObjectMapper objectMapper;

  public OrderService(
      OrderRepository orderRepository,
      SagaInstanceRepository sagaRepository,
      IdempotencyRecordRepository idempotencyRecordRepository,
      OutboxWriter outboxWriter,
      EventCodec codec,
      ObjectMapper objectMapper) {
    this.orderRepository = orderRepository;
    this.sagaRepository = sagaRepository;
    this.idempotencyRecordRepository = idempotencyRecordRepository;
    this.outboxWriter = outboxWriter;
    this.codec = codec;
    this.objectMapper = objectMapper;
  }

  @Transactional
  public IdempotentResult create(CreateOrderRequest request, String idempotencyKey) {
    String hash = hash(request);
    return idempotencyRecordRepository
        .findById(idempotencyKey)
        .map(existing -> replayOrConflict(existing, hash))
        .orElseGet(() -> createNew(request, idempotencyKey, hash));
  }

  @Transactional(readOnly = true)
  public OrderResponse get(UUID id) {
    return get(id, null);
  }

  @Transactional(readOnly = true)
  public OrderResponse get(UUID id, String customerId) {
    CustomerOrder order =
        orderRepository
            .findById(id)
            .orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
    if (customerId != null && !customerId.equals(order.getCustomerId())) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found");
    }
    return OrderResponse.from(order);
  }

  @Transactional(readOnly = true)
  public Page<OrderResponse> list(OrderStatus status, Pageable pageable) {
    return list(status, pageable, null);
  }

  @Transactional(readOnly = true)
  public Page<OrderResponse> list(OrderStatus status, Pageable pageable, String customerId) {
    Page<CustomerOrder> page;
    if (customerId == null) {
      page =
          status == null
              ? orderRepository.findAll(pageable)
              : orderRepository.findByStatus(status, pageable);
    } else {
      page =
          status == null
              ? orderRepository.findByCustomerId(customerId, pageable)
              : orderRepository.findByCustomerIdAndStatus(customerId, status, pageable);
    }
    return page.map(OrderResponse::from);
  }

  private IdempotentResult createNew(
      CreateOrderRequest request, String idempotencyKey, String hash) {
    if (request.customerId() == null || request.customerId().isBlank()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "customerId is required");
    }
    Instant now = Instant.now();
    CustomerOrder order = new CustomerOrder();
    order.setId(UUID.randomUUID());
    order.setCustomerId(request.customerId());
    order.setCurrency(request.currency().toUpperCase());
    order.setStatus(OrderStatus.PENDING);
    order.setCreatedAt(now);
    order.setUpdatedAt(now);

    BigDecimal total = BigDecimal.ZERO;
    for (CreateOrderRequest.Item item : request.items()) {
      OrderItem orderItem = new OrderItem();
      orderItem.setId(UUID.randomUUID());
      orderItem.setSku(item.sku());
      orderItem.setQuantity(item.quantity());
      orderItem.setUnitPrice(item.unitPrice().setScale(2, RoundingMode.HALF_UP));
      order.addItem(orderItem);
      total = total.add(orderItem.getUnitPrice().multiply(BigDecimal.valueOf(item.quantity())));
    }
    order.setTotalAmount(total.setScale(2, RoundingMode.HALF_UP));
    orderRepository.save(order);

    SagaInstance saga = new SagaInstance();
    saga.setId(UUID.randomUUID());
    saga.setOrderId(order.getId());
    saga.setState(SagaState.AWAITING_INVENTORY);
    saga.setCreatedAt(now);
    saga.setUpdatedAt(now);
    sagaRepository.save(saga);

    UUID correlationId = correlationId();
    List<OrderLine> lines =
        order.getItems().stream()
            .map(item -> new OrderLine(item.getSku(), item.getQuantity(), item.getUnitPrice()))
            .toList();
    EventEnvelope created =
        EventEnvelope.of(
            EventTypes.ORDER_CREATED,
            order.getId().toString(),
            correlationId,
            saga.getId(),
            codec.tree(
                new OrderCreatedPayload(
                    order.getId(),
                    order.getCustomerId(),
                    order.getCurrency(),
                    order.getTotalAmount(),
                    lines)));
    outboxWriter.enqueue(Topics.ORDER_EVENTS, "order", created);
    outboxWriter.enqueue(
        Topics.INVENTORY_COMMANDS,
        "inventory",
        EventEnvelope.of(
            EventTypes.RESERVE_INVENTORY,
            order.getId().toString(),
            correlationId,
            created.eventId(),
            codec.tree(new ReserveInventoryPayload(order.getId(), lines))));

    OrderResponse response = OrderResponse.from(order);
    persistIdempotency(idempotencyKey, hash, order.getId(), response);
    MDC.put("orderId", order.getId().toString());
    return new IdempotentResult(HttpStatus.CREATED.value(), response, false);
  }

  @Transactional
  public IdempotentResult create(
      CreateOrderRequest request, String idempotencyKey, String ownerCustomerId) {
    if (ownerCustomerId != null && !ownerCustomerId.isBlank()) {
      getOwnedReplay(idempotencyKey, ownerCustomerId);
    }
    return create(request, idempotencyKey);
  }

  private void getOwnedReplay(String idempotencyKey, String ownerCustomerId) {
    idempotencyRecordRepository
        .findById(idempotencyKey)
        .ifPresent(
            existing -> {
              CustomerOrder order =
                  orderRepository
                      .findById(existing.getOrderId())
                      .orElseThrow(
                          () ->
                              new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
              if (!ownerCustomerId.equals(order.getCustomerId())) {
                throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Idempotency-Key was reused with a different request body");
              }
            });
  }

  private IdempotentResult replayOrConflict(IdempotencyRecord existing, String hash) {
    if (!existing.getRequestHash().equals(hash)) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT, "Idempotency-Key was reused with a different request body");
    }
    try {
      OrderResponse body = objectMapper.readValue(existing.getResponseBody(), OrderResponse.class);
      return new IdempotentResult(existing.getResponseStatus(), body, true);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("Stored idempotent response is unreadable", e);
    }
  }

  private void persistIdempotency(String key, String hash, UUID orderId, OrderResponse response) {
    try {
      IdempotencyRecord record = new IdempotencyRecord();
      record.setIdempotencyKey(key);
      record.setRequestHash(hash);
      record.setOrderId(orderId);
      record.setResponseStatus(HttpStatus.CREATED.value());
      record.setResponseBody(objectMapper.writeValueAsString(response));
      record.setCreatedAt(Instant.now());
      idempotencyRecordRepository.save(record);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("Failed to persist idempotent response", e);
    }
  }

  private String hash(CreateOrderRequest request) {
    try {
      byte[] json = objectMapper.writeValueAsBytes(request);
      byte[] digest = MessageDigest.getInstance("SHA-256").digest(json);
      return HexFormat.of().formatHex(digest);
    } catch (JsonProcessingException | NoSuchAlgorithmException e) {
      throw new IllegalStateException("Unable to hash request", e);
    }
  }

  private static UUID correlationId() {
    String header = MDC.get(CorrelationIdFilter.MDC_KEY);
    if (header != null) {
      try {
        return UUID.fromString(header);
      } catch (IllegalArgumentException ignored) {
        return UUID.nameUUIDFromBytes(header.getBytes(StandardCharsets.UTF_8));
      }
    }
    return UUID.randomUUID();
  }

  public record IdempotentResult(int status, OrderResponse body, boolean replayed) {}
}
