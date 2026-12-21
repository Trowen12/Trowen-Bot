package com.forexbot.service;

import com.forexbot.dto.Mt5CandleRequest;
import com.forexbot.dto.Mt5CandleBatchRequest;
import com.forexbot.dto.Mt5CandleItem;
import com.forexbot.entity.MarketCandle;
import com.forexbot.entity.MarketTick;
import com.forexbot.repository.MarketCandleRepository;
import com.forexbot.repository.MarketTickRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.HashSet;

@Service
public class MarketDataService {
    private static final Set<String> TIMEFRAMES =
            Set.of("M1", "M5", "M15", "M30", "H1", "H4", "D1");
    private static final Set<String> SUPPORTED_SYMBOLS =
            Set.of("EURUSD", "GBPUSD", "USDJPY", "USDCHF", "AUDUSD", "USDCAD",
                    "NZDUSD", "EURJPY", "GBPJPY", "EURGBP");
    private final MarketCandleRepository candleRepository;
    private final MarketTickRepository tickRepository;
    private final Mt5AccountIdentityService accountIdentityService;
    private final BrokerTimeZoneDiscovery brokerTimeZones;

    public MarketDataService(MarketCandleRepository candleRepository,
                             MarketTickRepository tickRepository,
                             Mt5AccountIdentityService accountIdentityService,
                             BrokerTimeZoneDiscovery brokerTimeZones) {
        this.candleRepository = candleRepository;
        this.tickRepository = tickRepository;
        this.accountIdentityService = accountIdentityService;
        this.brokerTimeZones = brokerTimeZones;
    }

    @Transactional
    public MarketCandle saveClosedCandle(Mt5CandleRequest request) {
        requireActiveAccount(request.accountId(), request.brokerServer());
        Instant receivedAt = Instant.now();
        recordObservation(request.brokerServer(), request.serverUtcOffsetSeconds());
        BrokerTimeZoneDiscovery.ResolvedTime resolved = resolveCandleTime(
                request.brokerServer(),
                request.candleTimeEpochSeconds(),
                request.sourceTimeLocal(),
                request.sourceTimeZone(),
                request.serverUtcOffsetSeconds());
        return saveCandle(
                request.accountId(),
                request.brokerServer(),
                resolveCanonicalSymbol(request.symbol(), null),
                request.timeframe(),
                resolved,
                request.sourceTimeLocal(),
                request.open(),
                request.high(),
                request.low(),
                request.close(),
                request.tickVolume(),
                request.realVolume(),
                receivedAt);
    }

    @Transactional
    public int saveClosedCandleBatch(Mt5CandleBatchRequest request) {
        if (request.candles() == null || request.candles().isEmpty()
                || request.candles().size() > 200) {
            throw new IllegalArgumentException("Candle batch must contain between 1 and 200 items");
        }
        requireActiveAccount(request.accountId(), request.brokerServer());
        Instant receivedAt = Instant.now();
        Long batchOffset = request.serverUtcOffsetSeconds() != null
                ? request.serverUtcOffsetSeconds()
                : request.candles().stream()
                        .map(Mt5CandleItem::serverUtcOffsetSeconds)
                        .filter(java.util.Objects::nonNull)
                        .findFirst()
                        .orElse(null);
        recordObservation(request.brokerServer(), batchOffset);
        Set<String> candleKeys = new HashSet<>();
        List<PreparedCandle> preparedCandles = new ArrayList<>(request.candles().size());
        for (Mt5CandleItem item : request.candles()) {
            String canonicalSymbol = resolveCanonicalSymbol(item.symbol(), item.canonicalSymbol());
            validateCandle(
                    item.timeframe(), item.open(), item.high(), item.low(), item.close(),
                    item.tickVolume(), item.realVolume());
            Long itemOffset = item.serverUtcOffsetSeconds() != null
                    ? item.serverUtcOffsetSeconds() : batchOffset;
            BrokerTimeZoneDiscovery.ResolvedTime resolved = resolveCandleTime(
                    request.brokerServer(), item.candleTimeEpochSeconds(),
                    item.sourceTimeLocal(), item.sourceTimeZone(), itemOffset);
            validateClosedCandle(resolved.instant(), item.timeframe(), receivedAt);
            String key = canonicalSymbol + "|" + item.timeframe() + "|" + resolved.instant();
            if (!candleKeys.add(key)) {
                throw new IllegalArgumentException("Candle batch contains duplicate symbol/timeframe timestamps");
            }
            preparedCandles.add(new PreparedCandle(item, canonicalSymbol, resolved));
        }
        for (PreparedCandle prepared : preparedCandles) {
            Mt5CandleItem item = prepared.item();
            saveCandle(
                    request.accountId(),
                    request.brokerServer(),
                    prepared.canonicalSymbol(),
                    item.timeframe(),
                    prepared.resolvedTime(),
                    item.sourceTimeLocal(),
                    item.open(),
                    item.high(),
                    item.low(),
                    item.close(),
                    item.tickVolume(),
                    item.realVolume(),
                    receivedAt);
        }
        return request.candles().size();
    }

    private MarketCandle saveCandle(
            String accountId,
            String brokerServer,
            String canonicalSymbol,
            String timeframe,
            BrokerTimeZoneDiscovery.ResolvedTime resolved,
            String sourceTimeLocalValue,
            double open,
            double high,
            double low,
            double close,
            long tickVolume,
            long realVolume,
            Instant receivedAt) {
        validateCandle(timeframe, open, high, low, close, tickVolume, realVolume);
        validateClosedCandle(resolved.instant(), timeframe, receivedAt);
        LocalDateTime sourceTimeLocal = null;
        String sourceTimeZone = resolved.zoneLabel();
        if (sourceTimeLocalValue != null) {
            sourceTimeLocal = LocalDateTime.parse(sourceTimeLocalValue);
        }
        MarketCandle candle = candleRepository
                .findByAccountIdAndSymbolAndTimeframeAndCandleTime(
                        accountId, canonicalSymbol, timeframe, resolved.instant())
                .orElseGet(MarketCandle::new);
        candle.setAccountId(accountId);
        candle.setBroker(brokerServer);
        candle.setSymbol(canonicalSymbol);
        candle.setTimeframe(timeframe);
        candle.setCandleTime(resolved.instant());
        candle.setSourceTimeLocal(sourceTimeLocal);
        candle.setSourceTimeZone(sourceTimeZone);
        candle.setTimezoneConfidence(resolved.confidence());
        candle.setReceivedAt(receivedAt);
        candle.setOpen(BigDecimal.valueOf(open));
        candle.setHigh(BigDecimal.valueOf(high));
        candle.setLow(BigDecimal.valueOf(low));
        candle.setClose(BigDecimal.valueOf(close));
        candle.setTickVolume(tickVolume);
        candle.setRealVolume(realVolume);
        return candleRepository.save(candle);
    }

    private BrokerTimeZoneDiscovery.ResolvedTime resolveCandleTime(
            String brokerServer,
            Long candleTimeEpochSeconds,
            String sourceTimeLocalValue,
            String sourceTimeZoneValue,
            Long observedOffsetSeconds) {
        if (sourceTimeLocalValue != null) {
            String suppliedZone = sourceTimeZoneValue == null
                    || BrokerTimeZoneDiscovery.UNSPECIFIED_ZONE.equalsIgnoreCase(sourceTimeZoneValue.trim())
                    ? null : sourceTimeZoneValue.trim();
            return brokerTimeZones.resolve(
                    brokerServer, suppliedZone, LocalDateTime.parse(sourceTimeLocalValue),
                    observedOffsetSeconds);
        }
        if (candleTimeEpochSeconds != null) {
            return new BrokerTimeZoneDiscovery.ResolvedTime(
                    Instant.ofEpochSecond(candleTimeEpochSeconds), "UTC", "HIGH");
        }
        throw new IllegalArgumentException("A candle source timestamp is required");
    }

    private void recordObservation(String brokerServer, Long offsetSeconds) {
        brokerTimeZones.recordObservation(
                brokerServer, null, null,
                offsetSeconds == null ? null : offsetSeconds.intValue(),
                null, null);
    }

    private String resolveCanonicalSymbol(String brokerSymbol, String requestedCanonicalSymbol) {
        String normalizedBrokerSymbol = brokerSymbol.trim().toUpperCase(Locale.ROOT);
        String matchedSymbol = null;
        for (String supportedSymbol : SUPPORTED_SYMBOLS) {
            int firstMatch = normalizedBrokerSymbol.indexOf(supportedSymbol);
            if (firstMatch < 0) {
                continue;
            }
            if (normalizedBrokerSymbol.indexOf(supportedSymbol, firstMatch + 1) >= 0
                    || matchedSymbol != null) {
                throw new IllegalArgumentException("Broker symbol maps ambiguously to supported pairs");
            }
            matchedSymbol = supportedSymbol;
        }
        String canonicalSymbol = requestedCanonicalSymbol == null
                ? matchedSymbol : requestedCanonicalSymbol.trim().toUpperCase(Locale.ROOT);
        if (canonicalSymbol == null || !SUPPORTED_SYMBOLS.contains(canonicalSymbol)
                || !canonicalSymbol.equals(matchedSymbol)) {
            throw new IllegalArgumentException("Broker symbol does not match a supported canonical pair");
        }
        return canonicalSymbol;
    }

    private void validateClosedCandle(Instant candleTime, String timeframe, Instant receivedAt) {
        long periodSeconds = timeframeSeconds(timeframe);
        if (candleTime.isAfter(receivedAt.plusSeconds(30))
                || candleTime.plusSeconds(periodSeconds).isAfter(receivedAt.plusSeconds(30))) {
            throw new IllegalArgumentException("Only closed candles with a valid source time may be ingested");
        }
    }

    private record PreparedCandle(
            Mt5CandleItem item,
            String canonicalSymbol,
            BrokerTimeZoneDiscovery.ResolvedTime resolvedTime) {}

    @Transactional(readOnly = true)
    public List<MarketCandle> getCandles(String accountId, String symbol, String timeframe) {
        requireActiveAccount(accountId);
        if (!TIMEFRAMES.contains(timeframe)) {
            throw new IllegalArgumentException("Unsupported timeframe");
        }
        return candleRepository
                .findTop500ByAccountIdAndSymbolAndTimeframeOrderByCandleTimeDesc(
                        accountId, symbol, timeframe);
    }

    @Transactional(readOnly = true)
    public MarketDataQuality getQuality(String accountId, String symbol, String timeframe) {
        requireActiveAccount(accountId);
        Instant now = Instant.now();
        MarketTick lastTick = tickRepository
                .findTopByAccountIdAndSymbolOrderBySourceTimeDesc(accountId, symbol)
                .orElse(null);
        MarketCandle lastCandle = candleRepository
                .findTopByAccountIdAndSymbolAndTimeframeOrderByCandleTimeDesc(
                        accountId, symbol, timeframe)
                .orElse(null);

        long candleMaxAge = timeframeSeconds(timeframe) * 3;
        Long tickAgeSeconds = lastTick == null || lastTick.getReceivedAt() == null
                ? null : Duration.between(lastTick.getReceivedAt(), now).toSeconds();
        Long candleAgeSeconds = lastCandle == null || lastCandle.getCandleTime() == null
                ? null : Duration.between(lastCandle.getCandleTime(), now).toSeconds();
        boolean tickFresh = tickAgeSeconds != null && tickAgeSeconds >= 0 && tickAgeSeconds <= 15;
        boolean candleFresh = candleAgeSeconds != null
                && candleAgeSeconds >= 0 && candleAgeSeconds <= candleMaxAge;

        boolean anyDataAvailable = lastTick != null || lastCandle != null;
        String status = tickFresh && candleFresh
                ? "RELIABLE" : anyDataAvailable ? "DEGRADED" : "UNRELIABLE";
        String reason = switch (status) {
            case "RELIABLE" ->
                    "Recent tick and closed candle are available; strategy eligibility still requires complete history";
            case "DEGRADED" ->
                    "Market data exists but is stale or incomplete; signal generation must remain disabled";
            default -> "No market data is available; signal generation must remain disabled";
        };
        return new MarketDataQuality(
                status,
                reason,
                lastTick == null ? null : lastTick.getReceivedAt(),
                lastCandle == null ? null : lastCandle.getCandleTime(),
                tickAgeSeconds
        );
    }

    private void validateCandle(
            String timeframe,
            double open,
            double high,
            double low,
            double close,
            long tickVolume,
            long realVolume) {
        if (!TIMEFRAMES.contains(timeframe)) {
            throw new IllegalArgumentException("Unsupported timeframe");
        }
        if (!Double.isFinite(open) || !Double.isFinite(high) || !Double.isFinite(low)
                || !Double.isFinite(close) || open <= 0 || high <= 0 || low <= 0 || close <= 0
                || tickVolume < 0 || realVolume < 0
                || high < Math.max(open, close)
                || low > Math.min(open, close)
                || high < low) {
            throw new IllegalArgumentException("Candle OHLC values are inconsistent");
        }
    }

    private long timeframeSeconds(String timeframe) {
        return switch (timeframe) {
            case "M1" -> 60;
            case "M5" -> 300;
            case "M15" -> 900;
            case "M30" -> 1800;
            case "H1" -> 3600;
            case "H4" -> 14400;
            case "D1" -> 86400;
            default -> throw new IllegalArgumentException("Unsupported timeframe");
        };
    }

    private void requireActiveAccount(String accountId) {
        accountIdentityService.requireActiveAccount(accountId);
    }

    private void requireActiveAccount(String accountId, String brokerServer) {
        accountIdentityService.requireActiveAccount(accountId, brokerServer);
    }

    public record MarketDataQuality(
            String status,
            String reason,
            Instant lastTickAt,
            Instant lastCandleAt,
            Long tickAgeSeconds
    ) {}
}
