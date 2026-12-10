package com.example.shortener.analytics;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.analytics.kafka-enabled", havingValue = "false", matchIfMissing = true)
public class NoOpClickEventPublisher implements ClickEventPublisher {
    @Override
    public void publish(String code, String referrerHost) {
    }
}
