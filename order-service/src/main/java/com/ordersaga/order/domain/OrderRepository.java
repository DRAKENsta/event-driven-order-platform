package com.ordersaga.order.domain;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderRepository extends JpaRepository<CustomerOrder, UUID> {

  Page<CustomerOrder> findByStatus(OrderStatus status, Pageable pageable);

  Page<CustomerOrder> findByCustomerId(String customerId, Pageable pageable);

  Page<CustomerOrder> findByCustomerIdAndStatus(
      String customerId, OrderStatus status, Pageable pageable);
}
