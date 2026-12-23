package com.ordersaga.common.inbox;

import com.ordersaga.common.event.EventEnvelope;
import java.sql.Timestamp;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class IdempotentEventProcessor {

  private static final Logger log = LoggerFactory.getLogger(IdempotentEventProcessor.class);

  private final JdbcTemplate jdbcTemplate;

  public IdempotentEventProcessor(JdbcTemplate jdbcTemplate) {
    this.jdbcTemplate = jdbcTemplate;
  }

  @Transactional
  public boolean processOnce(EventEnvelope envelope, Runnable work) {
    int inserted =
        jdbcTemplate.update(
            """
                        INSERT INTO processed_events (event_id, event_type, processed_at)
                        VALUES (?, ?, ?)
                        ON CONFLICT (event_id) DO NOTHING
                        """,
            envelope.eventId(),
            envelope.eventType(),
            Timestamp.from(Instant.now()));
    if (inserted == 0) {
      log.info("Skipping duplicate event {} type {}", envelope.eventId(), envelope.eventType());
      return false;
    }
    work.run();
    return true;
  }
}
