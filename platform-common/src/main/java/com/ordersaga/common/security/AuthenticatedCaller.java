package com.ordersaga.common.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
public class AuthenticatedCaller {

  private final PlatformSecurityProperties properties;

  public AuthenticatedCaller(PlatformSecurityProperties properties) {
    this.properties = properties;
  }

  public boolean securityEnabled() {
    return properties.isEnabled();
  }

  public boolean isAdmin(Authentication authentication) {
    if (!properties.isEnabled()) {
      return true;
    }
    return hasRole(authentication, "ROLE_admin");
  }

  public String username(Authentication authentication) {
    if (authentication instanceof JwtAuthenticationToken jwtAuthentication) {
      Jwt jwt = jwtAuthentication.getToken();
      String preferred = jwt.getClaimAsString("preferred_username");
      if (preferred != null && !preferred.isBlank()) {
        return preferred;
      }
    }
    if (authentication == null || authentication.getName() == null) {
      return null;
    }
    return authentication.getName();
  }

  private static boolean hasRole(Authentication authentication, String role) {
    if (authentication == null) {
      return false;
    }
    for (GrantedAuthority authority : authentication.getAuthorities()) {
      if (role.equals(authority.getAuthority())) {
        return true;
      }
    }
    return false;
  }
}
