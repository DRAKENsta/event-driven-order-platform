package com.ordersaga.common.dlt;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/admin/dlt")
@ConditionalOnProperty(name = "platform.dlt.listener-enabled", havingValue = "true")
public class DltAdminController {

  private final DltMessageRepository repository;
  private final KafkaTemplate<String, String> kafkaTemplate;

  public DltAdminController(
      DltMessageRepository repository, KafkaTemplate<String, String> kafkaTemplate) {
    this.repository = repository;
    this.kafkaTemplate = kafkaTemplate;
  }

  @GetMapping
  @PreAuthorize("hasRole('admin')")
  public List<DltMessageView> list() {
    return repository.findAllByOrderByReceivedAtDesc().stream().map(DltMessageView::from).toList();
  }

  @PostMapping("/{id}/replay")
  @ResponseStatus(HttpStatus.ACCEPTED)
  @PreAuthorize("hasRole('admin')")
  @Transactional
  public DltMessageView replay(@PathVariable UUID id) {
    DltMessage message =
        repository
            .findById(id)
            .orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "DLT message not found"));
    if (message.getReplayedAt() != null) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "DLT message already replayed");
    }
    try {
      kafkaTemplate
          .send(message.getOriginalTopic(), message.getMessageKey(), message.getPayload())
          .get(5, TimeUnit.SECONDS);
    } catch (Exception ex) {
      throw new ResponseStatusException(
          HttpStatus.BAD_GATEWAY, "Failed to republish DLT message", ex);
    }
    message.setReplayedAt(Instant.now());
    return DltMessageView.from(message);
  }

  public record DltMessageView(
      UUID id,
      String originalTopic,
      String dltTopic,
      String messageKey,
      String payload,
      String exceptionMessage,
      Instant receivedAt,
      Instant replayedAt) {

    static DltMessageView from(DltMessage message) {
      return new DltMessageView(
          message.getId(),
          message.getOriginalTopic(),
          message.getDltTopic(),
          message.getMessageKey(),
          message.getPayload(),
          message.getExceptionMessage(),
          message.getReceivedAt(),
          message.getReplayedAt());
    }
  }
}
