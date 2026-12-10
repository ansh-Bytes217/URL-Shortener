package com.example.shortener.config;

import com.example.shortener.service.RedirectCache;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

@Component
@ConditionalOnProperty(name = "app.cache.enabled", havingValue = "false", matchIfMissing = true)
public class NoOpRedirectCache implements RedirectCache {
    @Override
    public Optional<String> get(String code) {
        return Optional.empty();
    }

    @Override
    public void put(String code, String originalUrl, Instant expiresAt) {
    }

    @Override
    public void evict(String code) {
    }
}
