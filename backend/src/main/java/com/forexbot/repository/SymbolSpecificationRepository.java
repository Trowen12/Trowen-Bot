package com.forexbot.repository;

import com.forexbot.entity.SymbolSpecification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SymbolSpecificationRepository extends JpaRepository<SymbolSpecification, Long> {
    Optional<SymbolSpecification> findByAccountIdAndSymbol(String accountId, String symbol);
    List<SymbolSpecification> findByAccountIdOrderByCapturedAtDesc(String accountId);
}
