package com.example.shortener.service;

import com.example.shortener.domain.ShortUrl;
import com.example.shortener.repository.RedirectProjection;
import com.example.shortener.repository.ShortUrlRepository;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

@Service
public class ShortUrlService {

    private final ShortUrlRepository repository;
    private final EntityManager entityManager;
    private final JdbcTemplate jdbcTemplate;
    private final Base62Encoder encoder;
    private final String baseUrl;
    private final int defaultPageSize;
    private final int maxPageSize;
    private final RedirectCache redirectCache;
    private final ShortenerMetrics metrics;

    public ShortUrlService(
            ShortUrlRepository repository,
            EntityManager entityManager,
            JdbcTemplate jdbcTemplate,
            Base62Encoder encoder,
            @Value("${app.base-url}") String baseUrl,
            @Value("${app.links.page-size:50}") int defaultPageSize,
            @Value("${app.links.max-page-size:100}") int maxPageSize,
            RedirectCache redirectCache,
            ShortenerMetrics metrics) {
        this.repository = repository;
        this.entityManager = entityManager;
        this.jdbcTemplate = jdbcTemplate;
        this.encoder = encoder;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.defaultPageSize = defaultPageSize;
        this.maxPageSize = maxPageSize;
        this.redirectCache = redirectCache;
        this.metrics = metrics;
    }

    @Transactional
    public ShortUrl create(String rawUrl, String requestedAlias, Instant expiresAt) {
        String url = rawUrl.trim();
        validateUrl(url);
        validateExpiration(expiresAt);

        String alias = normalizeAlias(requestedAlias);
        if (alias != null && repository.existsByCode(alias)) {
            throw new AliasAlreadyExistsException(alias);
        }

        Long id = jdbcTemplate.queryForObject("SELECT nextval('short_urls_id_seq')", Long.class);
        String code = alias == null ? encoder.encode(id) : alias;
        ShortUrl shortUrl = new ShortUrl(id, code, url, expiresAt);
        try {
            entityManager.persist(shortUrl);
            entityManager.flush();
        } catch (RuntimeException exception) {
            if (alias != null && isUniqueConstraintViolation(exception)) {
                throw new AliasAlreadyExistsException(alias);
            }
            throw exception;
        }
        metrics.linkCreated();
        return shortUrl;
    }

    @Transactional(readOnly = true)
    public RedirectLookup findByCode(String code) {
        Optional<String> cachedUrl = redirectCache.get(code);
        if (cachedUrl.isPresent()) {
            metrics.redirect(true);
            return new RedirectLookup(cachedUrl.get(), true);
        }

        long queryStarted = System.nanoTime();
        RedirectProjection target;
        try {
            target = repository.findActiveByCode(code, Instant.now())
                    .orElseThrow(() -> new ShortUrlNotFoundException(code));
        } finally {
            metrics.databaseQuery("redirect", System.nanoTime() - queryStarted);
        }
        redirectCache.put(code, target.originalUrl(), target.expiresAt());
        metrics.redirect(false);
        return new RedirectLookup(target.originalUrl(), false);
    }

    @Transactional(readOnly = true)
    public Page<ShortUrl> list(Integer requestedPage, Integer requestedSize) {
        int page = requestedPage == null ? 0 : requestedPage;
        int size = requestedSize == null ? defaultPageSize : requestedSize;
        if (page < 0 || size < 1 || size > maxPageSize) {
            throw new InvalidUrlException("Page must be non-negative and size must be between 1 and " + maxPageSize);
        }
        Sort sort = Sort.by(Sort.Direction.DESC, "createdAt")
                .and(Sort.by(Sort.Direction.DESC, "id"));
        long queryStarted = System.nanoTime();
        try {
            return repository.findAll(PageRequest.of(page, size, sort));
        } finally {
            metrics.databaseQuery("list", System.nanoTime() - queryStarted);
        }
    }

    @Transactional(readOnly = true)
    public boolean isAliasAvailable(String requestedAlias) {
        String alias = normalizeAlias(requestedAlias);
        if (alias == null) {
            throw new InvalidUrlException("Alias is required");
        }
        return !repository.existsByCode(alias);
    }

    @Transactional
    public void delete(String code) {
        if (!repository.existsByCode(code)) {
            throw new ShortUrlNotFoundException(code);
        }
        repository.deleteByCode(code);
        redirectCache.evict(code);
    }

    public String shortUrl(String code) {
        return baseUrl + "/" + code;
    }

    private String normalizeAlias(String alias) {
        if (alias == null || alias.isBlank()) {
            return null;
        }
        String normalized = alias.trim().toLowerCase(Locale.ROOT);
        if (!normalized.matches("[a-z0-9_-]{3,32}")) {
            throw new InvalidUrlException("Custom alias must be 3-32 letters, numbers, hyphens, or underscores");
        }
        return normalized;
    }

    private void validateExpiration(Instant expiresAt) {
        if (expiresAt != null && !expiresAt.isAfter(Instant.now())) {
            throw new InvalidUrlException("Expiration must be in the future");
        }
    }

    private boolean isUniqueConstraintViolation(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sqlException && "23505".equals(sqlException.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    private void validateUrl(String url) {
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            if (!uri.isAbsolute()
                    || uri.getHost() == null
                    || !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))) {
                throw new InvalidUrlException("URL must be an absolute HTTP or HTTPS URL");
            }
        } catch (IllegalArgumentException exception) {
            throw new InvalidUrlException("URL is not valid");
        }
    }
}
