package com.ordersaga.common.kafka;

import com.ordersaga.common.event.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;

@Configuration
@ConditionalOnProperty(name = "platform.kafka.enabled", havingValue = "true", matchIfMissing = true)
public class KafkaTopicConfiguration {

  @Bean
  KafkaAdmin.NewTopics platformTopics() {
    return new KafkaAdmin.NewTopics(
        topic(Topics.ORDER_EVENTS),
        topic(Topics.ORDER_EVENTS_DLT),
        topic(Topics.INVENTORY_COMMANDS),
        topic(Topics.INVENTORY_COMMANDS_DLT),
        topic(Topics.INVENTORY_EVENTS),
        topic(Topics.INVENTORY_EVENTS_DLT),
        topic(Topics.PAYMENT_COMMANDS),
        topic(Topics.PAYMENT_COMMANDS_DLT),
        topic(Topics.PAYMENT_EVENTS),
        topic(Topics.PAYMENT_EVENTS_DLT));
  }

  private static NewTopic topic(String name) {
    return TopicBuilder.name(name).partitions(3).replicas(1).build();
  }
}
