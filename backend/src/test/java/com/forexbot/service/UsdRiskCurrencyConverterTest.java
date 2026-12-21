package com.forexbot.service;

import com.forexbot.entity.MarketTick;
import com.forexbot.repository.MarketTickRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UsdRiskCurrencyConverterTest {
    private final MarketTickRepository ticks = mock(MarketTickRepository.class);
    private final UsdRiskCurrencyConverter converter = new UsdRiskCurrencyConverter(ticks);
    private final Instant now = Instant.parse("2026-12-14T10:00:00Z");

    @Test
    void usesIdentityForUsdAccount() {
        var conversion = converter.conversion("account", "USD", now, 15).orElseThrow();

        assertEquals(BigDecimal.ONE, conversion.accountCurrencyPerUsd());
        assertEquals(0, conversion.toAccountCurrency(new BigDecimal("0.50"))
                .compareTo(new BigDecimal("0.50")));
        verifyNoInteractions(ticks);
    }

    @Test
    void usesFreshUsdBaseQuoteToConvertIntoAccountCurrency() {
        MarketTick tick = tick("USDJPY", "150.00", "150.02");
        when(ticks.findTopByAccountIdAndCanonicalSymbolOrderByReceivedAtDesc("account", "USDJPY"))
                .thenReturn(Optional.of(tick));

        var conversion = converter.conversion("account", "JPY", now, 15).orElseThrow();

        assertEquals(0, conversion.accountCurrencyPerUsd().compareTo(new BigDecimal("150.00")));
        assertEquals(0, conversion.toAccountCurrency(new BigDecimal("0.50"))
                .compareTo(new BigDecimal("75.0000000000")));
    }

    @Test
    void usesAskOfInverseQuoteAndRejectsStalePrices() {
        MarketTick tick = tick("EURUSD", "1.0900", "1.0910");
        when(ticks.findTopByAccountIdAndCanonicalSymbolOrderByReceivedAtDesc("account", "EURUSD"))
                .thenReturn(Optional.of(tick));

        var conversion = converter.conversion("account", "EUR", now, 15).orElseThrow();

        assertEquals(0, conversion.accountCurrencyPerUsd()
                .compareTo(BigDecimal.ONE.divide(new BigDecimal("1.0910"), 10, java.math.RoundingMode.UP)));

        tick.setReceivedAt(now.minusSeconds(16));
        assertTrue(converter.conversion("account", "EUR", now, 15).isEmpty());
    }

    private MarketTick tick(String pair, String bid, String ask) {
        MarketTick tick = new MarketTick();
        tick.setCanonicalSymbol(pair);
        tick.setBid(new BigDecimal(bid));
        tick.setAsk(new BigDecimal(ask));
        tick.setReceivedAt(now.minusSeconds(1));
        return tick;
    }
}
