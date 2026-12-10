package com.example.shortener.analytics;

import java.time.LocalDate;
import java.util.List;

public record ClickAnalytics(boolean enabled, long totalClicks, List<DailyClicks> dailyClicks) {
    public record DailyClicks(LocalDate date, long clicks) {
    }
}
