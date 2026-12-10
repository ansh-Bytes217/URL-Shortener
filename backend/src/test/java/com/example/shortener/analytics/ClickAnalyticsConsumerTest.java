package com.example.shortener.analytics;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class ClickAnalyticsConsumerTest {

    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
    private final ClickAnalyticsConsumer consumer = new ClickAnalyticsConsumer(jdbcTemplate);

    @Test
    void persistsEventsUsingAnIdempotentInsert() {
        Instant clickedAt = Instant.parse("2026-12-10T00:00:00Z");
        consumer.consume(new ClickEvent("event-1", "abc", clickedAt, null));

        verify(jdbcTemplate).update(
                contains("ON CONFLICT (event_id) DO NOTHING"),
                eq("event-1"),
                eq("abc"),
                eq(java.sql.Timestamp.from(clickedAt)),
                isNull());
    }
}
