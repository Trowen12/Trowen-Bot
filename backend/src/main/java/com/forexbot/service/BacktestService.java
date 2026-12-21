package com.forexbot.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.forexbot.dto.BacktestRunRequest;
import com.forexbot.entity.AccountProfile;
import com.forexbot.entity.BacktestRun;
import com.forexbot.entity.MarketCandle;
import com.forexbot.repository.AccountProfileRepository;
import com.forexbot.repository.BacktestRunRepository;
import com.forexbot.repository.MarketCandleRepository;
import com.forexbot.strategy.MarketAnalysisContext;
import com.forexbot.strategy.TradeProposal;
import com.forexbot.strategy.TradingStrategy;
import com.forexbot.strategy.StrategySignalResolver;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Historical strategy backtester. Replays closed candles through the same
 * {@link TradingStrategy} implementations and {@link StrategySignalResolver}
 * used live, enters at the next candle open plus configured slippage, and
 * resolves exits conservatively (stop-loss checked before take-profit when
 * both are touched in one candle). All evaluation uses only candles closed at
 * or before the simulated step time, so no lookahead is possible.
 */
@Service
public class BacktestService {
    private static final List<String> TIMEFRAMES =
            List.of("M1", "M5", "M15", "M30", "H1", "H4", "D1");
    private static final Set<String> SUPPORTED_PAIRS =
            Set.of("EURUSD", "GBPUSD", "USDJPY", "USDCHF", "AUDUSD", "USDCAD",
                    "NZDUSD", "EURJPY", "GBPJPY", "EURGBP");
    private static final int WARMUP_CANDLES = 60;
    private static final int MAX_STEPS = 500;

    private final MarketCandleRepository candleRepository;
    private final AccountProfileRepository accountRepository;
    private final BacktestRunRepository runRepository;
    private final TechnicalIndicatorService indicatorService;
    private final StrategySignalResolver signalResolver;
    private final List<TradingStrategy> strategies;
    private final ObjectMapper objectMapper;

    public BacktestService(MarketCandleRepository candleRepository,
                           AccountProfileRepository accountRepository,
                           BacktestRunRepository runRepository,
                           TechnicalIndicatorService indicatorService,
                           StrategySignalResolver signalResolver,
                           List<TradingStrategy> strategies,
                           ObjectMapper objectMapper) {
        this.candleRepository = candleRepository;
        this.accountRepository = accountRepository;
        this.runRepository = runRepository;
        this.indicatorService = indicatorService;
        this.signalResolver = signalResolver;
        this.strategies = strategies;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public BacktestRun run(BacktestRunRequest request) {
        BacktestRun run = new BacktestRun();
        run.setId(UUID.randomUUID());
        run.setCreatedAt(Instant.now());
        run.setSymbol(request.symbol().trim().toUpperCase());
        run.setTimeframe(request.timeframe() == null || request.timeframe().isBlank()
                ? "H1" : request.timeframe().trim().toUpperCase());
        run.setParameters(serialize(request));
        try {
            execute(request, run);
        } catch (RuntimeException ex) {
            run.setStatus("FAILED");
            run.setError(ex.getMessage());
        }
        return runRepository.save(run);
    }

    private void execute(BacktestRunRequest request, BacktestRun run) {
        String accountId = request.accountId();
        if (accountId == null || accountId.isBlank()) {
            AccountProfile active = accountRepository
                    .findFirstByActiveTrueAndConnectedTrue().orElse(null);
            if (active == null) {
                throw new IllegalArgumentException("No active account; pass accountId explicitly");
            }
            accountId = active.getId();
        }
        run.setAccountId(accountId);
        String symbol = run.getSymbol();
        if (!SUPPORTED_PAIRS.contains(symbol)) {
            throw new IllegalArgumentException("Unsupported backtest symbol: " + symbol);
        }
        if (!TIMEFRAMES.contains(run.getTimeframe())) {
            throw new IllegalArgumentException("Unsupported timeframe: " + run.getTimeframe());
        }
        int limit = Math.min(request.limit() == null ? 250 : request.limit(), MAX_STEPS);
        double spreadTicks = request.spreadTicks() == null ? 2.0 : request.spreadTicks();
        double slippageTicks = request.slippageTicks() == null ? 0.5 : request.slippageTicks();
        double tickSize = request.tickSize() == null ? 0.00001 : request.tickSize();
        int digits = request.digits() == null ? 5 : request.digits();
        List<TradingStrategy> active = strategies.stream()
                .filter(s -> request.strategy() == null
                        || request.strategy().isBlank()
                        || s.name().equalsIgnoreCase(request.strategy().trim()))
                .toList();
        if (active.isEmpty()) {
            throw new IllegalArgumentException("No strategy matches the requested filter");
        }

        Map<String, List<MarketCandle>> candlesByTimeframe = new HashMap<>();
        for (String timeframe : TIMEFRAMES) {
            List<MarketCandle> candles = new ArrayList<>(candleRepository
                    .findTop500ByAccountIdAndSymbolAndTimeframeOrderByCandleTimeDesc(
                            accountId, symbol, timeframe));
            candles.sort((a, b) -> a.getCandleTime().compareTo(b.getCandleTime()));
            if (candles.size() > limit + WARMUP_CANDLES) {
                candles = new ArrayList<>(candles.subList(
                        candles.size() - (limit + WARMUP_CANDLES), candles.size()));
            }
            candlesByTimeframe.put(timeframe, candles);
        }
        List<MarketCandle> primary = candlesByTimeframe.get(run.getTimeframe());
        if (primary == null || primary.size() <= WARMUP_CANDLES + 2) {
            throw new IllegalArgumentException(
                    "Insufficient " + run.getTimeframe() + " candle history for backtest");
        }
        int start = Math.max(WARMUP_CANDLES, primary.size() - limit);
        List<SimulatedTrade> trades = new ArrayList<>();
        for (int i = start; i < primary.size() - 1; i++) {
            MarketCandle step = primary.get(i);
            Instant stepClose = step.getCandleTime().plusSeconds(periodSeconds(run.getTimeframe()));
            Map<String, TechnicalIndicatorService.Analysis> analyses = new HashMap<>();
            boolean primaryOk = false;
            for (String timeframe : TIMEFRAMES) {
                List<MarketCandle> window = windowUntil(
                        candlesByTimeframe.get(timeframe), step.getCandleTime());
                try {
                    analyses.put(timeframe, indicatorService.analyze(
                            window, timeframe, stepClose, WARMUP_CANDLES));
                    if (timeframe.equals(run.getTimeframe())) {
                        primaryOk = true;
                    }
                } catch (IllegalArgumentException ignored) {
                    // A timeframe without sufficient closed history is excluded,
                    // matching the live pipeline's fail-closed behaviour.
                }
            }
            if (!primaryOk) {
                continue;
            }
            MarketCandle last = primary.get(i);
            BigDecimal price = last.getClose();
            MarketAnalysisContext context = new MarketAnalysisContext(
                    symbol, symbol, price, price, BigDecimal.valueOf(tickSize), digits,
                    BigDecimal.valueOf(spreadTicks), analyses, stepClose, step.getCandleTime());
            List<TradeProposal> proposals = active.stream()
                    .map(strategy -> strategy.evaluate(context))
                    .toList();
            StrategySignalResolver.Resolution resolution = signalResolver.resolve(proposals);
            TradeProposal selected = resolution.selected();
            if (selected == null || !selected.isTrade()
                    || selected.stopLoss() == null || selected.takeProfit() == null) {
                continue;
            }
            SimulatedTrade trade = simulate(
                    primary, i, selected, tickSize, slippageTicks);
            if (trade != null) {
                trades.add(trade);
            }
        }
        run.setStatus("COMPLETED");
        run.setTrades(serialize(trades));
        run.setMetrics(serialize(metrics(trades)));
    }

    private List<MarketCandle> windowUntil(List<MarketCandle> candles, Instant cutoff) {
        int end = candles.size();
        while (end > 0 && candles.get(end - 1).getCandleTime().isAfter(cutoff)) {
            end--;
        }
        int start = Math.max(0, end - 500);
        return new ArrayList<>(candles.subList(start, end));
    }

    private SimulatedTrade simulate(List<MarketCandle> candles, int signalIndex,
                                     TradeProposal proposal,
                                     double tickSize, double slippageTicks) {
        int entryIndex = signalIndex + 1;
        if (entryIndex >= candles.size()) {
            return null;
        }
        boolean buy = "BUY".equals(proposal.direction());
        double slip = slippageTicks * tickSize;
        double entry = candles.get(entryIndex).getOpen().doubleValue()
                + (buy ? slip : -slip);
        double stop = proposal.stopLoss().doubleValue();
        double target = proposal.takeProfit().doubleValue();
        double risk = Math.abs(entry - stop);
        if (risk <= 0 || entry <= 0) {
            return null;
        }
        String exitReason = "END_OF_DATA";
        double exit = candles.get(candles.size() - 1).getClose().doubleValue();
        Instant exitTime = candles.get(candles.size() - 1).getCandleTime();
        for (int j = entryIndex; j < candles.size(); j++) {
            MarketCandle candle = candles.get(j);
            double high = candle.getHigh().doubleValue();
            double low = candle.getLow().doubleValue();
            boolean stopped = buy ? low <= stop : high >= stop;
            boolean targeted = buy ? high >= target : low <= target;
            if (stopped) {
                exit = stop;
                exitReason = "STOP_LOSS";
                exitTime = candle.getCandleTime();
                break;
            }
            if (targeted) {
                exit = target;
                exitReason = "TAKE_PROFIT";
                exitTime = candle.getCandleTime();
                break;
            }
        }
        double r = buy ? (exit - entry) / risk : (entry - exit) / risk;
        SimulatedTrade trade = new SimulatedTrade();
        trade.strategy = proposal.strategyName();
        trade.direction = proposal.direction();
        trade.symbol = proposal.symbol();
        trade.entryTime = candles.get(entryIndex).getCandleTime().toString();
        trade.entry = round(entry);
        trade.exitTime = exitTime.toString();
        trade.exit = round(exit);
        trade.exitReason = exitReason;
        trade.rMultiple = round(r);
        return trade;
    }

    private Map<String, Object> metrics(List<SimulatedTrade> trades) {
        Map<String, Object> metrics = new LinkedHashMap<>();
        int wins = 0;
        int losses = 0;
        double grossWin = 0;
        double grossLoss = 0;
        double net = 0;
        double peak = 0;
        double maxDrawdown = 0;
        for (SimulatedTrade trade : trades) {
            double r = trade.rMultiple;
            net += r;
            if (r > 0) {
                wins++;
                grossWin += r;
            } else if (r < 0) {
                losses++;
                grossLoss += Math.abs(r);
            }
            peak = Math.max(peak, net);
            maxDrawdown = Math.max(maxDrawdown, peak - net);
        }
        int decided = wins + losses;
        metrics.put("totalTrades", trades.size());
        metrics.put("winningTrades", wins);
        metrics.put("losingTrades", losses);
        metrics.put("winRate", decided == 0 ? null : round((double) wins / decided));
        metrics.put("profitFactor", grossLoss == 0 ? null : round(grossWin / grossLoss));
        metrics.put("expectancyR", trades.isEmpty() ? null : round(net / trades.size()));
        metrics.put("netR", round(net));
        metrics.put("maxDrawdownR", round(maxDrawdown));
        return metrics;
    }

    private long periodSeconds(String timeframe) {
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

    private double round(double value) {
        return Math.round(value * 10000.0) / 10000.0;
    }

    private String serialize(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Could not serialize backtest result", ex);
        }
    }

    public List<BacktestRun> recentRuns() {
        return runRepository.findTop20ByOrderByCreatedAtDesc();
    }

    public BacktestRun runById(UUID id) {
        return runRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Backtest run not found"));
    }

    static class SimulatedTrade {
        public String strategy;
        public String direction;
        public String symbol;
        public String entryTime;
        public double entry;
        public String exitTime;
        public double exit;
        public String exitReason;
        public double rMultiple;
    }
}
