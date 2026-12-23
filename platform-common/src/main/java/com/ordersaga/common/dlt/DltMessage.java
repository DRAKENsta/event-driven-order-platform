package com.ordersaga.common.dlt;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "dlt_messages")
public class DltMessage {

  @Id private UUID id;

  @Column(name = "original_topic", nullable = false, length = 128)
  private String originalTopic;

  @Column(name = "dlt_topic", nullable = false, length = 128)
  private String dltTopic;

  @Column(name = "message_key", length = 128)
  private String messageKey;

  @Column(nullable = false, columnDefinition = "TEXT")
  private String payload;

  @Column(name = "exception_message", columnDefinition = "TEXT")
  private String exceptionMessage;

  @Column(name = "received_at", nullable = false)
  private Instant receivedAt;

  @Column(name = "replayed_at")
  private Instant replayedAt;

  public UUID getId() {
    return id;
  }

  public void setId(UUID id) {
    this.id = id;
  }

  public String getOriginalTopic() {
    return originalTopic;
  }

  public void setOriginalTopic(String originalTopic) {
    this.originalTopic = originalTopic;
  }

  public String getDltTopic() {
    return dltTopic;
  }

  public void setDltTopic(String dltTopic) {
    this.dltTopic = dltTopic;
  }

  public String getMessageKey() {
    return messageKey;
  }

  public void setMessageKey(String messageKey) {
    this.messageKey = messageKey;
  }

  public String getPayload() {
    return payload;
  }

  public void setPayload(String payload) {
    this.payload = payload;
  }

  public String getExceptionMessage() {
    return exceptionMessage;
  }

  public void setExceptionMessage(String exceptionMessage) {
    this.exceptionMessage = exceptionMessage;
  }

  public Instant getReceivedAt() {
    return receivedAt;
  }

  public void setReceivedAt(Instant receivedAt) {
    this.receivedAt = receivedAt;
  }

  public Instant getReplayedAt() {
    return replayedAt;
  }

  public void setReplayedAt(Instant replayedAt) {
    this.replayedAt = replayedAt;
  }
}
