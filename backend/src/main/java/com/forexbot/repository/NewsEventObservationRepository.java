package com.forexbot.repository;

import com.forexbot.entity.NewsEventObservation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NewsEventObservationRepository extends JpaRepository<NewsEventObservation, Long> {
    List<NewsEventObservation> findByEventIdOrderByObservedAtAsc(Long eventId);
}
