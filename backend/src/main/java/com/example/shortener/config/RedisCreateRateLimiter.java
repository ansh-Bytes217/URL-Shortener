package com.example.shortener.config;

import com.example.shortener.service.CreateRateLimiter;
import com.example.shortener.service.RateLimitExceededException;
import com.example.shortener.service.RateLimitUnavailableException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "app.rate-limit.enabled", havingValue = "true")
public class RedisCreateRateLimiter implements CreateRateLimiter {

    private static final long WINDOW_MILLIS = 60_000L;
    private static final DefaultRedisScript<Long> SCRIPT = new DefaultRedisScript<>("""
            local now = tonumber(ARGV[1])
            local window = tonumber(ARGV[2])
            local limit = tonumber(ARGV[3])
            redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', now - window)
            local count = redis.call('ZCARD', KEYS[1])
            if count >= limit then
              local oldest = redis.call('ZRANGE', KEYS[1], 0, 0, 'WITHSCORES')
              return math.max(1, math.ceil((tonumber(oldest[2]) + window - now) / 1000))
            end
            redis.call('ZADD', KEYS[1], now, ARGV[4])
            redis.call('PEXPIRE', KEYS[1], window)
            return 0
            """, Long.class);

    private final StringRedisTemplate redis;
    private final int createLimit;

    public RedisCreateRateLimiter(
            StringRedisTemplate redis,
            @Value("${app.rate-limit.creates-per-minute:30}") int createLimit) {
        this.redis = redis;
        this.createLimit = createLimit;
    }

    @Override
    public void check(String clientAddress) {
        String key = "linkpulse:rate:create:" + hash(clientAddress);
        Long retryAfter;
        try {
            retryAfter = redis.execute(SCRIPT, List.of(key),
                    Long.toString(Instant.now().toEpochMilli()),
                    Long.toString(WINDOW_MILLIS),
                    Integer.toString(createLimit),
                    UUID.randomUUID().toString());
        } catch (DataAccessException exception) {
            throw new RateLimitUnavailableException(exception);
        }

        if (retryAfter == null) {
            throw new RateLimitUnavailableException(new IllegalStateException("Rate limiter returned no result"));
        }
        if (retryAfter > 0) {
            throw new RateLimitExceededException(retryAfter);
        }
    }

    private String hash(String address) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(address.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
