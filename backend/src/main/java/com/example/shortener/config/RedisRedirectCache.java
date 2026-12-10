package com.example.shortener.config;

import com.example.shortener.service.RedirectCache;
import com.example.shortener.service.RedirectCacheUnavailableException;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

@Component
@ConditionalOnProperty(name = "app.cache.enabled", havingValue = "true")
public class RedisRedirectCache implements RedirectCache {

    private static final Logger logger = LoggerFactory.getLogger(RedisRedirectCache.class);
    private static final String KEY_PREFIX = "linkpulse:redirect:";

    private final StringRedisTemplate redis;
    private final Duration maximumTtl;
    private final MeterRegistry metrics;

    public RedisRedirectCache(
            StringRedisTemplate redis,
            MeterRegistry metrics,
            @Value("${app.cache.ttl:PT5M}") Duration maximumTtl) {
        this.redis = redis;
        this.metrics = metrics;
        this.maximumTtl = maximumTtl;
    }

    @Override
    public Optional<String> get(String code) {
        try {
            return Optional.ofNullable(redis.opsForValue().get(key(code)));
        } catch (DataAccessException exception) {
            recordCacheError(exception);
            return Optional.empty();
        }
    }

    @Override
    public void put(String code, String originalUrl, Instant expiresAt) {
        Duration ttl = maximumTtl;
        if (expiresAt != null) {
            Duration remaining = Duration.between(Instant.now(), expiresAt);
            if (remaining.isNegative() || remaining.isZero()) {
                return;
            }
            if (remaining.compareTo(ttl) < 0) {
                ttl = remaining;
            }
        }
        try {
            redis.opsForValue().set(key(code), originalUrl, ttl);
        } catch (DataAccessException exception) {
            recordCacheError(exception);
        }
    }

    @Override
    public void evict(String code) {
        try {
            redis.delete(key(code));
        } catch (DataAccessException exception) {
            recordCacheError(exception);
            throw new RedirectCacheUnavailableException(exception);
        }
    }

    private String key(String code) {
        return KEY_PREFIX + code;
    }

    private void recordCacheError(DataAccessException exception) {
        metrics.counter("linkpulse.cache.errors").increment();
        logger.warn("Redirect cache operation failed; continuing with PostgreSQL", exception);
    }
}
