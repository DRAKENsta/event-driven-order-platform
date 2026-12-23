package com.ordersaga.inventory;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication(scanBasePackages = {"com.ordersaga.inventory", "com.ordersaga.common"})
@EntityScan(basePackages = {"com.ordersaga.inventory", "com.ordersaga.common"})
@EnableJpaRepositories(basePackages = {"com.ordersaga.inventory", "com.ordersaga.common"})
public class InventoryServiceApplication {

  public static void main(String[] args) {
    SpringApplication.run(InventoryServiceApplication.class, args);
  }
}
