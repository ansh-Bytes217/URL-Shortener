package com.example.shortener.config;

import com.example.shortener.service.CreateRateLimiter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.rate-limit.enabled", havingValue = "false", matchIfMissing = true)
public class NoOpCreateRateLimiter implements CreateRateLimiter {
    @Override
    public void check(String clientAddress) {
    }
}
