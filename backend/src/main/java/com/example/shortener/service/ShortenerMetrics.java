package com.example.shortener.service;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

@Component
public class ShortenerMetrics {

    private final MeterRegistry registry;

    public ShortenerMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    public void linkCreated() {
        registry.counter("linkpulse.links.created").increment();
    }

    public void redirect(boolean cacheHit) {
        registry.counter("linkpulse.redirects", "cache", cacheHit ? "hit" : "miss").increment();
    }

    public void databaseQuery(String query, long durationNanos) {
        Timer.builder("linkpulse.database.query")
                .tag("query", query)
                .publishPercentileHistogram()
                .register(registry)
                .record(durationNanos, java.util.concurrent.TimeUnit.NANOSECONDS);
    }
}
