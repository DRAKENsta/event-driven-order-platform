package com.ordersaga.notification.api;

import com.ordersaga.common.security.AuthenticatedCaller;
import com.ordersaga.notification.domain.Notification;
import com.ordersaga.notification.domain.NotificationRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
@Tag(name = "Notifications")
public class NotificationController {

  private final NotificationRepository repository;
  private final AuthenticatedCaller caller;

  public NotificationController(NotificationRepository repository, AuthenticatedCaller caller) {
    this.repository = repository;
    this.caller = caller;
  }

  @GetMapping
  @PreAuthorize("hasAnyRole('customer','admin')")
  @Operation(summary = "List notifications, optionally filtered by order id")
  public List<NotificationView> list(
      @RequestParam(required = false) UUID orderId, Authentication authentication) {
    List<Notification> notifications;
    if (!caller.securityEnabled() || caller.isAdmin(authentication)) {
      notifications =
          orderId == null
              ? repository.findAll()
              : repository.findByOrderIdOrderByCreatedAtAsc(orderId);
    } else {
      String customerId = caller.username(authentication);
      notifications =
          orderId == null
              ? repository.findByCustomerIdOrderByCreatedAtDesc(customerId)
              : repository.findByCustomerIdAndOrderIdOrderByCreatedAtAsc(customerId, orderId);
    }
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
