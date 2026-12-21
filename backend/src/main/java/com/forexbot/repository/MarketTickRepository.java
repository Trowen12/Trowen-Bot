package com.forexbot.repository;

import com.forexbot.entity.MarketTick;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface MarketTickRepository extends JpaRepository<MarketTick, Long> {
    List<MarketTick> findTop100ByAccountIdAndReceivedAtAfterOrderByReceivedAtDesc(
            String accountId,
            Instant receivedAfter
    );

    Optional<MarketTick> findTopByAccountIdAndSymbolOrderBySourceTimeDesc(
            String accountId, String symbol);

    Optional<MarketTick> findTopByAccountIdAndCanonicalSymbolOrderByReceivedAtDesc(
            String accountId, String canonicalSymbol);

    Optional<MarketTick> findByAccountIdAndSymbolAndSourceTime(
            String accountId, String symbol, Instant sourceTime);
}
