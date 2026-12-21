package com.forexbot.repository;

import com.forexbot.entity.AiAdvisory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AiAdvisoryRepository extends JpaRepository<AiAdvisory, UUID> {
    List<AiAdvisory> findTop50ByOrderByCreatedAtDesc();
}
