package com.forexbot.repository;

import com.forexbot.entity.MarketCandle;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface MarketCandleRepository extends JpaRepository<MarketCandle, Long> {
    Optional<MarketCandle> findByAccountIdAndSymbolAndTimeframeAndCandleTime(
            String accountId, String symbol, String timeframe, Instant candleTime);

    List<MarketCandle> findTop500ByAccountIdAndSymbolAndTimeframeOrderByCandleTimeDesc(
            String accountId, String symbol, String timeframe);

    Optional<MarketCandle> findTopByAccountIdAndSymbolAndTimeframeOrderByCandleTimeDesc(
            String accountId, String symbol, String timeframe);
}
