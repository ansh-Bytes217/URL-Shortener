package com.example.shortener.analytics;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;

@Component
@ConditionalOnProperty(name = "app.analytics.kafka-enabled", havingValue = "true")
public class ClickAnalyticsConsumer {

    private final JdbcTemplate jdbcTemplate;

    public ClickAnalyticsConsumer(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @KafkaListener(topics = "${app.analytics.topic}")
    public void consume(ClickEvent event) {
        jdbcTemplate.update("""
                        INSERT INTO click_events (event_id, code, clicked_at, referrer_host)
                        VALUES (?, ?, ?, ?)
                        ON CONFLICT (event_id) DO NOTHING
                        """,
                event.eventId(), event.code(), Timestamp.from(event.clickedAt()), event.referrerHost());
    }
}
