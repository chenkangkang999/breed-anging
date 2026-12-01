package com.neuedu.eldercare;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class LoginRateLimiter {
  private final int maxFailures;
  private final int windowSeconds;
  private final int maxAddresses;
  private final Clock clock;
  private final Map<String, Window> attempts = new HashMap<>();

  @Autowired
  LoginRateLimiter(@Value("${eldercare.auth.login.max-failures:8}") int maxFailures,
                   @Value("${eldercare.auth.login.window-seconds:900}") int windowSeconds,
                   @Value("${eldercare.auth.login.max-addresses:4096}") int maxAddresses) {
    this(maxFailures, windowSeconds, maxAddresses, Clock.systemUTC());
  }

  LoginRateLimiter(int maxFailures, int windowSeconds, int maxAddresses, Clock clock) {
    if (maxFailures < 1 || windowSeconds < 1 || maxAddresses < 1) {
      throw new IllegalArgumentException("Login rate-limit settings must be positive.");
    }
    this.maxFailures = maxFailures;
    this.windowSeconds = windowSeconds;
    this.maxAddresses = maxAddresses;
    this.clock = clock;
  }

  <T> T authenticate(String address, Supplier<T> verify) {
    Window window = reserve(address);
    boolean failed = false;
    try {
      return verify.get();
    } catch (ApiException e) {
      failed = e.status == 401 || e.status == 403;
      throw e;
    } finally {
      complete(address, window, failed);
    }
  }

  private synchronized Window reserve(String address) {
    Instant now = clock.instant();
    attempts.values().removeIf(window -> window.inFlight == 0 && !now.isBefore(window.expiresAt));
    Window window = attempts.get(address);
    if (window == null) {
      // Do not evict an unexpired block to make room for an unrecognized peer.
      if (attempts.size() >= maxAddresses) throw throttled();
      window = new Window(now.plusSeconds(windowSeconds));
      attempts.put(address, window);
    }
    // Reserve work before running BCrypt, without holding the lock during verification.
    if ((long) window.failures + window.inFlight >= maxFailures) throw throttled();
    window.inFlight++;
    return window;
  }

  private synchronized void complete(String address, Window window, boolean failed) {
    window.inFlight--;
    if (failed) window.failures++;
    if (window.inFlight == 0 && (window.failures == 0 || !clock.instant().isBefore(window.expiresAt))) {
      attempts.remove(address, window);
    }
  }

  private static ApiException throttled() {
    return new ApiException(429, "登录尝试过多，请稍后再试");
  }

  private static class Window {
    private final Instant expiresAt;
    private int failures;
    private int inFlight;

    private Window(Instant expiresAt) {
      this.expiresAt = expiresAt;
    }
  }
}
