package com.ordersaga.common.outbox;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(
    name = "platform.outbox.enabled",
    havingValue = "true",
    matchIfMissing = true)
public class OutboxRelay {

  private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

  private final OutboxEventRepository repository;
  private final KafkaTemplate<String, String> kafkaTemplate;
  private final int batchSize;

  public OutboxRelay(
      OutboxEventRepository repository,
      KafkaTemplate<String, String> kafkaTemplate,
      MeterRegistry meterRegistry,
      @Value("${platform.outbox.batch-size:200}") int batchSize) {
    this.repository = repository;
    this.kafkaTemplate = kafkaTemplate;
    this.batchSize = batchSize;
    Gauge.builder("outbox_pending", repository, OutboxEventRepository::countByPublishedAtIsNull)
        .description("Unpublished transactional outbox rows")
        .register(meterRegistry);
  }

  @Scheduled(fixedDelayString = "${platform.outbox.poll-interval-ms:50}")
  @Transactional
  public void publishBatch() {
    List<OutboxEvent> batch = repository.lockUnpublished(batchSize);
    if (batch.isEmpty()) {
      return;
    }

    List<CompletableFuture<SendResult<String, String>>> futures = new ArrayList<>(batch.size());
    for (OutboxEvent event : batch) {
      event.setPublishAttempts(event.getPublishAttempts() + 1);
      futures.add(
          kafkaTemplate.send(event.getTopic(), event.getPartitionKey(), event.getPayload()));
    }
    kafkaTemplate.flush();

    Instant publishedAt = Instant.now();
    for (int i = 0; i < batch.size(); i++) {
      OutboxEvent event = batch.get(i);
      try {
        futures.get(i).get(5, TimeUnit.SECONDS);
        event.setPublishedAt(publishedAt);
      } catch (Exception ex) {
        log.warn(
            "Outbox publish failed for event {} type {} attempt {}: {}",
            event.getId(),
            event.getEventType(),
            event.getPublishAttempts(),
            ex.getMessage());
      }
    }
  }
}
