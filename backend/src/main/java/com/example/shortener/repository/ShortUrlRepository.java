package com.example.shortener.repository;

import com.example.shortener.domain.ShortUrl;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ShortUrlRepository extends JpaRepository<ShortUrl, Long> {
    @Query("""
            select new com.example.shortener.repository.RedirectProjection(
                shortUrl.code, shortUrl.originalUrl, shortUrl.expiresAt)
            from ShortUrl shortUrl
            where shortUrl.code = :code
              and (shortUrl.expiresAt is null or shortUrl.expiresAt > :now)
            """)
    Optional<RedirectProjection> findActiveByCode(@Param("code") String code, @Param("now") Instant now);

    boolean existsByCode(String code);

    void deleteByCode(String code);
}
