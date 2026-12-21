package com.forexbot.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.forexbot.dto.BacktestRunRequest;
import com.forexbot.entity.BacktestRun;
import com.forexbot.entity.MarketCandle;
import com.forexbot.repository.AccountProfileRepository;
import com.forexbot.repository.BacktestRunRepository;
import com.forexbot.repository.MarketCandleRepository;
import com.forexbot.strategy.StrategySignalResolver;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BacktestServiceTest {
    private MarketCandle candle(int index, double price) {
        MarketCandle c = new MarketCandle();
        c.setAccountId("server:1");
        c.setSymbol("EURUSD");
        c.setTimeframe("H1");
        c.setCandleTime(Instant.parse("2026-01-01T00:00:00Z").plus(index, ChronoUnit.HOURS));
        c.setOpen(BigDecimal.valueOf(price));
        c.setHigh(BigDecimal.valueOf(price + 0.0002));
        c.setLow(BigDecimal.valueOf(price - 0.0002));
        c.setClose(BigDecimal.valueOf(price));
        c.setTickVolume(100L);
        c.setRealVolume(0L);
        return c;
    }

    private BacktestService service(MarketCandleRepository candles,
                                    AccountProfileRepository accounts,
                                    BacktestRunRepository runs,
                                    TechnicalIndicatorService indicators) {
        return new BacktestService(candles, accounts, runs, indicators,
                new StrategySignalResolver(), List.of(), new ObjectMapper());
    }

    @Test
    void rejectsUnsupportedSymbol() {
        BacktestRunRepository runs = mock(BacktestRunRepository.class);
        when(runs.save(any())).thenAnswer(i -> i.getArgument(0));
        BacktestService svc = service(mock(MarketCandleRepository.class),
                mock(AccountProfileRepository.class), runs,
                mock(TechnicalIndicatorService.class));

        BacktestRun result = svc.run(new BacktestRunRequest(
                "server:1", "NOTAPAIR", null, null, null, null, null, null, null));

        assertEquals("FAILED", result.getStatus());
        assertTrue(result.getError().contains("Unsupported"));
    }

    @Test
    void completesWithZeroTradesWhenAnalysisDataIsUnavailable() {
        MarketCandleRepository candles = mock(MarketCandleRepository.class);
        AccountProfileRepository accounts = mock(AccountProfileRepository.class);
        BacktestRunRepository runs = mock(BacktestRunRepository.class);
        TechnicalIndicatorService indicators = mock(TechnicalIndicatorService.class);
        when(runs.save(any())).thenAnswer(i -> i.getArgument(0));
        when(indicators.analyze(anyList(), anyString(), any(), anyInt()))
                .thenThrow(new IllegalArgumentException("insufficient history"));
        com.forexbot.strategy.TradingStrategy noTrade =
                new com.forexbot.strategy.TradingStrategy() {
                    public String name() { return "NoTrade"; }
                    public com.forexbot.strategy.TradeProposal evaluate(
                            com.forexbot.strategy.MarketAnalysisContext ctx) {
                        return new com.forexbot.strategy.TradeProposal(
                                "NoTrade", "EURUSD", "EURUSD", "H1", "NO_TRADE",
                                "none", null, null, null, null, null,
                                java.util.Map.of(), "none", null, null);
                    }
                };

        List<MarketCandle> desc = new ArrayList<>();
        for (int i = 69; i >= 0; i--) {
            desc.add(candle(i, 1.1));
        }
        when(candles.findTop500ByAccountIdAndSymbolAndTimeframeOrderByCandleTimeDesc(
                eq("server:1"), eq("EURUSD"), anyString())).thenReturn(desc);

        BacktestRun result = new BacktestService(candles, accounts, runs, indicators,
                new StrategySignalResolver(), List.of(noTrade), new ObjectMapper()).run(
                new BacktestRunRequest("server:1", "EURUSD", "H1",
                        40, null, null, null, null, null));

        assertEquals("COMPLETED", result.getStatus());
        assertNotNull(result.getMetrics());
        assertNotNull(result.getTrades());
    }

    @Test
    void failsWhenNoActiveAccountAndNoAccountIdGiven() {
        MarketCandleRepository candles = mock(MarketCandleRepository.class);
        AccountProfileRepository accounts = mock(AccountProfileRepository.class);
        BacktestRunRepository runs = mock(BacktestRunRepository.class);
        when(runs.save(any())).thenAnswer(i -> i.getArgument(0));
        when(accounts.findFirstByActiveTrueAndConnectedTrue())
                .thenReturn(Optional.empty());

        BacktestRun result = service(candles, accounts, runs,
                mock(TechnicalIndicatorService.class)).run(
                new BacktestRunRequest(null, "EURUSD", "H1",
                        40, null, null, null, null, null));

        assertEquals("FAILED", result.getStatus());
        verifyNoInteractions(candles);
    }
}
