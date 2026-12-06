package com.example.shortener.web;

import com.example.shortener.domain.ShortUrl;
import com.example.shortener.service.ShortUrlService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

@RestController
public class ShortUrlController {

    private final ShortUrlService service;

    public ShortUrlController(ShortUrlService service) {
        this.service = service;
    }

    @PostMapping("/api/links")
    public ResponseEntity<CreateShortUrlResponse> create(@Valid @RequestBody CreateShortUrlRequest request) {
        ShortUrl shortUrl = service.create(request.url(), request.alias(), request.expiresAt());
        CreateShortUrlResponse response = toResponse(shortUrl);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/api/links")
    public List<CreateShortUrlResponse> list() {
        return service.list().stream().map(this::toResponse).toList();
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
    public ResponseEntity<Void> redirect(@PathVariable String code) {
        ShortUrl shortUrl = service.findByCode(code);
        if (shortUrl.getExpiresAt() != null && !shortUrl.getExpiresAt().isAfter(java.time.Instant.now())) {
            throw new com.example.shortener.service.ShortUrlNotFoundException(code);
        }
        return ResponseEntity.status(HttpStatus.FOUND)
                .header(HttpHeaders.LOCATION, URI.create(shortUrl.getOriginalUrl()).toASCIIString())
                .build();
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
