package com.ordersaga.common.security;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "platform.security")
public class PlatformSecurityProperties {

  private boolean enabled = true;
  private String hmacSecret = "";
  private List<String> corsOrigins = new ArrayList<>(List.of("http://localhost:4200"));

  public boolean isEnabled() {
    return enabled;
  }

  public void setEnabled(boolean enabled) {
    this.enabled = enabled;
  }

  public String getHmacSecret() {
    return hmacSecret;
  }

  public void setHmacSecret(String hmacSecret) {
    this.hmacSecret = hmacSecret;
  }

  public List<String> getCorsOrigins() {
    return corsOrigins;
  }

  public void setCorsOrigins(List<String> corsOrigins) {
    this.corsOrigins = corsOrigins;
  }
}
