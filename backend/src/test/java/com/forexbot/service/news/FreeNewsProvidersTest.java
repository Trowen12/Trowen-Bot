package com.forexbot.service.news;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.forexbot.dto.NewsEventRequest;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class FreeNewsProvidersTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void showMyTradesMapsTolerantPayload() throws Exception {
        ShowMyTradesNewsProvider p = new ShowMyTradesNewsProvider(true, 5000);
        var node = mapper.readTree("{\"title\":\"CPI m/m\",\"currency\":\"USD\","
                + "\"impact\":\"High\",\"timestamp\":1765430400,"
                + "\"forecast\":\"0.3%\",\"previous\":\"0.2%\",\"actual\":null,"
                + "\"country\":\"US\"}");
        NewsEventRequest e = p.map(node);
        assertNotNull(e);
        assertEquals("showmytrades", e.source());
        assertEquals("HIGH", e.impactLevel());
        assertEquals("USD", e.affectedCurrencies());
        assertEquals("0.3%", e.forecastValue());
        assertEquals("0.2%", e.previousValue());
        assertEquals(Instant.ofEpochSecond(1765430400L), e.publishedAt());
    }

    @Test
    void showMyTradesHandlesArrayEventsAndSkipsBad() throws Exception {
        ShowMyTradesNewsProvider p = new ShowMyTradesNewsProvider(true, 5000);
        var arr = mapper.readTree("[{\"name\":\"NFP\",\"currencies\":[\"USD\"],"
                + "\"importance\":3,\"time\":1765430400000},"
                + "{\"broken\":true}]");
        assertEquals(2, arr.size());
        NewsEventRequest e = p.map(arr.get(0));
        assertNotNull(e);
        assertEquals("USD", e.affectedCurrencies());
        assertEquals("HIGH", e.impactLevel());
        assertEquals(Instant.ofEpochMilli(1765430400000L), e.publishedAt());
        assertNull(p.map(arr.get(1)));
    }

    @Test
    void marketauxMapsArticleAndTracksQuota() throws Exception {
        MarketauxNewsProvider p = new MarketauxNewsProvider("test-key", 2, true, 5000);
        var node = mapper.readTree("{\"title\":\"Fed signals rate path\","
                + "\"description\":\"summary\",\"url\":\"https://x\","
                + "\"publishedAt\":1765430400,\"uuid\":\"abc\","
                + "\"entities\":[{\"symbol\":\"FED\",\"country\":\"US\"}]}");
        NewsEventRequest e = p.map(node);
        assertNotNull(e);
        assertEquals("marketaux", e.source());
        assertEquals("Fed signals rate path", e.headline());
        assertEquals(Instant.ofEpochSecond(1765430400L), e.publishedAt());
        assertTrue(p.statusDetail().contains("requests used"));
        assertTrue(p.isConfigured());
    }

    @Test
    void marketauxUnconfiguredAndQuotaLogic() throws Exception {
        MarketauxNewsProvider noKey = new MarketauxNewsProvider("", 100, true, 5000);
        assertFalse(noKey.isConfigured());
        assertTrue(noKey.statusDetail().contains("NOT_CONFIGURED"));

        MarketauxNewsProvider quota = new MarketauxNewsProvider("k", 1, true, 5000);
        quota.requestsToday.set(1); // simulate exhausted quota
        var ex = assertThrows(NewsProviderAdapter.ProviderFetchException.class,
                () -> quota.fetch(Instant.now(), Instant.now()));
        assertTrue(ex.getMessage().contains("QUOTA_EXCEEDED"));
    }

    @Test
    void disabledShowMyTradesNotConfigured() {
        assertFalse(new ShowMyTradesNewsProvider(false, 5000).isConfigured());
    }
}
