package com.example.shortener.web;

import java.util.List;

public record LinkPageResponse(
        List<CreateShortUrlResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages) {
}
