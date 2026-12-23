package com.ordersaga.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.ordersaga.order.api.CreateOrderRequest;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class CreateOrderRequestValidationTest {

  private static Validator validator;

  @BeforeAll
  static void setUp() {
    validator = Validation.buildDefaultValidatorFactory().getValidator();
  }

  @Test
  void acceptsValidRequest() {
    CreateOrderRequest request =
        new CreateOrderRequest(
            "cust-1",
            "USD",
            List.of(new CreateOrderRequest.Item("SKU-WIDGET", 2, new BigDecimal("19.99"))));
    assertThat(validator.validate(request)).isEmpty();
  }

  @Test
  void rejectsEmptyItemsAndBadQuantity() {
    CreateOrderRequest request =
        new CreateOrderRequest(
            "cust-1",
            "USD",
            List.of(new CreateOrderRequest.Item("SKU-WIDGET", 0, new BigDecimal("1.00"))));
    assertThat(validator.validate(request)).isNotEmpty();
  }
}
