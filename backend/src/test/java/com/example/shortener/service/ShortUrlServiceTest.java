package com.example.shortener.service;

import com.example.shortener.domain.ShortUrl;
import com.example.shortener.repository.RedirectProjection;
import com.example.shortener.repository.ShortUrlRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ShortUrlServiceTest {

    private final ShortUrlRepository repository = mock(ShortUrlRepository.class);
    private final EntityManager entityManager = mock(EntityManager.class);
    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
    private final RedirectCache redirectCache = mock(RedirectCache.class);
    private final ShortenerMetrics metrics = mock(ShortenerMetrics.class);
    private final ShortUrlService service = new ShortUrlService(
            repository, entityManager, jdbcTemplate, new Base62Encoder(), "https://short.example",
            50, 100, redirectCache, metrics);

    @Test
    void normalizesAliasesIndependentlyOfDefaultLocale() {
        Locale originalLocale = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            when(jdbcTemplate.queryForObject(anyString(), eq(Long.class))).thenReturn(1L);

            ShortUrl created = service.create("https://example.com", "Istanbul", null);

            assertEquals("istanbul", created.getCode());
        } finally {
            Locale.setDefault(originalLocale);
        }
    }

    @Test
    void rejectsBlankAliasAvailabilityChecks() {
        assertThrows(InvalidUrlException.class, () -> service.isAliasAvailable(" "));

        verifyNoInteractions(repository);
    }

    @Test
    void findsOnlyLinksActiveAtLookupTime() {
        RedirectProjection expected = new RedirectProjection("abc", "https://example.com", null);
        when(repository.findActiveByCode(eq("abc"), any(Instant.class))).thenReturn(Optional.of(expected));

        assertEquals("https://example.com", service.findByCode("abc").originalUrl());

        verify(repository).findActiveByCode(eq("abc"), any(Instant.class));
    }

    @Test
    void treatsExpiredLinksAsNotFound() {
        when(repository.findActiveByCode(eq("old"), any(Instant.class))).thenReturn(Optional.empty());

        assertThrows(ShortUrlNotFoundException.class, () -> service.findByCode("old"));
    }

    @Test
    void servesRedirectFromCacheWithoutQueryingDatabase() {
        when(redirectCache.get("cached")).thenReturn(Optional.of("https://example.com"));

        RedirectLookup lookup = service.findByCode("cached");

        assertEquals("https://example.com", lookup.originalUrl());
        assertTrue(lookup.cacheHit());
        verifyNoInteractions(repository);
    }

    @Test
    void evictsRedirectCacheAfterDeletingLink() {
        when(repository.existsByCode("abc")).thenReturn(true);

        service.delete("abc");

        verify(repository).deleteByCode("abc");
        verify(redirectCache).evict("abc");
    }

    @Test
    void rejectsPageSizesAboveConfiguredMaximum() {
        assertThrows(InvalidUrlException.class, () -> service.list(0, 101));

        verifyNoInteractions(repository);
    }

    @Test
    void translatesConcurrentUniqueAliasInsertionsToConflict() {
        when(jdbcTemplate.queryForObject(anyString(), eq(Long.class))).thenReturn(62L);
        org.mockito.Mockito.doThrow(new PersistenceException(
                        new SQLException("duplicate key", "23505")))
                .when(entityManager).flush();

        assertThrows(AliasAlreadyExistsException.class,
                () -> service.create("https://example.com", "taken-alias", null));
    }

    @Test
    void doesNotMisreportOtherDatabaseConstraintFailuresAsAliasConflicts() {
        when(jdbcTemplate.queryForObject(anyString(), eq(Long.class))).thenReturn(62L);
        org.mockito.Mockito.doThrow(new PersistenceException(
                        new SQLException("foreign key violation", "23503")))
                .when(entityManager).flush();

        assertThrows(PersistenceException.class,
                () -> service.create("https://example.com", "some-alias", null));
    }
}
