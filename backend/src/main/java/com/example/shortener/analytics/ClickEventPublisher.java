package com.example.shortener.analytics;

public interface ClickEventPublisher {
    void publish(String code, String referrerHost);
}
