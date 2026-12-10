package com.example.shortener.analytics;

import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.common.KafkaException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "app.analytics.kafka-enabled", havingValue = "true")
public class KafkaClickEventPublisher implements ClickEventPublisher {

    private static final Logger logger = LoggerFactory.getLogger(KafkaClickEventPublisher.class);

    private final KafkaTemplate<String, ClickEvent> kafkaTemplate;
    private final MeterRegistry metrics;
    private final String topic;

    public KafkaClickEventPublisher(
            KafkaTemplate<String, ClickEvent> kafkaTemplate,
            MeterRegistry metrics,
            @Value("${app.analytics.topic}") String topic) {
        this.kafkaTemplate = kafkaTemplate;
        this.metrics = metrics;
        this.topic = topic;
    }

    @Override
    public void publish(String code, String referrerHost) {
        ClickEvent event = new ClickEvent(UUID.randomUUID().toString(), code, Instant.now(), referrerHost);
        try {
            kafkaTemplate.send(topic, code, event).whenComplete((result, failure) -> {
                if (failure != null) {
                    recordFailure(code, failure);
                } else {
                    metrics.counter("linkpulse.analytics.events.published").increment();
                }
            });
        } catch (KafkaException exception) {
            recordFailure(code, exception);
        }
    }

    private void recordFailure(String code, Throwable failure) {
        metrics.counter("linkpulse.analytics.events.failed").increment();
        logger.warn("Could not publish click event for code {}", code, failure);
    }
}
