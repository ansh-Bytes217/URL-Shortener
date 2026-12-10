package com.example.shortener.repository;

import java.time.Instant;

public record RedirectProjection(String code, String originalUrl, Instant expiresAt) {
}
