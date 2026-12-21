package com.forexbot.controller;

import com.forexbot.dto.Mt5SymbolSnapshotRequest;
import com.forexbot.dto.Mt5MarketTickRequest;
import com.forexbot.dto.Mt5CandleRequest;
import com.forexbot.dto.Mt5CandleBatchRequest;
import com.forexbot.config.ExecutionBridgeAuthenticator;
import com.forexbot.entity.MarketCandle;
import com.forexbot.entity.SymbolSpecification;
import com.forexbot.entity.MarketTick;
import com.forexbot.service.MarketDataService;
import com.forexbot.service.SymbolSpecificationService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.time.Instant;

@RestController
@RequestMapping("/api/v1/market")
public class MarketController {
    private final SymbolSpecificationService symbolSpecificationService;
    private final MarketDataService marketDataService;
    private final ExecutionBridgeAuthenticator authenticator;

    public MarketController(SymbolSpecificationService symbolSpecificationService,
                            MarketDataService marketDataService,
                            ExecutionBridgeAuthenticator authenticator) {
        this.symbolSpecificationService = symbolSpecificationService;
        this.marketDataService = marketDataService;
        this.authenticator = authenticator;
    }

    @PostMapping("/symbol")
    public Map<String, Object> receiveSymbol(
            @RequestHeader(name = "X-MT5-Bridge-Token", required = false) String token,
            @Valid @RequestBody Mt5SymbolSnapshotRequest request) {
        authenticator.requireBridgeToken(token);
        SymbolSpecification saved = symbolSpecificationService.save(request);
        return Map.of(
                "status", "RECEIVED",
                "symbol", saved.getSymbol(),
                "canonicalSymbol", saved.getCanonicalSymbol()
        );
    }

    @PostMapping("/tick")
    public Map<String, Object> receiveTick(
            @RequestHeader(name = "X-MT5-Bridge-Token", required = false) String token,
            @Valid @RequestBody Mt5MarketTickRequest request) {
        authenticator.requireBridgeToken(token);
        MarketTick saved = symbolSpecificationService.saveTick(request);
        return Map.of("status", "RECEIVED", "tickId", saved.getId());
    }

    @PostMapping("/candle")
    public Map<String, Object> receiveCandle(
            @RequestHeader(name = "X-MT5-Bridge-Token", required = false) String token,
            @Valid @RequestBody Mt5CandleRequest request) {
        authenticator.requireBridgeToken(token);
        MarketCandle saved = marketDataService.saveClosedCandle(request);
        return Map.of(
                "status", "RECEIVED",
                "candleId", saved.getId(),
                "timeframe", saved.getTimeframe()
        );
    }

    @PostMapping("/candles/batch")
    public Map<String, Object> receiveCandleBatch(
            @RequestHeader(name = "X-MT5-Bridge-Token", required = false) String token,
            @Valid @RequestBody Mt5CandleBatchRequest request) {
        authenticator.requireBridgeToken(token);
        int acceptedCandles = marketDataService.saveClosedCandleBatch(request);
        return Map.of("status", "RECEIVED", "acceptedCandles", acceptedCandles);
    }

    @GetMapping("/candles")
    public List<MarketCandle> getCandles(
            @RequestParam String accountId,
            @RequestParam String symbol,
            @RequestParam String timeframe) {
        return marketDataService.getCandles(accountId, symbol, timeframe);
    }

    @GetMapping("/quality")
    public MarketDataService.MarketDataQuality getQuality(
            @RequestParam String accountId,
            @RequestParam String symbol,
            @RequestParam String timeframe) {
        return marketDataService.getQuality(accountId, symbol, timeframe);
    }

    @GetMapping("/symbols")
    public List<SymbolSpecification> getSymbols(@RequestParam String accountId) {
        return symbolSpecificationService.getForAccount(accountId);
    }

    @GetMapping("/prices")
    public List<MarketTick> getRecentPrices(
            @RequestParam String accountId,
            @RequestParam(required = false) Instant since) {
        Instant receivedAfter = since == null ? Instant.now().minusSeconds(300) : since;
        return symbolSpecificationService.getRecentPrices(accountId, receivedAfter);
    }
}
