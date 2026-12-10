package com.example.shortener.config;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RedisRedirectCacheTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final MeterRegistry metrics = mock(MeterRegistry.class);
    private final RedisRedirectCache cache = new RedisRedirectCache(
            redis, metrics, Duration.ofMinutes(5));

    @Test
    void readsRedirectDestinationsFromRedis() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("linkpulse:redirect:abc")).thenReturn("https://example.com");

        assertEquals(Optional.of("https://example.com"), cache.get("abc"));
    }

    @Test
    void capsCacheLifetimeAtTheLinksExpiration() {
        when(redis.opsForValue()).thenReturn(values);
        Instant expiresAt = Instant.now().plusSeconds(30);

        cache.put("abc", "https://example.com", expiresAt);

        ArgumentCaptor<Duration> ttl = ArgumentCaptor.forClass(Duration.class);
        verify(values).set(eq("linkpulse:redirect:abc"), eq("https://example.com"), ttl.capture());
        assertTrue(ttl.getValue().compareTo(Duration.ofSeconds(30)) <= 0);
        assertTrue(ttl.getValue().isPositive());
    }

    @Test
    void fallsBackToDatabaseWhenRedisIsUnavailable() {
        Counter errorCounter = mock(Counter.class);
        when(metrics.counter("linkpulse.cache.errors")).thenReturn(errorCounter);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("linkpulse:redirect:abc")).thenThrow(new DataAccessResourceFailureException("offline"));

        assertEquals(Optional.empty(), cache.get("abc"));

        verify(errorCounter).increment();
    }

    @Test
    void reportsCacheInvalidationFailureSoDeleteCanRollBack() {
        Counter errorCounter = mock(Counter.class);
        when(metrics.counter("linkpulse.cache.errors")).thenReturn(errorCounter);
        when(redis.delete("linkpulse:redirect:abc"))
                .thenThrow(new DataAccessResourceFailureException("offline"));

        assertThrows(com.example.shortener.service.RedirectCacheUnavailableException.class,
                () -> cache.evict("abc"));

        verify(errorCounter).increment();
    }
}
