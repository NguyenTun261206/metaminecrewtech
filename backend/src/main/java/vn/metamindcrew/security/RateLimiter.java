package vn.metamindcrew.security;

import vn.metamindcrew.http.ApiException;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Giới hạn số lần gọi theo khóa (IP, tài khoản) trong một cửa sổ thời gian. */
public class RateLimiter {
    private final int max;
    private final long windowMs;
    private final Map<String, Deque<Long>> hits = new ConcurrentHashMap<>();

    public RateLimiter(int max, long windowMs) {
        this.max = max;
        this.windowMs = windowMs;
    }

    public void check(String key, String message) {
        long now = System.currentTimeMillis();
        Deque<Long> q = hits.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && now - q.peekFirst() > windowMs) q.pollFirst();
            if (q.size() >= max) throw new ApiException(429, message);
            q.addLast(now);
        }
        if (hits.size() > 10_000) hits.clear();
    }

    /** Số lượt còn lại trong cửa sổ hiện tại (không tính thêm lượt). */
    public int remaining(String key) {
        Deque<Long> q = hits.get(key);
        if (q == null) return max;
        long now = System.currentTimeMillis();
        synchronized (q) {
            while (!q.isEmpty() && now - q.peekFirst() > windowMs) q.pollFirst();
            return Math.max(0, max - q.size());
        }
    }
}
