package com.forexbot.service;

import com.forexbot.dto.Mt5CandleRequest;
import com.forexbot.dto.Mt5CandleBatchRequest;
import com.forexbot.dto.Mt5CandleItem;
import com.forexbot.entity.AccountProfile;
import com.forexbot.entity.MarketCandle;
import com.forexbot.entity.MarketTick;
import com.forexbot.repository.AccountProfileRepository;
import com.forexbot.repository.MarketCandleRepository;
import com.forexbot.repository.MarketTickRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class MarketDataServiceTest {
    private final MarketCandleRepository candleRepository = mock(MarketCandleRepository.class);
    private final MarketTickRepository tickRepository = mock(MarketTickRepository.class);
    private final AccountProfileRepository accountRepository = mock(AccountProfileRepository.class);
    private final Mt5AccountIdentityService identityService =
            new Mt5AccountIdentityService(accountRepository);
    private final MarketDataService service =
            new MarketDataService(candleRepository, tickRepository, identityService,
                    new BrokerTimeZoneDiscovery("", null));

    @Test
    void storesOnlyValidClosedCandleForActiveAccount() {
        AccountProfile account = new AccountProfile();
        account.setId("broker:123");
        account.setAccountLogin("123");
        account.setActive(true);
        account.setConnected(true);
        account.setBrokerServer("broker");
        when(accountRepository.findById("broker:123")).thenReturn(Optional.of(account));
        when(accountRepository.findFirstByActiveTrueAndConnectedTrue()).thenReturn(Optional.of(account));
        when(candleRepository.findByAccountIdAndSymbolAndTimeframeAndCandleTime(
                eq("broker:123"), eq("EURUSD"), eq("M1"), any())).thenReturn(Optional.empty());
        when(candleRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        long closedCandleEpoch = Instant.now().minusSeconds(60).getEpochSecond();

        var saved = service.saveClosedCandle(new Mt5CandleRequest(
                "broker:123", "broker", "EURUSD.a", "M1", closedCandleEpoch, null, null,
                1.1000, 1.1010, 1.0990, 1.1005, 120, 0));

        assertEquals("EURUSD", saved.getSymbol());
        assertEquals("M1", saved.getTimeframe());
        assertEquals("1.1005", saved.getClose().toPlainString());
    }

    @Test
    void rejectsImpossibleOhlcBeforePersistence() {
        AccountProfile account = new AccountProfile();
        account.setId("broker:123");
        account.setAccountLogin("123");
        account.setActive(true);
        account.setConnected(true);
        account.setBrokerServer("broker");
        when(accountRepository.findById("broker:123")).thenReturn(Optional.of(account));
        when(accountRepository.findFirstByActiveTrueAndConnectedTrue()).thenReturn(Optional.of(account));

        assertThrows(IllegalArgumentException.class, () -> service.saveClosedCandle(
                new Mt5CandleRequest(
                        "broker:123", "broker", "EURUSD", "M1",
                        Instant.now().minusSeconds(60).getEpochSecond(), null, null,
                        1.1000, 1.0990, 1.0980, 1.1005, 100, 0)));
        verifyNoInteractions(candleRepository);
    }

    @Test
    void acceptsM30AndD1CandleContracts() {
        AccountProfile account = new AccountProfile();
        account.setId("broker:123");
        account.setAccountLogin("123");
        account.setActive(true);
        account.setConnected(true);
        account.setBrokerServer("broker");
        when(accountRepository.findById("broker:123")).thenReturn(Optional.of(account));
        when(accountRepository.findFirstByActiveTrueAndConnectedTrue()).thenReturn(Optional.of(account));
        when(candleRepository.findByAccountIdAndSymbolAndTimeframeAndCandleTime(
                eq("broker:123"), eq("EURUSD"), any(), any())).thenReturn(Optional.empty());
        when(candleRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        Instant now = Instant.now();

        var m30 = service.saveClosedCandle(new Mt5CandleRequest(
                "broker:123", "broker", "EURUSD", "M30",
                now.minusSeconds(1800).getEpochSecond(), null, null,
                1.1, 1.2, 1.0, 1.15, 100, 0));
        var d1 = service.saveClosedCandle(new Mt5CandleRequest(
                "broker:123", "broker", "EURUSD", "D1",
                now.minusSeconds(86400).getEpochSecond(), null, null,
                1.1, 1.2, 1.0, 1.15, 100, 0));

        assertEquals("M30", m30.getTimeframe());
        assertEquals("D1", d1.getTimeframe());
    }

    @Test
    void storesCandleHistoryBatchUnderOneVerifiedAccount() {
        AccountProfile account = new AccountProfile();
        account.setId("broker:123");
        account.setAccountLogin("123");
        account.setActive(true);
        account.setConnected(true);
        account.setBrokerServer("broker");
        when(accountRepository.findById("broker:123")).thenReturn(Optional.of(account));
        when(accountRepository.findFirstByActiveTrueAndConnectedTrue()).thenReturn(Optional.of(account));
        when(candleRepository.findByAccountIdAndSymbolAndTimeframeAndCandleTime(
                eq("broker:123"), eq("EURUSD"), eq("M1"), any())).thenReturn(Optional.empty());
        when(candleRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        Instant now = Instant.now();
        Mt5CandleBatchRequest batch = new Mt5CandleBatchRequest(
                "broker:123",
                "broker",
                java.util.List.of(
                        new Mt5CandleItem("EURUSD.a", "EURUSD", "M1",
                                now.minusSeconds(120).getEpochSecond(), null, null,
                                1.1, 1.2, 1.0, 1.15, 100, 0),
                        new Mt5CandleItem("EURUSD.a", "EURUSD", "M1",
                                now.minusSeconds(60).getEpochSecond(), null, null,
                                1.1, 1.2, 1.0, 1.15, 110, 0)));

        assertEquals(2, service.saveClosedCandleBatch(batch));
        verify(candleRepository, times(2)).save(any());
    }

    @Test
    void rejectsBatchLargerThanTheBoundedHistoryWindow() {
        java.util.List<Mt5CandleItem> candles = java.util.Collections.nCopies(
                201,
                new Mt5CandleItem("EURUSD", "EURUSD", "M1", 1L, null, null,
                        1.1, 1.2, 1.0, 1.15, 1, 0));

        assertThrows(IllegalArgumentException.class, () -> service.saveClosedCandleBatch(
                new Mt5CandleBatchRequest("broker:123", "broker", candles)));
        verifyNoInteractions(accountRepository, candleRepository);
    }

    @Test
    void rejectsBatchWhenCanonicalSymbolDoesNotMatchBrokerSymbol() {
        AccountProfile account = new AccountProfile();
        account.setId("broker:123");
        account.setAccountLogin("123");
        account.setActive(true);
        account.setConnected(true);
        account.setBrokerServer("broker");
        when(accountRepository.findById("broker:123")).thenReturn(Optional.of(account));
        when(accountRepository.findFirstByActiveTrueAndConnectedTrue()).thenReturn(Optional.of(account));
        Mt5CandleBatchRequest batch = new Mt5CandleBatchRequest(
                "broker:123",
                "broker",
                java.util.List.of(new Mt5CandleItem(
                        "EURUSD.a", "GBPUSD", "M1",
                        Instant.now().minusSeconds(60).getEpochSecond(), null, null,
                        1.1, 1.2, 1.0, 1.15, 100, 0)));

        assertThrows(IllegalArgumentException.class, () -> service.saveClosedCandleBatch(batch));
        verify(candleRepository, never()).save(any());
    }

    @Test
    void rejectsDuplicateCanonicalCandlesBeforePersistence() {
        AccountProfile account = new AccountProfile();
        account.setId("broker:123");
        account.setAccountLogin("123");
        account.setActive(true);
        account.setConnected(true);
        account.setBrokerServer("broker");
        when(accountRepository.findById("broker:123")).thenReturn(Optional.of(account));
        when(accountRepository.findFirstByActiveTrueAndConnectedTrue()).thenReturn(Optional.of(account));
        long candleEpoch = Instant.now().minusSeconds(120).getEpochSecond();
        Mt5CandleItem candle = new Mt5CandleItem(
                "EURUSD.a", "EURUSD", "M1", candleEpoch, null, null,
                1.1, 1.2, 1.0, 1.15, 100, 0);
        Mt5CandleBatchRequest batch = new Mt5CandleBatchRequest(
                "broker:123", "broker", java.util.List.of(candle, candle));

        assertThrows(IllegalArgumentException.class, () -> service.saveClosedCandleBatch(batch));
        verify(candleRepository, never()).save(any());
    }

    @Test
    void rejectsCandleThatHasNotClosedYet() {
        AccountProfile account = new AccountProfile();
        account.setId("broker:123");
        account.setAccountLogin("123");
        account.setActive(true);
        account.setConnected(true);
        account.setBrokerServer("broker");
        when(accountRepository.findById("broker:123")).thenReturn(Optional.of(account));
        when(accountRepository.findFirstByActiveTrueAndConnectedTrue()).thenReturn(Optional.of(account));

        assertThrows(IllegalArgumentException.class, () -> service.saveClosedCandle(
                new Mt5CandleRequest(
                        "broker:123", "broker", "EURUSD", "M1",
                        Instant.now().minusSeconds(10).getEpochSecond(), null, null,
                        1.1, 1.2, 1.0, 1.15, 100, 0)));
        verifyNoInteractions(candleRepository);
    }

    @Test
    void reportsReliableOnlyWhenFreshTickAndCandleAreAvailable() {
        AccountProfile account = new AccountProfile();
        account.setId("broker:123");
        account.setAccountLogin("123");
        account.setActive(true);
        account.setConnected(true);
        account.setBrokerServer("broker");
        when(accountRepository.findById("broker:123")).thenReturn(Optional.of(account));
        when(accountRepository.findFirstByActiveTrueAndConnectedTrue()).thenReturn(Optional.of(account));
        Instant now = Instant.now();
        MarketTick tick = new MarketTick();
        tick.setReceivedAt(now.minusSeconds(1));
        tick.setSourceTime(now.minusSeconds(1));
        MarketCandle candle = new MarketCandle();
        candle.setCandleTime(now.minusSeconds(60));
        when(tickRepository.findTopByAccountIdAndSymbolOrderBySourceTimeDesc(
                "broker:123", "EURUSD")).thenReturn(Optional.of(tick));
        when(candleRepository.findTopByAccountIdAndSymbolAndTimeframeOrderByCandleTimeDesc(
                "broker:123", "EURUSD", "M1")).thenReturn(Optional.of(candle));

        assertEquals("RELIABLE", service.getQuality("broker:123", "EURUSD", "M1").status());

        when(candleRepository.findTopByAccountIdAndSymbolAndTimeframeOrderByCandleTimeDesc(
                "broker:123", "EURUSD", "M1")).thenReturn(Optional.empty());
        assertEquals("DEGRADED", service.getQuality("broker:123", "EURUSD", "M1").status());
    }

    @Test
    void rejectsCandlesFromAnInactiveAccount() {
        AccountProfile account = new AccountProfile();
        account.setId("broker:123");
        account.setAccountLogin("123");
        account.setActive(false);
        account.setConnected(true);
        account.setBrokerServer("broker");
        when(accountRepository.findById("broker:123")).thenReturn(Optional.of(account));
        when(accountRepository.findFirstByActiveTrueAndConnectedTrue()).thenReturn(Optional.of(account));

        assertThrows(IllegalArgumentException.class, () -> service.saveClosedCandle(
                new Mt5CandleRequest(
                        "broker:123", "broker", "EURUSD", "M1",
                        Instant.now().minusSeconds(60).getEpochSecond(), null, null,
                        1.1, 1.2, 1.0, 1.15, 100, 0)));
        verifyNoInteractions(candleRepository);
    }

    @Test
    void convertsBrokerLocalCandleTimesUsingConfiguredDstRules() {
        MarketDataService zonedService =
                new MarketDataService(candleRepository, tickRepository, identityService,
                        new BrokerTimeZoneDiscovery("broker=Europe/Berlin", null));
        AccountProfile account = new AccountProfile();
        account.setId("broker:123");
        account.setAccountLogin("123");
        account.setActive(true);
        account.setConnected(true);
        account.setBrokerServer("broker");
        when(accountRepository.findById("broker:123")).thenReturn(Optional.of(account));
        when(accountRepository.findFirstByActiveTrueAndConnectedTrue()).thenReturn(Optional.of(account));
        when(candleRepository.findByAccountIdAndSymbolAndTimeframeAndCandleTime(
                eq("broker:123"), eq("EURUSD"), eq("H1"), any())).thenReturn(Optional.empty());
        when(candleRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var saved = zonedService.saveClosedCandle(new Mt5CandleRequest(
                "broker:123", "broker", "EURUSD", "H1", null,
                "2026-01-15T12:00:00", "Europe/Berlin",
                1.1, 1.2, 1.0, 1.15, 100, 0));

        assertEquals(Instant.parse("2026-01-15T11:00:00Z"), saved.getCandleTime());
        assertEquals(LocalDateTime.parse("2026-01-15T12:00:00"), saved.getSourceTimeLocal());
        assertEquals("Europe/Berlin", saved.getSourceTimeZone());
        assertNotNull(saved.getReceivedAt());
    }

    @Test
    void rejectsAmbiguousBrokerLocalTimeDuringDstFallback() {
        MarketDataService zonedService =
                new MarketDataService(candleRepository, tickRepository, identityService,
                        new BrokerTimeZoneDiscovery("broker=Europe/Berlin", null));
        AccountProfile account = new AccountProfile();
        account.setId("broker:123");
        account.setAccountLogin("123");
        account.setActive(true);
        account.setConnected(true);
        account.setBrokerServer("broker");
        when(accountRepository.findById("broker:123")).thenReturn(Optional.of(account));
        when(accountRepository.findFirstByActiveTrueAndConnectedTrue()).thenReturn(Optional.of(account));

        assertThrows(IllegalArgumentException.class, () -> zonedService.saveClosedCandle(
                new Mt5CandleRequest(
                        "broker:123", "broker", "EURUSD", "M1", null,
                        "2026-10-25T02:30:00", "Europe/Berlin",
                        1.1, 1.2, 1.0, 1.15, 100, 0)));
        verifyNoInteractions(candleRepository);
    }
}
