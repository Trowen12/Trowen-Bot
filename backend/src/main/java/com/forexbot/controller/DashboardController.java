package com.forexbot.controller;

import com.forexbot.config.ExecutionBridgeAuthenticator;
import com.forexbot.entity.AccountSnapshot;
import com.forexbot.entity.BrokerTimeZoneObservation;
import com.forexbot.repository.BrokerTimeZoneObservationRepository;
import com.forexbot.service.AccountSnapshotService;
import com.forexbot.service.BotControlService;
import com.forexbot.service.BrokerTimeZoneDiscovery;
import com.forexbot.repository.AccountProfileRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class DashboardController {
    private final AccountSnapshotService accountSnapshotService;
    private final BotControlService botControlService;
    private final AccountProfileRepository accountProfileRepository;
    private final BrokerTimeZoneObservationRepository timeZoneObservationRepository;
    private final BrokerTimeZoneDiscovery brokerTimeZoneDiscovery;
    private final ExecutionBridgeAuthenticator authenticator;

    public DashboardController(AccountSnapshotService accountSnapshotService,
                               BotControlService botControlService,
                               AccountProfileRepository accountProfileRepository,
                               BrokerTimeZoneObservationRepository timeZoneObservationRepository,
                               BrokerTimeZoneDiscovery brokerTimeZoneDiscovery,
                               ExecutionBridgeAuthenticator authenticator) {
        this.accountSnapshotService = accountSnapshotService;
        this.botControlService = botControlService;
        this.accountProfileRepository = accountProfileRepository;
        this.timeZoneObservationRepository = timeZoneObservationRepository;
        this.brokerTimeZoneDiscovery = brokerTimeZoneDiscovery;
        this.authenticator = authenticator;
    }

    @GetMapping("/dashboard")
    public Map<String, Object> dashboard() {
        Map<String, Object> response = new LinkedHashMap<>();
        AccountSnapshot latest;
        try {
            latest = accountSnapshotService.getLatestSnapshot();
        } catch (IllegalStateException ex) {
            latest = null;
        }

        response.put("account", latest);
        response.put("botStatus", botControlService.getStatus().name());
        response.put("tradingMode", botControlService.getTradingMode().name());
        response.put("liveAuthorized", botControlService.isLiveAuthorized());
        response.put("broker", brokerStatus(latest));
        return response;
    }

    private Map<String, Object> brokerStatus(AccountSnapshot latest) {
        Map<String, Object> broker = new LinkedHashMap<>();
        String brokerServer = latest == null ? null : latest.getBrokerServer();
        broker.put("brokerName", latest == null ? null : latest.getBrokerName());
        broker.put("brokerServer", brokerServer);
        broker.put("accountCurrency", latest == null ? null : latest.getAccountCurrency());
        broker.put("accountType", latest == null ? null : latest.getAccountType());
        broker.put("terminalId", latest == null ? null : latest.getTerminalId());
        broker.put("manualTimeZoneMapping",
                brokerTimeZoneDiscovery.hasManualMapping(brokerServer));
        if (brokerServer != null) {
            BrokerTimeZoneObservation observation =
                    timeZoneObservationRepository.findById(brokerServer).orElse(null);
            if (observation != null) {
                Map<String, Object> timezone = new LinkedHashMap<>();
                timezone.put("utcOffsetSeconds", observation.getUtcOffsetSeconds());
                timezone.put("observedAt", observation.getObservedAt());
                timezone.put("serverTimeLocal", observation.getServerTimeLocal());
                String candidates = observation.getCandidateZoneIds();
                timezone.put("ianaCandidateCount",
                        candidates == null || candidates.isBlank()
                                ? 0 : candidates.split(",").length);
                timezone.put("ianaCandidateSample",
                        candidates == null ? null
                                : java.util.Arrays.stream(candidates.split(","))
                                        .limit(8).toList());
                broker.put("timeZone", timezone);
            }
        }
        return broker;
    }

    @GetMapping("/accounts")
    public java.util.List<com.forexbot.entity.AccountProfile> accounts(
            @RequestHeader(name = "X-Execution-Operator-Token", required = false) String token) {
        authenticator.requireOperatorToken(token);
        return accountProfileRepository.findAll();
    }
}
