package com.example.shortener.service;

import java.time.Instant;
import java.util.Optional;

public interface RedirectCache {
    Optional<String> get(String code);

    void put(String code, String originalUrl, Instant expiresAt);

    void evict(String code);
}
