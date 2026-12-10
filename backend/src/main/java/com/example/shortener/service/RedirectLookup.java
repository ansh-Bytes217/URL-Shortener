package com.example.shortener.service;

public record RedirectLookup(String originalUrl, boolean cacheHit) {
}
