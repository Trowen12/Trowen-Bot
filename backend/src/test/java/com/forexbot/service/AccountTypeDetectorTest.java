package com.forexbot.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AccountTypeDetectorTest {
    private final AccountTypeDetector detector = new AccountTypeDetector();

    @Test
    void distinguishesDemoContestAndLiveTradeModes() {
        assertEquals("DEMO", detector.detect(0, "LIVE"));
        assertEquals("CONTEST", detector.detect(1, "DEMO"));
        assertEquals("LIVE", detector.detect(2, "DEMO"));
    }

    @Test
    void doesNotInferAccountTypeFromBrokerName() {
        assertEquals("UNKNOWN", detector.detect(null, "MetaQuotes-Demo"));
        assertEquals("UNKNOWN", detector.detect(99, "LIVE"));
    }

    @Test
    void usesExplicitReportedTypeOnlyWhenTradeModeIsUnavailable() {
        assertEquals("DEMO", detector.detect(null, " demo "));
        assertEquals("LIVE", detector.detect(null, "live"));
    }
}
