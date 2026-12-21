package com.forexbot.service;

import com.forexbot.dto.Mt5ClosedTradeItem;
import com.forexbot.dto.Mt5ClosedTradesRequest;
import com.forexbot.dto.Mt5ClosedTradesResponse;
import com.forexbot.entity.AccountProfile;
import com.forexbot.entity.Mt5ClosedTrade;
import com.forexbot.entity.Mt5ClosedTradeSync;
import com.forexbot.repository.AccountProfileRepository;
import com.forexbot.repository.Mt5ClosedTradeRepository;
import com.forexbot.repository.Mt5ClosedTradeSyncRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class Mt5ClosedTradeService {
    private static final Duration MAX_HEARTBEAT_AGE = Duration.ofSeconds(30);
    private static final Set<String> SUPPORTED_SYMBOLS =
            Set.of("EURUSD", "GBPUSD", "USDJPY", "USDCHF", "AUDUSD", "USDCAD",
                    "NZDUSD", "EURJPY", "GBPJPY", "EURGBP");

    private final AccountProfileRepository accountRepository;
    private final Mt5ClosedTradeRepository tradeRepository;
    private final Mt5ClosedTradeSyncRepository syncRepository;
    private final BrokerTimeZoneDiscovery brokerTimeZones;

    public Mt5ClosedTradeService(
            AccountProfileRepository accountRepository,
            Mt5ClosedTradeRepository tradeRepository,
            Mt5ClosedTradeSyncRepository syncRepository,
            BrokerTimeZoneDiscovery brokerTimeZones) {
        this.accountRepository = accountRepository;
        this.tradeRepository = tradeRepository;
        this.syncRepository = syncRepository;
        this.brokerTimeZones = brokerTimeZones;
    }

    @Transactional
    public Mt5ClosedTradesResponse ingest(Mt5ClosedTradesRequest request) {
        Instant now = Instant.now();
        AccountProfile account = accountRepository.findById(request.accountId())
                .filter(profile -> isVerifiedDemo(profile, request.terminalId(), now))
                .filter(profile -> request.brokerServer().equals(profile.getBrokerServer()))
                .orElseThrow(() -> new IllegalArgumentException(
                        "Closed-trade history requires the active, fresh, verified trading terminal"));

        brokerTimeZones.recordObservation(
                request.brokerServer(), account.getBrokerName(), account.getAccountCurrency(),
                request.serverUtcOffsetSeconds(), now, null);
        for (Mt5ClosedTradeItem item : request.trades()) {
            saveTrade(request, item, now);
        }

        Mt5ClosedTradeSync sync = syncRepository
                .findByAccountIdAndBrokerServerAndTerminalId(
                        request.accountId(), request.brokerServer(), request.terminalId())
                .orElseGet(Mt5ClosedTradeSync::new);
        if (sync.getId() == null) {
            sync.setId(UUID.randomUUID());
            sync.setAccountId(account.getId());
            sync.setBrokerServer(request.brokerServer());
            sync.setTerminalId(request.terminalId());
        }
        sync.setSyncedAt(now);
        syncRepository.save(sync);
        return new Mt5ClosedTradesResponse(request.trades().size(), now);
    }

    private void saveTrade(Mt5ClosedTradesRequest request, Mt5ClosedTradeItem item, Instant receivedAt) {
        String canonicalSymbol = canonicalSymbol(item.symbol());
        LocalDateTime sourceTime = LocalDateTime.parse(item.sourceTimeLocal());
        BrokerTimeZoneDiscovery.ResolvedTime resolved = brokerTimeZones.resolve(
                request.brokerServer(), item.sourceTimeZone(), sourceTime,
                request.serverUtcOffsetSeconds() == null
                        ? null : request.serverUtcOffsetSeconds().longValue());
        Instant closedAt = resolved.instant();
        if (closedAt.isAfter(receivedAt.plusSeconds(30))
                || closedAt.isBefore(receivedAt.minus(Duration.ofDays(365)))) {
            throw new IllegalArgumentException("Closed-trade time is outside the accepted history window");
        }
        if (item.realizedPnl().abs().compareTo(new java.math.BigDecimal("1000000000")) > 0) {
            throw new IllegalArgumentException("Closed-trade P&L is outside the accepted range");
        }

        Mt5ClosedTrade existing = tradeRepository
                .findByAccountIdAndBrokerServerAndTerminalIdAndDealTicket(
                        request.accountId(), request.brokerServer(), request.terminalId(), item.dealTicket())
                .orElse(null);
        if (existing != null) {
            boolean identical = existing.getPositionIdentifier() == item.positionIdentifier()
                    && existing.getSymbol().equals(item.symbol())
                    && existing.getRealizedPnl().compareTo(item.realizedPnl()) == 0
                    && existing.getClosedAt().equals(closedAt)
                    && existing.getSourceTimeLocal().equals(sourceTime)
                    && existing.getSourceTimeZone().equals(resolved.zoneLabel());
            if (!identical) {
                throw new IllegalStateException("Conflicting closed-trade report for a broker deal ticket");
            }
            return;
        }

        Mt5ClosedTrade trade = new Mt5ClosedTrade();
        trade.setId(UUID.randomUUID());
        trade.setAccountId(request.accountId());
        trade.setBrokerServer(request.brokerServer());
        trade.setTerminalId(request.terminalId());
        trade.setDealTicket(item.dealTicket());
        trade.setPositionIdentifier(item.positionIdentifier());
        trade.setSymbol(item.symbol());
        trade.setRealizedPnl(item.realizedPnl());
        trade.setClosedAt(closedAt);
        trade.setSourceTimeLocal(sourceTime);
        trade.setSourceTimeZone(resolved.zoneLabel());
        trade.setTimezoneConfidence(resolved.confidence());
        trade.setReceivedAt(receivedAt);
        tradeRepository.save(trade);
    }

    private boolean isVerifiedDemo(AccountProfile profile, String terminalId, Instant now) {
        Duration heartbeatAge = profile.getLastSeenAt() == null
                ? null : Duration.between(profile.getLastSeenAt(), now);
        return Boolean.TRUE.equals(profile.getActive())
                && Boolean.TRUE.equals(profile.getConnected())
                && Boolean.TRUE.equals(profile.getTradingAllowed())
                && Set.of("DEMO", "LIVE", "CONTEST").contains(profile.getAccountType())
                && terminalId != null && !terminalId.isBlank()
                && terminalId.equals(profile.getTerminalId())
                && heartbeatAge != null && !heartbeatAge.isNegative()
                && heartbeatAge.compareTo(MAX_HEARTBEAT_AGE) <= 0;
    }

    private String canonicalSymbol(String brokerSymbol) {
        String normalized = brokerSymbol.toUpperCase(Locale.ROOT);
        String found = null;
        for (String supported : SUPPORTED_SYMBOLS) {
            int match = normalized.indexOf(supported);
            if (match >= 0) {
                if (normalized.indexOf(supported, match + 1) >= 0 || found != null) {
                    throw new IllegalArgumentException("Closed-trade symbol mapping is ambiguous");
                }
                found = supported;
            }
        }
        if (found == null) {
            throw new IllegalArgumentException("Unsupported closed-trade symbol");
        }
        return found;
    }
}
