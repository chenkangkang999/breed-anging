package com.neuedu.eldercare;

import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class DemoAccounts {
  private static final String ADMIN_PASSWORD = "Admin@123";
  private static final String CARE_PASSWORD = "Care@123";
  private final boolean enabled;

  DemoAccounts(@Value("${eldercare.auth.demo-enabled:true}") boolean enabled) {
    this.enabled = enabled;
  }

  boolean blocksPassword(String password) {
    return !enabled && (ADMIN_PASSWORD.equals(password) || CARE_PASSWORD.equals(password));
  }

  Map<String, Object> configuration() {
    Map<String, ?> accounts = enabled ? Map.of(
        "ADMIN", Map.of("username", "admin", "password", ADMIN_PASSWORD),
        "CARE", Map.of("username", "care", "password", CARE_PASSWORD)) : Map.of();
    return Map.of("enabled", enabled, "accounts", accounts);
  }
}
