package com.ruoyi.framework.web.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Cache only the business ID and revocation version. Permissions are resolved on each request. */
public interface SessionStore {
    record Ticket(String id, String version, long expiresAt) {}
    void put(String key, Ticket ticket);
    Ticket touch(String key);
    void delete(String key);
    Duration IDLE = Duration.ofMinutes(30);

    @Component
    @ConditionalOnProperty(name = "token.store", havingValue = "local", matchIfMissing = true)
    class Local implements SessionStore {
        private record Entry(Ticket ticket, Instant idleUntil) {
            boolean expired(Instant now) {
                return !idleUntil.isAfter(now) || ticket.expiresAt() <= now.toEpochMilli();
            }
        }
        private final ConcurrentHashMap<String, Entry> sessions = new ConcurrentHashMap<>();

        @Override
        public synchronized void put(String key, Ticket ticket) {
            var now = Instant.now();
            if (sessions.size() >= 1000) sessions.values().removeIf(item -> item.expired(now));
            if (sessions.size() >= 10000) throw new IllegalStateException("在线会话数已满");
            sessions.put(key, new Entry(ticket, now.plus(IDLE)));
        }

        @Override
        public Ticket touch(String key) {
            var now = Instant.now();
            var item = sessions.computeIfPresent(key, (k, entry) ->
                    entry.expired(now) ? null : new Entry(entry.ticket(), now.plus(IDLE)));
            return item == null ? null : item.ticket();
        }

        @Override
        public void delete(String key) {
            sessions.remove(key);
        }
    }

    @Component
    @ConditionalOnProperty(name = "token.store", havingValue = "redis")
    class Redis implements SessionStore {
        private static final org.springframework.data.redis.core.script.DefaultRedisScript<String> TOUCH =
                new org.springframework.data.redis.core.script.DefaultRedisScript<>(
                        "local v=redis.call('get',KEYS[1]); if v then redis.call('expire',KEYS[1],ARGV[1]) end; return v",
                        String.class);
        private final StringRedisTemplate redis;
        private final ObjectMapper mapper;
        public Redis(StringRedisTemplate redis, ObjectMapper mapper) {
            this.redis = redis;
            this.mapper = mapper;
        }

        @Override
        public void put(String key, Ticket ticket) {
            try {
                redis.opsForValue().set(key, mapper.writeValueAsString(ticket), IDLE);
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("写入会话失败", e);
            }
        }

        @Override
        public Ticket touch(String key) {
            String value = redis.execute(TOUCH, java.util.List.of(key), Long.toString(IDLE.toSeconds()));
            if (value == null) return null;
            try {
                var ticket = mapper.readValue(value, Ticket.class);
                if (ticket.expiresAt() > System.currentTimeMillis()) return ticket;
            } catch (JsonProcessingException ignored) {
                // An invalid cached identity must never become an authenticated principal.
            }
            delete(key);
            return null;
        }

        @Override
        public void delete(String key) {
            redis.delete(key);
        }
    }
}
