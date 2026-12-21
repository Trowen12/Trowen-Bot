package com.forexbot.service;

import com.forexbot.entity.BrokerTimeZoneObservation;
import com.forexbot.repository.BrokerTimeZoneObservationRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.stream.Collectors;

/**
 * Resolves broker-local source timestamps to UTC instants.
 *
 * Resolution order:
 *  1. Explicit operator mapping (forexbot.market-data.broker-time-zones) - HIGH confidence.
 *  2. An IANA zone id supplied by the terminal, cross-checked against the observed
 *     server UTC offset when an observation exists - MEDIUM/LOW confidence.
 *  3. The observed server UTC offset reported by the terminal (per request or the
 *     latest persisted observation). When every IANA zone currently sharing that
 *     offset agrees on the instant, the result is MEDIUM confidence; otherwise the
 *     raw offset is applied and marked LOW confidence because historical DST
 *     transitions cannot be reconstructed from a single offset.
 */
@Service
public class BrokerTimeZoneDiscovery {
    public static final String UNSPECIFIED_ZONE = "AUTO";
    private static final int MAX_PLAUSIBLE_OFFSET_SECONDS = 18 * 3600;
    private static final int MAX_CANDIDATE_ZONES = 200;
    private static final int MAX_CACHE_KEYS = 512;

    private final Map<String, String> zonesByBroker;
    private final BrokerTimeZoneObservationRepository observations;
    private final ConcurrentMap<String, List<ZoneId>> candidateCache = new ConcurrentHashMap<>();

    public BrokerTimeZoneDiscovery(
            @Value("${forexbot.market-data.broker-time-zones:}") String configured,
            BrokerTimeZoneObservationRepository observations) {
        this.observations = observations;
        if (configured == null || configured.isBlank()) {
            zonesByBroker = Map.of();
            return;
        }
        zonesByBroker = Arrays.stream(configured.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .map(value -> value.split("=", 2))
                .filter(parts -> parts.length == 2 && !parts[0].isBlank() && !parts[1].isBlank())
                .collect(Collectors.toUnmodifiableMap(
                        parts -> parts[0].trim(),
                        parts -> {
                            String zone = parts[1].trim();
                            ZoneId.of(zone);
                            return zone;
                        },
                        (first, second) -> {
                            throw new IllegalArgumentException("Duplicate broker server time-zone mapping");
                        }));
    }

    /**
     * Persists the latest observed broker-server UTC offset. Safe to call on every
     * account heartbeat or market-data batch; only non-null values overwrite stored
     * metadata.
     */
    @Transactional
    public void recordObservation(String brokerServer,
                                  String brokerName,
                                  String accountCurrency,
                                  Integer offsetSeconds,
                                  Instant observedAt,
                                  String serverTimeLocal) {
        if (observations == null || brokerServer == null || brokerServer.isBlank()
                || offsetSeconds == null
                || Math.abs(offsetSeconds) > MAX_PLAUSIBLE_OFFSET_SECONDS) {
            return;
        }
        Instant now = Instant.now();
        BrokerTimeZoneObservation observation = observations.findById(brokerServer)
                .orElseGet(BrokerTimeZoneObservation::new);
        if (observation.getCreatedAt() == null) {
            observation.setCreatedAt(now);
            observation.setBrokerServer(brokerServer);
        }
        if (brokerName != null && !brokerName.isBlank()) {
            observation.setBrokerName(brokerName);
        }
        if (accountCurrency != null && !accountCurrency.isBlank()) {
            observation.setAccountCurrency(accountCurrency);
        }
        observation.setUtcOffsetSeconds(offsetSeconds);
        observation.setObservedAt(observedAt == null ? now : observedAt);
        observation.setServerTimeLocal(parseServerTimeLocal(serverTimeLocal));
        List<ZoneId> candidates = matchingZones(offsetSeconds, now);
        observation.setCandidateZoneIds(candidates.stream()
                .map(ZoneId::getId)
                .collect(Collectors.joining(",")));
        observation.setUpdatedAt(now);
        observations.save(observation);
    }

    public BrokerTimeZoneObservation latestObservation(String brokerServer) {
        if (observations == null || brokerServer == null) {
            return null;
        }
        return observations.findById(brokerServer).orElse(null);
    }

    public boolean hasManualMapping(String brokerServer) {
        return brokerServer != null && zonesByBroker.containsKey(brokerServer);
    }

    public String manualMapping(String brokerServer) {
        return brokerServer == null ? null : zonesByBroker.get(brokerServer);
    }

    /**
     * Resolves a broker-local timestamp.
     *
     * @param suppliedZone         IANA zone id reported by the terminal, or null/AUTO
     * @param observedOffsetSeconds server-UTC offset in seconds observed by the terminal
     */
    public ResolvedTime resolve(String brokerServer,
                                String suppliedZone,
                                LocalDateTime sourceTime,
                                Long observedOffsetSeconds) {
        String normalizedSupplied = normalizeSuppliedZone(suppliedZone);
        String configuredZone = brokerServer == null ? null : zonesByBroker.get(brokerServer);
        Long offsetSeconds = observedOffsetSeconds != null
                ? observedOffsetSeconds
                : storedOffset(brokerServer);

        if (configuredZone != null) {
            if (normalizedSupplied != null && !configuredZone.equals(normalizedSupplied)) {
                throw new IllegalArgumentException(
                        "Supplied broker time zone does not match the configured server mapping");
            }
            return resolveIana(configuredZone, sourceTime, "HIGH");
        }

        if (normalizedSupplied != null) {
            ZoneId supplied = ZoneId.of(normalizedSupplied);
            if (offsetSeconds != null) {
                int suppliedCurrentOffset = supplied.getRules().getOffset(Instant.now())
                        .getTotalSeconds();
                if (suppliedCurrentOffset != offsetSeconds) {
                    throw new IllegalArgumentException(
                            "Supplied broker time zone conflicts with the observed server UTC offset");
                }
                return resolveIana(supplied.getId(), sourceTime, "MEDIUM");
            }
            return resolveIana(supplied.getId(), sourceTime, "LOW");
        }

        if (offsetSeconds != null) {
            return resolveFromOffset(offsetSeconds, sourceTime);
        }

        throw new IllegalArgumentException(
                "No broker time-zone information is available for this server; "
                + "the terminal must report its server UTC offset or a verified zone");
    }

    private ResolvedTime resolveIana(String zoneId, LocalDateTime sourceTime, String confidence) {
        ZoneId zone = ZoneId.of(zoneId);
        List<ZoneOffset> offsets = zone.getRules().getValidOffsets(sourceTime);
        if (offsets.size() != 1) {
            throw new IllegalArgumentException(
                    "Broker-local time is ambiguous or invalid at a DST transition");
        }
        return new ResolvedTime(sourceTime.toInstant(offsets.get(0)), zoneId, confidence);
    }

    private ResolvedTime resolveFromOffset(long offsetSeconds, LocalDateTime sourceTime) {
        if (Math.abs(offsetSeconds) > MAX_PLAUSIBLE_OFFSET_SECONDS) {
            throw new IllegalArgumentException("Observed broker UTC offset is outside the plausible range");
        }
        ZoneOffset offset = ZoneOffset.ofTotalSeconds((int) offsetSeconds);
        Instant reference = Instant.now();
        List<ZoneId> candidates = matchingZones(offsetSeconds, reference);
        Set<Instant> agreedInstants = new LinkedHashSet<>();
        boolean ambiguousCandidate = false;
        for (ZoneId candidate : candidates) {
            List<ZoneOffset> valid = candidate.getRules().getValidOffsets(sourceTime);
            if (valid.size() != 1) {
                ambiguousCandidate = true;
                continue;
            }
            agreedInstants.add(sourceTime.toInstant(valid.get(0)));
        }
        if (!ambiguousCandidate && agreedInstants.size() == 1 && !candidates.isEmpty()) {
            String label = candidates.size() == 1
                    ? candidates.get(0).getId()
                    : "MULTI_ZONE:" + candidates.size();
            return new ResolvedTime(agreedInstants.iterator().next(), label, "MEDIUM");
        }
        // A single observed offset cannot reconstruct historical DST transitions.
        // Apply it deterministically and mark the result LOW confidence instead of
        // silently claiming an IANA conversion.
        return new ResolvedTime(sourceTime.toInstant(offset), offset.getId(), "LOW");
    }

    private List<ZoneId> matchingZones(long offsetSeconds, Instant reference) {
        String key = offsetSeconds + "@" + reference.atZone(ZoneOffset.UTC).toLocalDate();
        List<ZoneId> cached = candidateCache.get(key);
        if (cached != null) {
            return cached;
        }
        ZoneOffset target = ZoneOffset.ofTotalSeconds((int) offsetSeconds);
        List<ZoneId> matches = new ArrayList<>();
        for (String zoneId : ZoneId.getAvailableZoneIds()) {
            try {
                if (ZoneId.of(zoneId).getRules().getOffset(reference).equals(target)) {
                    matches.add(ZoneId.of(zoneId));
                }
            } catch (DateTimeException ignored) {
                // Skip zones whose rules cannot be evaluated.
            }
            if (matches.size() >= MAX_CANDIDATE_ZONES) {
                break;
            }
        }
        if (candidateCache.size() > MAX_CACHE_KEYS) {
            candidateCache.clear();
        }
        candidateCache.put(key, List.copyOf(matches));
        return matches;
    }

    private Long storedOffset(String brokerServer) {
        BrokerTimeZoneObservation observation = latestObservation(brokerServer);
        return observation == null ? null : observation.getUtcOffsetSeconds().longValue();
    }

    private String normalizeSuppliedZone(String suppliedZone) {
        if (suppliedZone == null) {
            return null;
        }
        String trimmed = suppliedZone.trim();
        if (trimmed.isEmpty() || UNSPECIFIED_ZONE.equalsIgnoreCase(trimmed)) {
            return null;
        }
        return trimmed;
    }

    private LocalDateTime parseServerTimeLocal(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(value.trim());
        } catch (DateTimeException ex) {
            return null;
        }
    }

    public record ResolvedTime(Instant instant, String zoneLabel, String confidence) {}
}
