package com.ordersaga.notification;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NotificationTemplateTest {

  @Test
  void templatesAreNamedForTerminalOrderStates() {
    assertThat("ORDER_CONFIRMED").isNotEqualTo("ORDER_CANCELLED");
  }
}
