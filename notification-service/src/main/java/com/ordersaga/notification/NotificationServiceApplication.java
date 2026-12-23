package com.ordersaga.notification;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication(scanBasePackages = {"com.ordersaga.notification", "com.ordersaga.common"})
@EntityScan(basePackages = {"com.ordersaga.notification", "com.ordersaga.common"})
@EnableJpaRepositories(basePackages = {"com.ordersaga.notification", "com.ordersaga.common"})
public class NotificationServiceApplication {

  public static void main(String[] args) {
    SpringApplication.run(NotificationServiceApplication.class, args);
  }
}
