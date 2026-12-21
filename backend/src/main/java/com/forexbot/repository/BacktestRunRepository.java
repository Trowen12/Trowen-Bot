package com.forexbot.repository;

import com.forexbot.entity.BacktestRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BacktestRunRepository extends JpaRepository<BacktestRun, UUID> {
    List<BacktestRun> findTop20ByOrderByCreatedAtDesc();
    Optional<BacktestRun> findById(UUID id);
}
