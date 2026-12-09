package com.coffeeshop.security;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LoginRateLimiterTest {
    @Test
    void limitsAccountAddressPairAndNormalizesEmailCase() {
        LoginRateLimiter limiter = new LoginRateLimiter();
        for (int i = 0; i < 8; i++) {
            assertTrue(limiter.tryAcquire("192.0.2.1", "User@example.com"));
        }
        assertFalse(limiter.tryAcquire("192.0.2.1", "user@example.com"));
        assertTrue(limiter.tryAcquire("192.0.2.2", "user@example.com"));
        assertTrue(limiter.tryAcquire("192.0.2.1", "other@example.com"));
    }

    @Test
    void limitsPasswordSprayingFromSameAddress() {
        LoginRateLimiter limiter = new LoginRateLimiter();
        for (int i = 0; i < 120; i++) {
            assertTrue(limiter.tryAcquire("192.0.2.1", "user" + i + "@example.com"));
        }
        assertFalse(limiter.tryAcquire("192.0.2.1", "new@example.com"));
    }

    @Test
    void permitsAttemptsAfterWindowExpires() {
        Clock clock = mock(Clock.class);
        when(clock.millis()).thenReturn(100_000L);
        LoginRateLimiter limiter = new LoginRateLimiter(clock);
        for (int i = 0; i < 8; i++) {
            assertTrue(limiter.tryAcquire("192.0.2.1", "user@example.com"));
        }
        assertFalse(limiter.tryAcquire("192.0.2.1", "user@example.com"));
        when(clock.millis()).thenReturn(160_000L);
        assertTrue(limiter.tryAcquire("192.0.2.1", "user@example.com"));
    }
}
