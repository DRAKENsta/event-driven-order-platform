package com.ordersaga.inventory.domain;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InventoryItemRepository extends JpaRepository<InventoryItem, String> {

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select i from InventoryItem i where i.sku = :sku")
  Optional<InventoryItem> lockBySku(@Param("sku") String sku);
}
