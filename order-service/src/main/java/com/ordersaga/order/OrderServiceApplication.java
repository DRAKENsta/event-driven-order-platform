package com.ordersaga.order;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication(scanBasePackages = {"com.ordersaga.order", "com.ordersaga.common"})
@EntityScan(basePackages = {"com.ordersaga.order", "com.ordersaga.common"})
@EnableJpaRepositories(basePackages = {"com.ordersaga.order", "com.ordersaga.common"})
public class OrderServiceApplication {

  public static void main(String[] args) {
    SpringApplication.run(OrderServiceApplication.class, args);
  }
}
