package com.forexbot.service;

import com.forexbot.entity.BrokerTimeZoneObservation;
import com.forexbot.repository.BrokerTimeZoneObservationRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class BrokerTimeZoneDiscoveryTest {
    private final BrokerTimeZoneObservationRepository observations =
            mock(BrokerTimeZoneObservationRepository.class);

    @Test
    void configuredMappingResolvesWithHighConfidence() {
        BrokerTimeZoneDiscovery discovery =
                new BrokerTimeZoneDiscovery("broker=Europe/Berlin", observations);

        var resolved = discovery.resolve(
                "broker", "Europe/Berlin", LocalDateTime.parse("2026-01-15T12:00:00"), null);

        assertEquals(Instant.parse("2026-01-15T11:00:00Z"), resolved.instant());
        assertEquals("Europe/Berlin", resolved.zoneLabel());
        assertEquals("HIGH", resolved.confidence());
    }

    @Test
    void configuredMappingRejectsConflictingSuppliedZone() {
        BrokerTimeZoneDiscovery discovery =
                new BrokerTimeZoneDiscovery("broker=Europe/Berlin", observations);

        assertThrows(IllegalArgumentException.class, () -> discovery.resolve(
                "broker", "America/New_York", LocalDateTime.parse("2026-01-15T12:00:00"), null));
    }

    @Test
    void observedOffsetResolvesWithoutAnyConfiguration() {
        BrokerTimeZoneDiscovery discovery =
                new BrokerTimeZoneDiscovery("", observations);
        int offset = ZoneOffset.ofHours(2).getTotalSeconds();

        var resolved = discovery.resolve(
                "unknown-broker", null, LocalDateTime.parse("2026-01-15T12:00:00"),
                (long) offset);

        // UTC+02:00 has many IANA candidates; they must agree on the instant for
        // MEDIUM confidence, otherwise the raw offset is applied as LOW.
        assertNotNull(resolved.instant());
        assertTrue(resolved.confidence().equals("MEDIUM") || resolved.confidence().equals("LOW"));
        assertTrue(resolved.instant().isBefore(Instant.parse("2026-01-15T12:00:00Z")));
    }

    @Test
    void observedOffsetIsPersistedAsAnObservation() {
        when(observations.findById("broker")).thenReturn(Optional.empty());
        when(observations.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        BrokerTimeZoneDiscovery discovery =
                new BrokerTimeZoneDiscovery("", observations);

        discovery.recordObservation(
                "broker", "Some Broker Ltd", "USD", 7200, Instant.now(),
                "2026-12-09T14:00:00");

        verify(observations).save(argThat(observation ->
                observation.getBrokerServer().equals("broker")
                        && observation.getUtcOffsetSeconds() == 7200
                        && observation.getBrokerName().equals("Some Broker Ltd")
                        && observation.getCandidateZoneIds() != null
                        && !observation.getCandidateZoneIds().isEmpty()));
    }

    @Test
    void storedObservationSuppliesOffsetWhenRequestOmitsIt() {
        BrokerTimeZoneObservation stored = new BrokerTimeZoneObservation();
        stored.setBrokerServer("broker");
        stored.setUtcOffsetSeconds(3600);
        stored.setObservedAt(Instant.now());
        when(observations.findById("broker")).thenReturn(Optional.of(stored));
        BrokerTimeZoneDiscovery discovery =
                new BrokerTimeZoneDiscovery("", observations);

        var resolved = discovery.resolve(
                "broker", null, LocalDateTime.parse("2026-01-15T12:00:00"), null);

        assertEquals(Instant.parse("2026-01-15T11:00:00Z"), resolved.instant());
    }

    @Test
    void autoZoneMarkerIsTreatedAsUnspecified() {
        BrokerTimeZoneDiscovery discovery =
                new BrokerTimeZoneDiscovery("", observations);

        var resolved = discovery.resolve(
                "broker", "AUTO", LocalDateTime.parse("2026-01-15T12:00:00"), 0L);

        assertEquals(Instant.parse("2026-01-15T12:00:00Z"), resolved.instant());
    }

    @Test
    void failsClosedWhenNoTimezoneInformationExists() {
        BrokerTimeZoneDiscovery discovery =
                new BrokerTimeZoneDiscovery("", observations);
        when(observations.findById("broker")).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> discovery.resolve(
                "broker", null, LocalDateTime.parse("2026-01-15T12:00:00"), null));
    }

    @Test
    void suppliedZoneConflictingWithObservedOffsetIsRejected() {
        BrokerTimeZoneDiscovery discovery =
                new BrokerTimeZoneDiscovery("", observations);

        assertThrows(IllegalArgumentException.class, () -> discovery.resolve(
                "broker", "Europe/London",
                LocalDateTime.parse("2026-01-15T12:00:00"),
                (long) ZoneOffset.ofHours(5).getTotalSeconds()));
    }
}
