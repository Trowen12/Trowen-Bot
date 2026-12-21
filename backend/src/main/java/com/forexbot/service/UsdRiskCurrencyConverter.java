package com.forexbot.service;

import com.forexbot.entity.MarketTick;
import com.forexbot.repository.MarketTickRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

@Service
public class UsdRiskCurrencyConverter {
    public record Conversion(BigDecimal accountCurrencyPerUsd, String sourceSymbol) {
        public BigDecimal toAccountCurrency(BigDecimal usd) {
            return usd.multiply(accountCurrencyPerUsd).setScale(10, RoundingMode.DOWN);
        }

        public BigDecimal toUsd(BigDecimal accountCurrencyAmount) {
            return accountCurrencyAmount.divide(
                    accountCurrencyPerUsd, 10, RoundingMode.UP);
        }

        public BigDecimal toUsdFloor(BigDecimal accountCurrencyAmount) {
            return accountCurrencyAmount.divide(
                    accountCurrencyPerUsd, 10, RoundingMode.DOWN);
        }
    }

    private final MarketTickRepository tickRepository;

    public UsdRiskCurrencyConverter(MarketTickRepository tickRepository) {
        this.tickRepository = tickRepository;
    }

    public Optional<Conversion> conversion(
            String accountId, String accountCurrency, Instant now, long maximumAgeSeconds) {
        if (accountId == null || accountCurrency == null || now == null || maximumAgeSeconds < 1) {
            return Optional.empty();
        }
        String currency = accountCurrency.trim().toUpperCase(Locale.ROOT);
        if (currency.equals("USD")) {
            return Optional.of(new Conversion(BigDecimal.ONE, "USD"));
        }
        if (!currency.matches("[A-Z]{3}")) {
            return Optional.empty();
        }

        Optional<Conversion> usdBase = latest(accountId, "USD" + currency, now, maximumAgeSeconds)
                .filter(tick -> tick.getBid() != null && tick.getBid().signum() > 0)
                .map(tick -> new Conversion(tick.getBid(), tick.getCanonicalSymbol()));
        if (usdBase.isPresent()) {
            return usdBase;
        }
        return latest(accountId, currency + "USD", now, maximumAgeSeconds)
                .filter(tick -> tick.getAsk() != null && tick.getAsk().signum() > 0)
                .map(tick -> new Conversion(
                        BigDecimal.ONE.divide(tick.getAsk(), 10, RoundingMode.UP),
                        tick.getCanonicalSymbol()));
    }

    private Optional<MarketTick> latest(
            String accountId, String pair, Instant now, long maximumAgeSeconds) {
        return tickRepository.findTopByAccountIdAndCanonicalSymbolOrderByReceivedAtDesc(accountId, pair)
                .filter(tick -> tick.getReceivedAt() != null)
                .filter(tick -> {
                    Duration age = Duration.between(tick.getReceivedAt(), now);
                    return !age.isNegative() && age.toSeconds() <= maximumAgeSeconds;
                });
    }
}
