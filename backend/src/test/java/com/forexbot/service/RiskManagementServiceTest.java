package com.forexbot.service;

import com.forexbot.config.RiskPolicyProperties;
import com.forexbot.config.LiveRiskPolicyProperties;
import com.forexbot.entity.AccountProfile;
import com.forexbot.entity.AccountSnapshot;
import com.forexbot.entity.MarketTick;
import com.forexbot.entity.Mt5ClosedTrade;
import com.forexbot.entity.Mt5ClosedTradeSync;
import com.forexbot.entity.Mt5PositionSnapshot;
import com.forexbot.entity.SymbolSpecification;
import com.forexbot.repository.AccountSnapshotRepository;
import com.forexbot.repository.MarketTickRepository;
import com.forexbot.repository.Mt5ClosedTradeRepository;
import com.forexbot.repository.Mt5ClosedTradeSyncRepository;
import com.forexbot.repository.Mt5PositionSnapshotRepository;
import com.forexbot.repository.SymbolSpecificationRepository;
import com.forexbot.repository.TradeCommandRepository;
import com.forexbot.strategy.MarketAnalysisContext;
import com.forexbot.strategy.TradeProposal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RiskManagementServiceTest {
    private final MarketTickRepository ticks = mock(MarketTickRepository.class);
    private final AccountSnapshotRepository accountSnapshots = mock(AccountSnapshotRepository.class);
    private final SymbolSpecificationRepository specifications = mock(SymbolSpecificationRepository.class);
    private final Mt5PositionSnapshotRepository positions = mock(Mt5PositionSnapshotRepository.class);
    private final Mt5ClosedTradeRepository closedTrades = mock(Mt5ClosedTradeRepository.class);
    private final Mt5ClosedTradeSyncRepository historySync = mock(Mt5ClosedTradeSyncRepository.class);
    private final TradeCommandRepository commands = mock(TradeCommandRepository.class);
    private final UsdRiskCurrencyConverter currencyConverter =
            new UsdRiskCurrencyConverter(ticks);
    private final BotControlService botControl = new BotControlService();
    private final RiskManagementService service = new RiskManagementService(
            policy(), livePolicy(), accountSnapshots, specifications, positions, closedTrades,
            historySync, commands, new AdaptivePositionSizingService(), currencyConverter, botControl);
    private final Instant now = Instant.now();
    private final AccountProfile account = demoAccount();
    private final AccountSnapshot snapshot = accountSnapshot(10000);
    private final SymbolSpecification spec = symbolSpec();

    @BeforeEach
    void setUp() {
        service.validatePolicy();
        botControl.setActiveIdentity("server:1", "terminal", "DEMO");
        botControl.authorizeDemo("server:1");
        botControl.start();
        when(accountSnapshots.findPeakEquity(anyString(), anyString(), any(), any()))
                .thenReturn(new BigDecimal("10000"));
        when(accountSnapshots.findAllTimePeakEquity(anyString(), anyString(), any()))
                .thenReturn(new BigDecimal("10000"));
        when(historySync.findByAccountIdAndBrokerServerAndTerminalId("server:1", "server", "terminal"))
                .thenReturn(Optional.of(sync()));
        when(closedTrades.findTop100ByAccountIdAndBrokerServerAndTerminalIdOrderByClosedAtDesc(
                "server:1", "server", "terminal")).thenReturn(List.of());
        when(positions.findByAccountIdAndBrokerServerAndTerminalIdAndActiveTrueOrderByPositionTicketAsc(
                "server:1", "server", "terminal")).thenReturn(List.of());
        when(commands.countByAccountIdAndStatusIn(anyString(), anyList())).thenReturn(0L);
    }

    @Test
    void sizesOrdinarySetupsAtConfiguredMinimumDollarRisk() {
        var risk = service.assess(
                proposal(), account, snapshot, spec, market(), availableNews(), now);

        assertTrue(risk.approved(), risk.explanation());
        assertEquals(0, risk.approvedVolume().compareTo(new BigDecimal("0.05")));
        assertEquals(0, risk.estimatedRiskAmount().compareTo(new BigDecimal("0.50")));
        assertEquals(0, risk.dollarRiskDetails().actualRiskUsd().compareTo(new BigDecimal("0.50")));
        assertEquals(0, risk.dollarRiskDetails().minimumRiskUsd().compareTo(new BigDecimal("0.50")));
        assertEquals(0, risk.dollarRiskDetails().maximumRiskUsd().compareTo(new BigDecimal("2.00")));
        assertEquals("BASE", risk.dollarRiskDetails().selectedRiskLevel());
        assertEquals(0, risk.dollarRiskDetails().riskPercentOfEquity()
                .compareTo(new BigDecimal("0.00500000")));
        assertEquals(0, risk.dollarRiskDetails().expectedProfitUsd()
                .compareTo(new BigDecimal("1.0000000000")));
        assertEquals(0, risk.dollarRiskDetails().remainingDailyLossUsd()
                .compareTo(new BigDecimal("100.0000000000")));
        assertEquals(0, risk.dollarRiskDetails().remainingWeeklyLossUsd()
                .compareTo(new BigDecimal("500.0000000000")));
    }

    @Test
    void rejectsMinimumBrokerVolumeThatExceedsPermittedRisk() {
        spec.setMinimumVolume(new BigDecimal("1"));

        var risk = service.assess(
                proposal(), account, snapshot, spec, market(), availableNews(), now);

        assertFalse(risk.approved());
        assertEquals(BigDecimal.ZERO, risk.approvedVolume());
        assertTrue(risk.explanation().contains("broker minimum volume"));
    }

    @Test
    void verifiesCrossPairMarginFromTheBaseCurrencyQuote() {
        spec.setSymbol("EURJPY.a");
        spec.setCanonicalSymbol("EURJPY");
        spec.setTickSize(new BigDecimal("0.001"));
        spec.setTickValue(new BigDecimal("0.05"));
        spec.setMarginInitial(BigDecimal.ZERO);
        spec.setMarginMaintenance(BigDecimal.ZERO);
        MarketTick eurUsd = new MarketTick();
        eurUsd.setCanonicalSymbol("EURUSD");
        eurUsd.setBid(new BigDecimal("1.1000"));
        eurUsd.setAsk(new BigDecimal("1.1000"));
        eurUsd.setReceivedAt(now);
        when(ticks.findTopByAccountIdAndCanonicalSymbolOrderByReceivedAtDesc(
                "server:1", "EURUSD")).thenReturn(Optional.of(eurUsd));
        TradeProposal crossPair = new TradeProposal(
                "HIGH_FREQUENCY_MOMENTUM", "EURJPY", "EURJPY.a", "M1", "BUY",
                "Momentum aligned", new BigDecimal("171.010"),
                new BigDecimal("170.900"), new BigDecimal("171.300"),
                new BigDecimal("3"), new BigDecimal("0.8"),
                Map.of(), "test", now, now.minusSeconds(60));
        MarketAnalysisContext crossMarket = new MarketAnalysisContext(
                "EURJPY", "EURJPY.a", new BigDecimal("171.000"),
                new BigDecimal("171.010"), new BigDecimal("0.001"),
                3, new BigDecimal("10"), Map.of(), now, now);

        var risk = service.assess(
                crossPair, account, snapshot, spec, crossMarket,
                availableNews(), now);

        assertTrue(risk.approved(), risk.explanation());
    }

    @Test
    void rejectsWhenDailyEquityLossLimitIsReached() {
        AccountSnapshot lossSnapshot = accountSnapshot(9700);

        var risk = service.assess(
                proposal(), account, lossSnapshot, spec, market(), availableNews(), now);

        assertFalse(risk.approved());
        assertTrue(risk.explanation().contains("daily equity loss"));
    }

    @Test
    void liveRiskUsesTheIndependentConservativeRiskCap() {
        botControl.setMonitorOnly();
        botControl.setActiveIdentity("server:1", "terminal", "LIVE");
        botControl.authorizeLive("server:1", "terminal",
                "I ACCEPT THAT LIVE TRADING CAN LOSE THE ENTIRE ACCOUNT BALANCE");
        botControl.start();
        AccountProfile live = demoAccount();
        live.setAccountType("LIVE");
        live.setAccountTradeMode(2);
        AccountSnapshot liveSnapshot = accountSnapshot(10000);
        liveSnapshot.setAccountType("LIVE");
        liveSnapshot.setAccountTradeMode(2);
        liveSnapshot.setFreeMargin(new BigDecimal("10000"));
        TradeProposal liveProposal = new TradeProposal(
                "TREND_FOLLOWING", "EURUSD", "EURUSD.a", "M15", "BUY",
                "Trend aligned", new BigDecimal("1.1000"), new BigDecimal("1.0990"),
                new BigDecimal("1.1015"), new BigDecimal("1.5"),
                new BigDecimal("0.8"), Map.of(), "test", now, now.minusSeconds(60));

        var risk = service.assess(
                liveProposal, live, liveSnapshot, spec, market(), availableNews(), now);

        assertTrue(risk.approved(), risk.explanation());
        assertEquals(0, risk.approvedVolume().compareTo(new BigDecimal("0.05")));
        assertEquals(0, risk.estimatedRiskAmount().compareTo(new BigDecimal("0.50")));
    }

    @Test
    void liveRiskIsRejectedWithoutExactLiveAuthorization() {
        botControl.setMonitorOnly();
        botControl.setActiveIdentity("server:1", "terminal", "LIVE");
        AccountProfile live = demoAccount();
        live.setAccountType("LIVE");
        live.setAccountTradeMode(2);
        AccountSnapshot liveSnapshot = accountSnapshot(10000);
        liveSnapshot.setAccountType("LIVE");
        liveSnapshot.setAccountTradeMode(2);

        var risk = service.assess(
                proposal(), live, liveSnapshot, spec, market(), availableNews(), now);

        assertFalse(risk.approved());
        assertTrue(risk.explanation().contains("not authorized"));
    }

    @Test
    void rejectsTradeBelowConfiguredRewardToRiskRatio() {
        TradeProposal proposal = new TradeProposal(
                "TREND_FOLLOWING", "EURUSD", "EURUSD.a", "M15", "BUY",
                "Trend aligned", new BigDecimal("1.1000"), new BigDecimal("1.0990"),
                new BigDecimal("1.10149"), new BigDecimal("1.49"),
                new BigDecimal("0.8"), Map.of(), "test", now, now.minusSeconds(60));

        var risk = service.assess(
                proposal, account, snapshot, spec, market(), availableNews(), now);

        assertFalse(risk.approved());
        assertTrue(risk.explanation().contains("configured minimum reward-to-risk"));
    }

    @Test
    void checksPriceDistancesInsteadOfTrustingReportedRewardToRisk() {
        TradeProposal proposal = new TradeProposal(
                "TREND_FOLLOWING", "EURUSD", "EURUSD.a", "M15", "BUY",
                "Trend aligned", new BigDecimal("1.1000"), new BigDecimal("1.0990"),
                new BigDecimal("1.1015"), new BigDecimal("2"),
                new BigDecimal("0.8"), Map.of(), "test", now, now.minusSeconds(60));

        var risk = service.assess(
                proposal, account, snapshot, spec, market(), availableNews(), now);

        assertTrue(risk.approved(), risk.explanation());
    }

    @Test
    void rejectsWhenClosedTradeHistoryIsStaleOrUnavailable() {
        when(historySync.findByAccountIdAndBrokerServerAndTerminalId(anyString(), anyString(), anyString()))
                .thenReturn(Optional.empty());

        var risk = service.assess(
                proposal(), account, snapshot, spec, market(), availableNews(), now);

        assertFalse(risk.approved());
        assertTrue(risk.explanation().contains("closed-trade history is unavailable"));
    }

    @Test
    void rejectsWhenExistingOpenRiskConsumesAggregateRiskBudget() {
        Mt5PositionSnapshot position = new Mt5PositionSnapshot();
        position.setSymbol("EURUSD.a");
        position.setDirection("BUY");
        position.setVolume(new BigDecimal("200"));
        position.setOpenPrice(new BigDecimal("1.1000"));
        position.setStopLoss(new BigDecimal("1.0990"));
        when(positions.findByAccountIdAndBrokerServerAndTerminalIdAndActiveTrueOrderByPositionTicketAsc(
                "server:1", "server", "terminal")).thenReturn(List.of(position));
        when(specifications.findByAccountIdOrderByCapturedAtDesc("server:1")).thenReturn(List.of(spec));

        var risk = service.assess(
                proposal(), account, snapshot, spec, market(), availableNews(), now);

        assertFalse(risk.approved());
        assertTrue(risk.explanation().contains("Aggregate open risk"));
    }

    @Test
    void emergencyStopRejectsAllNewRisk() {
        botControl.emergencyStop();

        var risk = service.assess(
                proposal(), account, snapshot, spec, market(), availableNews(), now);

        assertFalse(risk.approved());
        assertTrue(risk.explanation().contains("Emergency stop"));
    }

    @Test
    void unavailableNewsFailsClosedByDefault() {
        var assessment = new NewsAnalysisService.Assessment(
                "UNAVAILABLE", false, "news unavailable", List.of());

        var risk = service.assess(
                proposal(), account, snapshot, spec, market(), assessment, now);

        assertFalse(risk.approved());
        assertTrue(risk.explanation().contains("news unavailable"));
    }

    @Test
    void rejectsConfiguredMinimumWhenPercentageLimitCannotAllowIt() {
        AccountSnapshot smallSnapshot = accountSnapshot(100);
        when(accountSnapshots.findPeakEquity(anyString(), anyString(), any(), any()))
                .thenReturn(new BigDecimal("100"));
        when(accountSnapshots.findAllTimePeakEquity(anyString(), anyString(), any()))
                .thenReturn(new BigDecimal("100"));

        var risk = service.assess(
                proposal(), account, smallSnapshot, spec, market(), availableNews(), now);

        assertFalse(risk.approved());
        assertTrue(risk.explanation().contains("USD_RISK_CONFLICT"));
        assertEquals(0, risk.dollarRiskDetails().permittedRiskUsd()
                .compareTo(new BigDecimal("0.25")));
    }

    @Test
    void permitsEnhancedRiskOnlyForStrongValidatedStrategyResults() {
        TradeProposal strongProposal = new TradeProposal(
                "TREND_FOLLOWING", "EURUSD", "EURUSD.a", "M15", "BUY",
                "Trend aligned", new BigDecimal("1.1000"), new BigDecimal("1.0990"),
                new BigDecimal("1.1020"), new BigDecimal("2"),
                new BigDecimal("0.95"), Map.of(), "test", now, now.minusSeconds(60));
        List<StrategyPerformanceSample> samples = java.util.stream.IntStream.rangeClosed(1, 20)
                .mapToObj(index -> new StrategyPerformanceSample(
                        "TREND_FOLLOWING", index, new BigDecimal("1.00")))
                .toList();
        when(closedTrades.findStrategyPerformanceSamples(
                eq("server:1"), eq("server"), eq("terminal"), any(Instant.class), eq(now)))
                .thenReturn(samples);

        var risk = service.assess(
                strongProposal, account, snapshot, spec, market(), availableNews(), now);

        assertTrue(risk.approved(), risk.explanation());
        assertEquals("ENHANCED_VALIDATED", risk.dollarRiskDetails().selectedRiskLevel());
        assertEquals(0, risk.dollarRiskDetails().selectedRiskUsd().compareTo(new BigDecimal("2.00")));
        assertTrue(risk.dollarRiskDetails().actualRiskUsd()
                .compareTo(new BigDecimal("2.00")) <= 0);
    }

    @Test
    void doesNotBlockTradingOrEnhanceDollarRiskDuringConsecutiveLosses() {
        List<Mt5ClosedTrade> losses = java.util.stream.IntStream.range(0, 3)
                .mapToObj(ignored -> {
                    Mt5ClosedTrade loss = new Mt5ClosedTrade();
                    loss.setRealizedPnl(new BigDecimal("-1"));
                    return loss;
                })
                .toList();
        when(closedTrades.findTop100ByAccountIdAndBrokerServerAndTerminalIdOrderByClosedAtDesc(
                "server:1", "server", "terminal")).thenReturn(losses);
        TradeProposal strongProposal = new TradeProposal(
                "TREND_FOLLOWING", "EURUSD", "EURUSD.a", "M15", "BUY",
                "Trend aligned", new BigDecimal("1.1000"), new BigDecimal("1.0990"),
                new BigDecimal("1.1020"), new BigDecimal("2"),
                new BigDecimal("0.95"), Map.of(), "test", now, now.minusSeconds(60));

        var risk = service.assess(
                strongProposal, account, snapshot, spec, market(), availableNews(), now);

        assertTrue(risk.approved(), risk.explanation());
        assertEquals("BASE", risk.dollarRiskDetails().selectedRiskLevel());
        assertEquals(0, risk.dollarRiskDetails().selectedRiskUsd().compareTo(new BigDecimal("0.50")));
    }

    private static RiskPolicyProperties policy() {
        return new RiskPolicyProperties(
                new BigDecimal("0.0025"),
                new BigDecimal("1.5"),
                new BigDecimal("0.01"),
                new BigDecimal("0.05"),
                new BigDecimal("0.10"),
                2,
                new BigDecimal("0.02"),
                new BigDecimal("3"),
                new BigDecimal("30"),
                new BigDecimal("5"),
                new BigDecimal("0.25"),
                3,
                120, 30, 15, 30, 30, 3600, 30, 30, true,
                new BigDecimal("0.50"), new BigDecimal("2.00"));
    }

    private static LiveRiskPolicyProperties livePolicy() {
        return new LiveRiskPolicyProperties(
                new BigDecimal("0.001"), new BigDecimal("1.5"),
                new BigDecimal("0.005"), new BigDecimal("0.01"),
                new BigDecimal("0.05"), 1, new BigDecimal("0.001"),
                new BigDecimal("1"), new BigDecimal("20"), new BigDecimal("3"),
                new BigDecimal("0.5"), 2,
                new BigDecimal("0.50"), new BigDecimal("2.00"));
    }

    private AccountProfile demoAccount() {
        AccountProfile value = new AccountProfile();
        value.setId("server:1");
        value.setBrokerServer("server");
        value.setAccountLogin("1");
        value.setAccountCurrency("USD");
        value.setAccountType("DEMO");
        value.setAccountTradeMode(0);
        value.setTradingAllowed(true);
        value.setActive(true);
        value.setConnected(true);
        value.setTerminalId("terminal");
        value.setLeverage(100L);
        value.setLastSeenAt(now);
        value.setLastPositionSnapshotAt(now);
        return value;
    }

    private AccountSnapshot accountSnapshot(double equity) {
        AccountSnapshot value = new AccountSnapshot();
        value.setBrokerServer("server");
        value.setAccountLogin("1");
        value.setAccountCurrency("USD");
        value.setAccountType("DEMO");
        value.setAccountTradeMode(0);
        value.setAccountConnected(true);
        value.setTerminalId("terminal");
        value.setTradingAllowed(true);
        value.setEquity(BigDecimal.valueOf(equity));
        value.setFreeMargin(new BigDecimal("5000"));
        value.setCapturedAt(now);
        return value;
    }

    private SymbolSpecification symbolSpec() {
        SymbolSpecification value = new SymbolSpecification();
        value.setAccountId("server:1");
        value.setBrokerServer("server");
        value.setSymbol("EURUSD.a");
        value.setCanonicalSymbol("EURUSD");
        value.setDigits(5);
        value.setTickSize(new BigDecimal("0.0001"));
        value.setTickValue(BigDecimal.ONE);
        value.setContractSize(new BigDecimal("100000"));
        value.setMinimumVolume(new BigDecimal("0.01"));
        value.setMaximumVolume(new BigDecimal("100"));
        value.setVolumeStep(new BigDecimal("0.01"));
        value.setTradeAllowed(true);
        value.setMarginInitial(new BigDecimal("1000"));
        value.setCapturedAt(now);
        return value;
    }

    private Mt5ClosedTradeSync sync() {
        Mt5ClosedTradeSync value = new Mt5ClosedTradeSync();
        value.setSyncedAt(now);
        return value;
    }

    private TradeProposal proposal() {
        return new TradeProposal(
                "TREND_FOLLOWING", "EURUSD", "EURUSD.a", "M15", "BUY",
                "Trend aligned", new BigDecimal("1.1000"), new BigDecimal("1.0990"),
                new BigDecimal("1.1020"), new BigDecimal("2"),
                new BigDecimal("0.8"), Map.of(), "test", now, now.minusSeconds(60));
    }

    private MarketAnalysisContext market() {
        return new MarketAnalysisContext(
                "EURUSD", "EURUSD.a", new BigDecimal("1.1000"), new BigDecimal("1.1002"),
                new BigDecimal("0.0001"), 5, new BigDecimal("2"), Map.of(), now, now);
    }

    private NewsAnalysisService.Assessment availableNews() {
        return new NewsAnalysisService.Assessment("AVAILABLE", true, "No relevant news", List.of());
    }
}
