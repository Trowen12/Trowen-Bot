package com.forexbot.service;

import com.forexbot.dto.Mt5ClosedTradeItem;
import com.forexbot.dto.Mt5ClosedTradesRequest;
import com.forexbot.entity.AccountProfile;
import com.forexbot.entity.Mt5ClosedTrade;
import com.forexbot.repository.AccountProfileRepository;
import com.forexbot.repository.Mt5ClosedTradeRepository;
import com.forexbot.repository.Mt5ClosedTradeSyncRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class Mt5ClosedTradeServiceTest {
    private final AccountProfileRepository accounts = mock(AccountProfileRepository.class);
    private final Mt5ClosedTradeRepository trades = mock(Mt5ClosedTradeRepository.class);
    private final Mt5ClosedTradeSyncRepository syncs = mock(Mt5ClosedTradeSyncRepository.class);
    private final Mt5ClosedTradeService service =
            new Mt5ClosedTradeService(accounts, trades, syncs,
                    new BrokerTimeZoneDiscovery("server=Europe/Berlin", null));

    @Test
    void persistsClosedDemoDealsUsingConfiguredBrokerTimezone() {
        when(accounts.findById("server:1")).thenReturn(Optional.of(demoAccount()));
        when(trades.findByAccountIdAndBrokerServerAndTerminalIdAndDealTicket(
                "server:1", "server", "terminal", 91L)).thenReturn(Optional.empty());
        when(trades.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(syncs.findByAccountIdAndBrokerServerAndTerminalId(
                "server:1", "server", "terminal")).thenReturn(Optional.empty());
        when(syncs.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        LocalDateTime sourceTime = LocalDateTime.now(ZoneId.of("Europe/Berlin")).minusMinutes(1);
        var request = new Mt5ClosedTradesRequest(
                "server:1", "server", "terminal",
                List.of(new Mt5ClosedTradeItem(
                        91, 123, "EURUSD.a", new BigDecimal("-12.50"),
                        sourceTime.toString(), "Europe/Berlin")));

        var response = service.ingest(request);

        assertEquals(1, response.acceptedTrades());
        verify(trades).save(argThat(trade ->
                trade.getDealTicket() == 91
                        && trade.getRealizedPnl().compareTo(new BigDecimal("-12.50")) == 0
                        && trade.getClosedAt().isBefore(Instant.now())
                        && trade.getSourceTimeZone().equals("Europe/Berlin")));
        verify(syncs).save(any());
    }

    @Test
    void rejectsWrongTerminalAndAmbiguousBrokerLocalTimes() {
        when(accounts.findById("server:1")).thenReturn(Optional.of(demoAccount()));
        assertThrows(IllegalArgumentException.class, () -> service.ingest(
                new Mt5ClosedTradesRequest("server:1", "server", "other-terminal", List.of())));
        verifyNoInteractions(trades, syncs);

        when(accounts.findById("server:1")).thenReturn(Optional.of(demoAccount()));
        assertThrows(IllegalArgumentException.class, () -> service.ingest(
                new Mt5ClosedTradesRequest(
                        "server:1", "server", "terminal",
                        List.of(new Mt5ClosedTradeItem(
                                92, 123, "EURUSD", BigDecimal.ONE,
                                "2026-10-25T02:30:00", "Europe/Berlin")))));
    }

    @Test
    void identicalBrokerDealReportsAreIdempotent() {
        when(accounts.findById("server:1")).thenReturn(Optional.of(demoAccount()));
        LocalDateTime sourceTime = LocalDateTime.now(ZoneId.of("Europe/Berlin")).minusMinutes(1);
        Mt5ClosedTrade existing = new Mt5ClosedTrade();
        existing.setPositionIdentifier(123);
        existing.setSymbol("EURUSD.a");
        existing.setRealizedPnl(new BigDecimal("-12.50"));
        existing.setClosedAt(sourceTime.atZone(ZoneId.of("Europe/Berlin")).toInstant());
        existing.setSourceTimeLocal(sourceTime);
        existing.setSourceTimeZone("Europe/Berlin");
        existing.setDealTicket(91);
        when(trades.findByAccountIdAndBrokerServerAndTerminalIdAndDealTicket(
                "server:1", "server", "terminal", 91L)).thenReturn(Optional.of(existing));
        when(syncs.findByAccountIdAndBrokerServerAndTerminalId(
                "server:1", "server", "terminal")).thenReturn(Optional.empty());
        when(syncs.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var request = new Mt5ClosedTradesRequest(
                "server:1", "server", "terminal",
                List.of(new Mt5ClosedTradeItem(
                        91, 123, "EURUSD.a", new BigDecimal("-12.50"),
                        sourceTime.toString(), "Europe/Berlin")));

        service.ingest(request);

        verify(trades, never()).save(any());
    }

    private AccountProfile demoAccount() {
        AccountProfile account = new AccountProfile();
        account.setId("server:1");
        account.setBrokerServer("server");
        account.setAccountType("DEMO");
        account.setAccountTradeMode(0);
        account.setTradingAllowed(true);
        account.setActive(true);
        account.setConnected(true);
        account.setTerminalId("terminal");
        account.setLastSeenAt(Instant.now());
        return account;
    }
}
