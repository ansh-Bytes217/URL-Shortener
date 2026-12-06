package com.example.shortener.repository;

import com.example.shortener.domain.ShortUrl;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

public interface ShortUrlRepository extends JpaRepository<ShortUrl, Long> {
    Optional<ShortUrl> findByCode(String code);
    boolean existsByCode(String code);
    List<ShortUrl> findAllByOrderByCreatedAtDesc(Pageable pageable);
    void deleteByCode(String code);
}
