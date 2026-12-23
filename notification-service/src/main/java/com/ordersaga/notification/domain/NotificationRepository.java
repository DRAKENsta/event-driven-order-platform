package com.ordersaga.notification.domain;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

  List<Notification> findByOrderIdOrderByCreatedAtAsc(UUID orderId);

  boolean existsByOrderIdAndTemplate(UUID orderId, String template);
}
