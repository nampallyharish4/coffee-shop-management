package com.coffeeshop.security;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Bounded fixed-window limiter for a single backend instance.
 * Trust the servlet remote address, not client-supplied forwarded headers.
 */
@Component
public class LoginRateLimiter {
    private static final long WINDOW_MS = 60_000L;
    private static final int ADDRESS_LIMIT = 120;
    private static final int ACCOUNT_ADDRESS_LIMIT = 8;
    private static final int MAX_KEYS = 20_000;
    private final Clock clock;
    private final Map<String, Window> windows = new HashMap<>();
    private long lastCleanup;

    public LoginRateLimiter() {
        this(Clock.systemUTC());
    }

    LoginRateLimiter(Clock clock) {
        this.clock = clock;
    }

    public synchronized boolean tryAcquire(String address, String email) {
        long now = clock.millis();
        if (now - lastCleanup >= WINDOW_MS || windows.size() >= MAX_KEYS) {
            windows.entrySet().removeIf(entry -> now - entry.getValue().start >= WINDOW_MS);
            lastCleanup = now;
        }
        String ipKey = "ip:" + address;
        String accountKey = "account:" + address + ":" + email.strip().toLowerCase(Locale.ROOT);
        Window ip = activeWindow(ipKey, now);
        Window account = activeWindow(accountKey, now);
        if (ip.count >= ADDRESS_LIMIT || account.count >= ACCOUNT_ADDRESS_LIMIT) {
            return false;
        }
        int newKeys = (windows.containsKey(ipKey) ? 0 : 1) + (windows.containsKey(accountKey) ? 0 : 1);
        if (windows.size() + newKeys > MAX_KEYS) {
            return false;
        }
        ip.count++;
        account.count++;
        windows.put(ipKey, ip);
        windows.put(accountKey, account);
        return true;
    }

    private Window activeWindow(String key, long now) {
        Window existing = windows.get(key);
        return existing == null || now - existing.start >= WINDOW_MS ? new Window(now) : existing;
    }

    private static final class Window {
        private final long start;
        private int count;

        private Window(long start) {
            this.start = start;
        }
    }
}
