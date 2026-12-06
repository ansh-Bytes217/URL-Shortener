package com.example.shortener.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public record CreateShortUrlRequest(
        @NotBlank(message = "URL is required")
        @Size(max = 2048, message = "URL must be at most 2048 characters")
        String url,
        @Pattern(regexp = "([a-zA-Z0-9_-]{3,32})?", message = "Alias must be 3-32 letters, numbers, hyphens, or underscores")
        String alias,
        Instant expiresAt) {
}
