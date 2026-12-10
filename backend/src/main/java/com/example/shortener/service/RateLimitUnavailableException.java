package com.example.shortener.service;

public class RateLimitUnavailableException extends RuntimeException {
    public RateLimitUnavailableException(Throwable cause) {
        super("The rate limiter is temporarily unavailable", cause);
    }
}
