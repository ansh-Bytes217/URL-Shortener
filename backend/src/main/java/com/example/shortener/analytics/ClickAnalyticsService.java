package com.example.shortener.analytics;

import com.example.shortener.repository.ShortUrlRepository;
import com.example.shortener.service.ShortUrlNotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ClickAnalyticsService {

    private final ShortUrlRepository shortUrlRepository;
    private final JdbcTemplate jdbcTemplate;
    private final boolean enabled;

    public ClickAnalyticsService(
            ShortUrlRepository shortUrlRepository,
            JdbcTemplate jdbcTemplate,
            @Value("${app.analytics.kafka-enabled:false}") boolean enabled) {
        this.shortUrlRepository = shortUrlRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.enabled = enabled;
    }

    @Transactional(readOnly = true)
    public ClickAnalytics get(String code) {
        if (!shortUrlRepository.existsByCode(code)) {
            throw new ShortUrlNotFoundException(code);
        }
        Long totalClicks = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM click_events WHERE code = ?", Long.class, code);
        List<ClickAnalytics.DailyClicks> dailyClicks = jdbcTemplate.query("""
                        SELECT clicked_at::date AS click_date, COUNT(*) AS clicks
                        FROM click_events
                        WHERE code = ?
                        GROUP BY clicked_at::date
                        ORDER BY click_date DESC
                        LIMIT 30
                        """,
                (result, rowNumber) -> new ClickAnalytics.DailyClicks(
                        result.getDate("click_date").toLocalDate(), result.getLong("clicks")),
                code);
        return new ClickAnalytics(enabled, totalClicks, dailyClicks);
    }
}
