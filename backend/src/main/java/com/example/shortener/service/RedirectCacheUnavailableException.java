package com.example.shortener.service;

public class RedirectCacheUnavailableException extends RuntimeException {
    public RedirectCacheUnavailableException(Throwable cause) {
        super("Could not invalidate the redirect cache", cause);
    }
}
