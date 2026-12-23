package com.ordersaga.inventory.domain;

import com.ordersaga.common.event.EventEnvelope;
import com.ordersaga.common.event.EventTypes;
import com.ordersaga.common.event.InventoryReleasedPayload;
import com.ordersaga.common.event.InventoryReservationFailedPayload;
import com.ordersaga.common.event.InventoryReservedPayload;
import com.ordersaga.common.event.OrderLine;
import com.ordersaga.common.event.ReleaseInventoryPayload;
import com.ordersaga.common.event.ReserveInventoryPayload;
import com.ordersaga.common.event.Topics;
import com.ordersaga.common.kafka.EventCodec;
import com.ordersaga.common.outbox.OutboxWriter;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryService {

  private static final Logger log = LoggerFactory.getLogger(InventoryService.class);

  private final InventoryItemRepository itemRepository;
  private final ReservationRepository reservationRepository;
  private final OutboxWriter outboxWriter;
  private final EventCodec codec;

  public InventoryService(
      InventoryItemRepository itemRepository,
      ReservationRepository reservationRepository,
      OutboxWriter outboxWriter,
      EventCodec codec) {
    this.itemRepository = itemRepository;
    this.reservationRepository = reservationRepository;
    this.outboxWriter = outboxWriter;
    this.codec = codec;
  }

  @Transactional
  public void reserve(EventEnvelope envelope) {
    ReserveInventoryPayload payload = codec.payload(envelope, ReserveInventoryPayload.class);
    if (reservationRepository.findByOrderId(payload.orderId()).isPresent()) {
      log.info("Reservation already exists for order {}", payload.orderId());
      return;
    }

    List<InventoryItem> locked = new ArrayList<>();
    for (OrderLine line : payload.items()) {
      InventoryItem item = itemRepository.lockBySku(line.sku()).orElse(null);
      if (item == null) {
        fail(envelope, payload.orderId(), "Unknown SKU " + line.sku());
        return;
      }
      if (item.getAvailable() < line.quantity()) {
        fail(
            envelope,
            payload.orderId(),
            "Insufficient stock for "
                + line.sku()
                + ": requested "
                + line.quantity()
                + ", available "
                + item.getAvailable());
        return;
      }
      locked.add(item);
    }

    Instant now = Instant.now();
    Reservation reservation = new Reservation();
    reservation.setId(UUID.randomUUID());
    reservation.setOrderId(payload.orderId());
    reservation.setStatus(Reservation.Status.RESERVED);
    reservation.setCreatedAt(now);
    reservation.setUpdatedAt(now);

    for (int i = 0; i < payload.items().size(); i++) {
      OrderLine line = payload.items().get(i);
      InventoryItem item = locked.get(i);
      item.setAvailable(item.getAvailable() - line.quantity());
      item.setReserved(item.getReserved() + line.quantity());
      ReservationItem reservationItem = new ReservationItem();
      reservationItem.setId(UUID.randomUUID());
      reservationItem.setSku(line.sku());
      reservationItem.setQuantity(line.quantity());
      reservation.addItem(reservationItem);
    }
    reservationRepository.save(reservation);

    outboxWriter.enqueue(
        Topics.INVENTORY_EVENTS,
        "inventory",
        EventEnvelope.of(
            EventTypes.INVENTORY_RESERVED,
            payload.orderId().toString(),
            envelope.correlationId(),
            envelope.eventId(),
            codec.tree(new InventoryReservedPayload(payload.orderId(), reservation.getId()))));
    log.info("Reserved inventory for order {}", payload.orderId());
  }

  @Transactional
  public void release(EventEnvelope envelope) {
    ReleaseInventoryPayload payload = codec.payload(envelope, ReleaseInventoryPayload.class);
    Reservation reservation = reservationRepository.findByOrderId(payload.orderId()).orElse(null);
    if (reservation == null) {
      log.info("No reservation to release for order {}", payload.orderId());
      outboxWriter.enqueue(
          Topics.INVENTORY_EVENTS,
          "inventory",
          EventEnvelope.of(
              EventTypes.INVENTORY_RELEASED,
              payload.orderId().toString(),
              envelope.correlationId(),
              envelope.eventId(),
              codec.tree(new InventoryReleasedPayload(payload.orderId(), payload.orderId()))));
      return;
    }
    if (reservation.getStatus() == Reservation.Status.RELEASED) {
      log.info("Reservation already released for order {}", payload.orderId());
      outboxWriter.enqueue(
          Topics.INVENTORY_EVENTS,
          "inventory",
          EventEnvelope.of(
              EventTypes.INVENTORY_RELEASED,
              payload.orderId().toString(),
              envelope.correlationId(),
              envelope.eventId(),
              codec.tree(new InventoryReleasedPayload(payload.orderId(), reservation.getId()))));
      return;
    }
    for (ReservationItem item : reservation.getItems()) {
      InventoryItem stock =
          itemRepository
              .lockBySku(item.getSku())
              .orElseThrow(() -> new IllegalStateException("Missing SKU " + item.getSku()));
      stock.setReserved(stock.getReserved() - item.getQuantity());
      stock.setAvailable(stock.getAvailable() + item.getQuantity());
    }
    reservation.setStatus(Reservation.Status.RELEASED);
    reservation.setUpdatedAt(Instant.now());
    outboxWriter.enqueue(
        Topics.INVENTORY_EVENTS,
        "inventory",
        EventEnvelope.of(
            EventTypes.INVENTORY_RELEASED,
            payload.orderId().toString(),
            envelope.correlationId(),
            envelope.eventId(),
            codec.tree(new InventoryReleasedPayload(payload.orderId(), reservation.getId()))));
    log.info("Released inventory for order {}", payload.orderId());
  }

  private void fail(EventEnvelope envelope, UUID orderId, String reason) {
    outboxWriter.enqueue(
        Topics.INVENTORY_EVENTS,
        "inventory",
        EventEnvelope.of(
            EventTypes.INVENTORY_RESERVATION_FAILED,
            orderId.toString(),
            envelope.correlationId(),
            envelope.eventId(),
            codec.tree(new InventoryReservationFailedPayload(orderId, reason))));
    log.info("Inventory reservation failed for order {}: {}", orderId, reason);
  }
}
