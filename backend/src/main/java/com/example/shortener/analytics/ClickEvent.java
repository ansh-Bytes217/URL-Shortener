package com.example.shortener.analytics;

import java.time.Instant;

public record ClickEvent(String eventId, String code, Instant clickedAt, String referrerHost) {
}
