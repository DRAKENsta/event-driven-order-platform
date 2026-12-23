package com.ordersaga.notification.api;

import com.ordersaga.notification.domain.Notification;
import com.ordersaga.notification.domain.NotificationRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
@Tag(name = "Notifications")
public class NotificationController {

  private final NotificationRepository repository;

  public NotificationController(NotificationRepository repository) {
    this.repository = repository;
  }

  @GetMapping
  @Operation(summary = "List notifications, optionally filtered by order id")
  public List<NotificationView> list(@RequestParam(required = false) UUID orderId) {
    List<Notification> notifications =
        orderId == null
            ? repository.findAll()
            : repository.findByOrderIdOrderByCreatedAtAsc(orderId);
    return notifications.stream().map(NotificationView::from).toList();
  }

  public record NotificationView(
      UUID id,
      UUID orderId,
      String customerId,
      String channel,
      String template,
      String body,
      Instant createdAt) {
    static NotificationView from(Notification notification) {
      return new NotificationView(
          notification.getId(),
          notification.getOrderId(),
          notification.getCustomerId(),
          notification.getChannel(),
          notification.getTemplate(),
          notification.getBody(),
          notification.getCreatedAt());
    }
  }
}
