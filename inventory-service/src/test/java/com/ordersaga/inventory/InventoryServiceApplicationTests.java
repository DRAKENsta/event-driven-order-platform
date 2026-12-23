package com.ordersaga.inventory;

import org.junit.jupiter.api.Test;

class InventoryServiceApplicationTests {

  @Test
  void skuConstantsAreStable() {
    org.assertj.core.api.Assertions.assertThat(com.ordersaga.common.event.DemoSkus.WIDGET)
        .isEqualTo("SKU-WIDGET");
  }
}
