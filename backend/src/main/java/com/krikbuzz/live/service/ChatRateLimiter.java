package com.krikbuzz.live.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe sliding window rate limiter for fan chat.
 * Official requirement: 5 messages per 10 seconds per user.
 */
@Component
public class ChatRateLimiter {

    private final int maxMessages;
    private final long windowMs;
    private final ConcurrentHashMap<Long, Deque<Long>> userTimestamps = new ConcurrentHashMap<>();

    public ChatRateLimiter(
            @Value("${krikbuzz.chat.rate-limit-max:5}") int maxMessages,
            @Value("${krikbuzz.chat.rate-limit-window-seconds:10}") long windowSeconds) {
        this.maxMessages = maxMessages;
        this.windowMs = windowSeconds * 1000L;
    }

    public boolean allowMessage(Long userId) {
        long now = System.currentTimeMillis();
        Deque<Long> queue = userTimestamps.computeIfAbsent(userId, k -> new ArrayDeque<>());
        synchronized (queue) {
            while (!queue.isEmpty() && now - queue.peekFirst() >= windowMs) {
                queue.pollFirst();
            }
            if (queue.size() >= maxMessages) {
                return false;
            }
            queue.addLast(now);
            return true;
        }
    }

    public void reset() {
        userTimestamps.clear();
    }
}
