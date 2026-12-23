package com.ordersaga.payment;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication(scanBasePackages = {"com.ordersaga.payment", "com.ordersaga.common"})
@EntityScan(basePackages = {"com.ordersaga.payment", "com.ordersaga.common"})
@EnableJpaRepositories(basePackages = {"com.ordersaga.payment", "com.ordersaga.common"})
@ConfigurationPropertiesScan
public class PaymentServiceApplication {

  public static void main(String[] args) {
    SpringApplication.run(PaymentServiceApplication.class, args);
  }
}
