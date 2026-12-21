package com.forexbot.service.news;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.forexbot.dto.NewsEventRequest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NewsProviderAdaptersTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void tradingEconomicsMapsRealPayloadShape() throws Exception {
        TradingEconomicsNewsProvider provider = new TradingEconomicsNewsProvider(
                "", "", true, 5000);
        var node = mapper.readTree("{\"Date\":\"2026-12-11 13:30:00\","
                + "\"Reference\":\"US CPI m/m\",\"Country\":\"United States\","
                + "\"Event\":\"CPI m/m\",\"Category\":\"Inflation\","
                + "\"Source\":\"BLS\",\"Actual\":\"0.2%\",\"Previous\":\"0.3%\","
                + "\"Consensus\":\"0.3%\",\"Importance\":3,"
                + "\"URL\":\"https://example.com/event\"}");
        NewsEventRequest event = provider.map(node);
        assertNotNull(event);
        assertEquals("trading-economics", event.source());
        assertEquals("HIGH", event.impactLevel());
        assertEquals("USD", event.affectedCurrencies());
        assertEquals("United States", event.country());
        assertEquals("0.2%", event.actualValue());
        assertEquals("0.3%", event.forecastValue());
        assertEquals("https://example.com/event", event.sourceUrl());
        assertEquals(java.time.Instant.parse("2026-12-11T13:30:00Z"), event.publishedAt());
    }

    @Test
    void tradingEconomicsSkipsMalformedEvents() throws Exception {
        TradingEconomicsNewsProvider provider = new TradingEconomicsNewsProvider(
                "", "", true, 5000);
        assertNull(provider.map(mapper.readTree("{\"Country\":\"US\"}")));
        assertNull(provider.map(mapper.readTree("{\"Event\":\"X\"}")));
    }

    @Test
    void tradingEconomicsGuestConfiguredWithoutCredentials() {
        TradingEconomicsNewsProvider provider = new TradingEconomicsNewsProvider(
                "", "", true, 5000);
        assertTrue(provider.isConfigured());
        assertTrue(provider.statusDetail().contains("GUEST"));
    }

    @Test
    void finnhubMapsEconomicCalendarShape() throws Exception {
        FinnhubNewsProvider provider = new FinnhubNewsProvider("test-key", 5000);
        assertTrue(provider.isConfigured());
        var node = mapper.readTree("{\"country\":\"US\",\"currency\":\"USD\","
                + "\"event\":\"Nonfarm Payrolls\",\"actual\":null,"
                + "\"estimate\":120000,\"prev\":99000,\"unit\":\"\","
                + "\"time\":1765430400,\"impact\":3}");
        NewsEventRequest event = provider.map(node);
        assertNotNull(event);
        assertEquals("finnhub", event.source());
        assertEquals("HIGH", event.impactLevel());
        assertEquals("USD", event.affectedCurrencies());
        assertEquals("120000", event.forecastValue());
        assertEquals("99000", event.previousValue());
        assertEquals(java.time.Instant.ofEpochSecond(1765430400L), event.publishedAt());
    }

    @Test
    void finnhubUnconfiguredReturnsEmpty() throws Exception {
        FinnhubNewsProvider provider = new FinnhubNewsProvider("", 5000);
        assertFalse(provider.isConfigured());
        assertTrue(provider.fetch(java.time.Instant.now(),
                java.time.Instant.now()).isEmpty());
    }

    @Test
    void optionalProvidersReportHonestStatus() {
        assertFalse(new ForexNewsApiNewsProvider("").isConfigured());
        assertTrue(new ForexNewsApiNewsProvider("").statusDetail().contains("NOT_CONFIGURED"));
        assertTrue(new FxMacroDataNewsProvider("").statusDetail().contains("NOT_CONFIGURED"));
        assertTrue(new FxNewsBiasNewsProvider("").statusDetail().contains("NOT_CONFIGURED"));
    }

    @Test
    void exchangeTimeParsingHandlesUtcAndIso() {
        assertEquals(java.time.Instant.parse("2026-12-11T13:30:00Z"),
                TradingEconomicsNewsProvider.parseExchangeTime("2026-12-11 13:30:00"));
        assertEquals(java.time.Instant.parse("2026-12-11T13:30:00Z"),
                TradingEconomicsNewsProvider.parseExchangeTime("2026-12-11T13:30:00Z"));
        assertNull(TradingEconomicsNewsProvider.parseExchangeTime("not-a-date"));
    }
}
