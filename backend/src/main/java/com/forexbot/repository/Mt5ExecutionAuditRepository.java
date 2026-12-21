package com.forexbot.repository;

import com.forexbot.entity.Mt5ExecutionAuditEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface Mt5ExecutionAuditRepository extends JpaRepository<Mt5ExecutionAuditEvent, UUID> {
}
