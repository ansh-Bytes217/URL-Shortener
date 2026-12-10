package com.example.shortener.analytics;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ClickAnalyticsController {

    private final ClickAnalyticsService service;

    public ClickAnalyticsController(ClickAnalyticsService service) {
        this.service = service;
    }

    @GetMapping("/api/links/{code}/analytics")
    public ClickAnalytics getAnalytics(@PathVariable String code) {
        return service.get(code);
    }
}
