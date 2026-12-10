package com.example.shortener.service;

public interface CreateRateLimiter {
    void check(String clientAddress);
}
