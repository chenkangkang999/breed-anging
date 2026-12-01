package com.neuedu.eldercare;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LoginRateLimiterTest {
  @Test
  void limitsFailuresUntilTheWindowExpires() {
    var clock = new MutableClock();
    var limiter = new LoginRateLimiter(2, 30, 2, clock);
    failAuthentication(limiter, "peer-a", 401);
    assertEquals("ok", limiter.authenticate("peer-a", () -> "ok"));
    failAuthentication(limiter, "peer-a", 403);
    var blocked = assertThrows(ApiException.class, () -> limiter.authenticate("peer-a", () -> fail("Must not verify")));
    assertEquals(429, blocked.status);
    assertEquals("ok", limiter.authenticate("peer-b", () -> "ok"));

    clock.now = clock.now.plusSeconds(30);
    assertEquals("ok", limiter.authenticate("peer-a", () -> "ok"));
  }

  @Test
  void capsTrackedPeersWithoutDroppingUnexpiredLimits() {
    var clock = new MutableClock();
    var limiter = new LoginRateLimiter(1, 30, 1, clock);
    failAuthentication(limiter, "peer-a", 401);
    assertEquals(429, assertThrows(ApiException.class, () -> limiter.authenticate("peer-b", () -> "ok")).status);
    assertEquals(429, assertThrows(ApiException.class, () -> limiter.authenticate("peer-a", () -> "ok")).status);

    clock.now = clock.now.plusSeconds(30);
    assertEquals("ok", limiter.authenticate("peer-b", () -> "ok"));
  }

  @Test
  void reservesConcurrentWorkBeforeVerifyingCredentials() {
    var limiter = new LoginRateLimiter(1, 30, 2, new MutableClock());
    limiter.authenticate("peer-a", () -> {
      assertEquals(429, assertThrows(ApiException.class, () -> limiter.authenticate("peer-a", () -> "ok")).status);
      assertEquals("ok", limiter.authenticate("peer-b", () -> "ok"));
      return null;
    });
    assertEquals("ok", limiter.authenticate("peer-a", () -> "ok"));
  }

  private static void failAuthentication(LoginRateLimiter limiter, String peer, int status) {
    assertEquals(status, assertThrows(ApiException.class, () -> limiter.authenticate(peer, () -> {
      throw new ApiException(status, "Invalid credentials");
    })).status);
  }

  private static final class MutableClock extends Clock {
    private Instant now = Instant.parse("2026-01-01T00:00:00Z");

    @Override
    public Instant instant() {
      return now;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return Clock.fixed(now, zone);
    }
  }
}
