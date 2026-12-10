package com.example.shortener.service;

import com.example.shortener.domain.ShortUrl;
import com.example.shortener.repository.ShortUrlRepository;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

@Service
public class ShortUrlService {

    private final ShortUrlRepository repository;
    private final EntityManager entityManager;
    private final JdbcTemplate jdbcTemplate;
    private final Base62Encoder encoder;
    private final String baseUrl;

    public ShortUrlService(
            ShortUrlRepository repository,
            EntityManager entityManager,
            JdbcTemplate jdbcTemplate,
            Base62Encoder encoder,
            @Value("${app.base-url}") String baseUrl) {
        this.repository = repository;
        this.entityManager = entityManager;
        this.jdbcTemplate = jdbcTemplate;
        this.encoder = encoder;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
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
        entityManager.persist(shortUrl);
        return shortUrl;
    }

    @Transactional(readOnly = true)
    public ShortUrl findByCode(String code) {
        return repository.findActiveByCode(code, Instant.now())
                .orElseThrow(() -> new ShortUrlNotFoundException(code));
    }

    @Transactional(readOnly = true)
    public List<ShortUrl> list() {
        return repository.findAllByOrderByCreatedAtDesc(
                PageRequest.of(0, 100, Sort.by(Sort.Direction.DESC, "createdAt")));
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
