package com.ordersaga.common.dlt;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DltMessageRepository extends JpaRepository<DltMessage, UUID> {

  List<DltMessage> findAllByOrderByReceivedAtDesc();

  long countByReplayedAtIsNull();
}
