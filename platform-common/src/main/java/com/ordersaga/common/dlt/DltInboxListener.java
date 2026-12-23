package com.ordersaga.common.dlt;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(name = "platform.dlt.listener-enabled", havingValue = "true")
public class DltInboxListener {

  private static final Logger log = LoggerFactory.getLogger(DltInboxListener.class);

  private final DltMessageRepository repository;

  public DltInboxListener(DltMessageRepository repository, MeterRegistry meterRegistry) {
    this.repository = repository;
    Gauge.builder("dlt_unreplayed", repository, DltMessageRepository::countByReplayedAtIsNull)
        .description("Dead-letter messages waiting for inspection or replay")
        .register(meterRegistry);
  }

  @KafkaListener(
      topics = "#{'${platform.dlt.topics}'.split(',')}",
      groupId = "${spring.kafka.consumer.group-id}-dlt")
  @Transactional
  public void onDeadLetter(ConsumerRecord<String, String> record) {
    DltMessage message = new DltMessage();
    message.setId(UUID.randomUUID());
    message.setDltTopic(record.topic());
    message.setOriginalTopic(originalTopic(record));
    message.setMessageKey(record.key());
    message.setPayload(record.value() == null ? "" : record.value());
    message.setExceptionMessage(header(record, KafkaHeaders.DLT_EXCEPTION_MESSAGE));
    message.setReceivedAt(Instant.now());
    repository.save(message);
    log.warn(
        "Stored DLT message {} from {} originalTopic={}",
        message.getId(),
        record.topic(),
        message.getOriginalTopic());
  }

  private static String originalTopic(ConsumerRecord<String, String> record) {
    String header = header(record, KafkaHeaders.DLT_ORIGINAL_TOPIC);
    if (header != null && !header.isBlank()) {
      return header;
    }
    String topic = record.topic();
    return topic.endsWith(".DLT") ? topic.substring(0, topic.length() - 4) : topic;
  }

  private static String header(ConsumerRecord<String, String> record, String name) {
    Header header = record.headers().lastHeader(name);
    if (header == null || header.value() == null) {
      return null;
    }
    return new String(header.value(), StandardCharsets.UTF_8);
  }
}
