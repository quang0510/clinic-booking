package com.clinic.booking.security;

import com.clinic.booking.exception.BusinessException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Giới hạn tần suất theo cửa sổ trượt (Sliding Window) cho các endpoint xác thực (NFR-07).
 */
@Component
public class AuthRateLimiter {

    private final Clock clock;
    private final boolean enabled;
    private final int loginMaxRequests;
    private final long loginWindowMillis;
    private final int authMaxRequests;
    private final long authWindowMillis;

    private final Map<String, Deque<Long>> buckets = new ConcurrentHashMap<>();

    @Autowired
    public AuthRateLimiter(
            Clock clinicClock,
            @Value("${app.security.rate-limit.enabled:true}") boolean enabled,
            @Value("${app.security.rate-limit.login-max-requests:30}") int loginMaxRequests,
            @Value("${app.security.rate-limit.login-window-seconds:60}") long loginWindowSeconds,
            @Value("${app.security.rate-limit.auth-max-requests:20}") int authMaxRequests,
            @Value("${app.security.rate-limit.auth-window-seconds:60}") long authWindowSeconds
    ) {
        this.clock = clinicClock;
        this.enabled = enabled;
        this.loginMaxRequests = Math.max(1, loginMaxRequests);
        this.loginWindowMillis = Math.max(1L, loginWindowSeconds) * 1000L;
        this.authMaxRequests = Math.max(1, authMaxRequests);
        this.authWindowMillis = Math.max(1L, authWindowSeconds) * 1000L;
    }

    public void checkLoginLimit(String clientKey) {
        checkLimit("login:" + normalizeKey(clientKey), loginMaxRequests, loginWindowMillis);
    }

    public void checkAuthActionLimit(String action, String clientKey) {
        checkLimit(action + ":" + normalizeKey(clientKey), authMaxRequests, authWindowMillis);
    }

    public void reset() {
        buckets.clear();
    }

    private void checkLimit(String bucketKey, int maxRequests, long windowMillis) {
        if (!enabled) {
            return;
        }
        long now = clock.millis();
        long cutoff = now - windowMillis;

        // Dọn dẹp định kỳ tránh phình bộ nhớ khi có nhiều IP
        if (buckets.size() > 10_000) {
            buckets.entrySet().removeIf(entry -> {
                Deque<Long> q = entry.getValue();
                synchronized (q) {
                    while (!q.isEmpty() && q.peekFirst() <= cutoff) {
                        q.pollFirst();
                    }
                    return q.isEmpty();
                }
            });
        }

        Deque<Long> timestamps = buckets.computeIfAbsent(bucketKey, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst() <= cutoff) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxRequests) {
                throw new BusinessException(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "RATE_LIMIT_EXCEEDED",
                        "Bạn đã gửi quá nhiều yêu cầu trong thời gian ngắn. Vui lòng thử lại sau ít phút."
                );
            }
            timestamps.addLast(now);
        }
    }

    private String normalizeKey(String key) {
        return (key == null || key.isBlank()) ? "unknown" : key.trim();
    }
}
