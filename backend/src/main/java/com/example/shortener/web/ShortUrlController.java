package com.example.shortener.web;

import com.example.shortener.domain.ShortUrl;
import com.example.shortener.analytics.ClickEventPublisher;
import com.example.shortener.service.RedirectLookup;
import com.example.shortener.service.ShortUrlService;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.Locale;
import java.util.List;

@RestController
public class ShortUrlController {

    private final ShortUrlService service;
    private final ClickEventPublisher clickEventPublisher;

    public ShortUrlController(ShortUrlService service, ClickEventPublisher clickEventPublisher) {
        this.service = service;
        this.clickEventPublisher = clickEventPublisher;
    }

    @PostMapping("/api/links")
    public ResponseEntity<CreateShortUrlResponse> create(@Valid @RequestBody CreateShortUrlRequest request) {
        ShortUrl shortUrl = service.create(request.url(), request.alias(), request.expiresAt());
        CreateShortUrlResponse response = toResponse(shortUrl);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/api/links")
    public LinkPageResponse list(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        var result = service.list(page, size);
        List<CreateShortUrlResponse> content = result.getContent().stream().map(this::toResponse).toList();
        return new LinkPageResponse(content, result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    @GetMapping("/api/links/availability")
    public ResponseEntity<Void> checkAlias(@RequestParam String alias) {
        return service.isAliasAvailable(alias)
                ? ResponseEntity.noContent().build()
                : ResponseEntity.status(HttpStatus.CONFLICT).build();
    }

    @DeleteMapping("/api/links/{code}")
    public ResponseEntity<Void> delete(@PathVariable String code) {
        service.delete(code);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{code:[a-zA-Z0-9_-]+}")
    public ResponseEntity<Void> redirect(@PathVariable String code, HttpServletRequest request) {
        RedirectLookup lookup = service.findByCode(code);
        clickEventPublisher.publish(code, referrerHost(request.getHeader(HttpHeaders.REFERER)));
        return ResponseEntity.status(HttpStatus.FOUND)
                .header(HttpHeaders.LOCATION, URI.create(lookup.originalUrl()).toASCIIString())
                .header("X-Redirect-Cache", lookup.cacheHit() ? "HIT" : "MISS")
                .build();
    }

    private String referrerHost(String referer) {
        if (referer == null || referer.isBlank()) {
            return null;
        }
        try {
            URI uri = URI.create(referer);
            return uri.getHost() == null ? null : uri.getHost().toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private CreateShortUrlResponse toResponse(ShortUrl shortUrl) {
        return new CreateShortUrlResponse(
                shortUrl.getCode(),
                service.shortUrl(shortUrl.getCode()),
                shortUrl.getOriginalUrl(),
                shortUrl.getCreatedAt(),
                shortUrl.getExpiresAt());
    }
}
