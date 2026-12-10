package com.example.shortener.config;

import com.example.shortener.service.CreateRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class RateLimitInterceptor implements HandlerInterceptor {

    private final CreateRateLimiter rateLimiter;

    public RateLimitInterceptor(CreateRateLimiter rateLimiter) {
        this.rateLimiter = rateLimiter;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("POST".equals(request.getMethod()) && "/api/links".equals(request.getRequestURI())) {
            rateLimiter.check(request.getRemoteAddr());
        }
        return true;
    }
}
