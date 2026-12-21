package com.forexbot.repository;

import com.forexbot.entity.NewsEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.time.Instant;

public interface NewsEventRepository extends JpaRepository<NewsEvent, Long> {
    Optional<NewsEvent> findBySourceAndExternalId(String source, String externalId);
    List<NewsEvent> findTop200ByPublishedAtAfterOrderByPublishedAtAsc(Instant after);
    List<NewsEvent> findTop200ByPublishedAtBetweenOrderByPublishedAtAsc(Instant from, Instant to);
    Optional<NewsEvent> findTopByDataAsOfNotNullOrderByDataAsOfDesc();
}
