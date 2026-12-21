package com.forexbot.repository;

import com.forexbot.entity.Mt5ExecutionReport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface Mt5ExecutionReportRepository extends JpaRepository<Mt5ExecutionReport, UUID> {}
