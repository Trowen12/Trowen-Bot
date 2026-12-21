
package com.forexbot.service;

import com.forexbot.dto.Mt5AccountSnapshotRequest;
import com.forexbot.entity.AccountSnapshot;
import com.forexbot.repository.AccountSnapshotRepository;
import com.forexbot.entity.AccountProfile;
import com.forexbot.repository.AccountProfileRepository;
import com.forexbot.repository.TradeCommandRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

@Service
public class AccountSnapshotService {
    private static final Duration MAX_ACCOUNT_HEARTBEAT_AGE = Duration.ofSeconds(30);

    private final AccountSnapshotRepository repository;
    private final AccountProfileRepository accountRepository;
    private final BotControlService botControlService;
    private final AccountTypeDetector accountTypeDetector;
    private final TradeCommandRepository tradeCommandRepository;
    private final BrokerTimeZoneDiscovery brokerTimeZoneDiscovery;

    public AccountSnapshotService(AccountSnapshotRepository repository,
                                  AccountProfileRepository accountRepository,
                                  BotControlService botControlService,
                                  AccountTypeDetector accountTypeDetector,
                                  TradeCommandRepository tradeCommandRepository,
                                  BrokerTimeZoneDiscovery brokerTimeZoneDiscovery) {
        this.repository = repository;
        this.accountRepository = accountRepository;
        this.botControlService = botControlService;
        this.accountTypeDetector = accountTypeDetector;
        this.tradeCommandRepository = tradeCommandRepository;
        this.brokerTimeZoneDiscovery = brokerTimeZoneDiscovery;
    }

    @Transactional
    public AccountSnapshot saveSnapshot(
            Mt5AccountSnapshotRequest request) {

        if (request.brokerServer() == null
                || request.brokerServer().isBlank()) {
            throw new IllegalArgumentException(
                    "Broker server is required"
            );
        }

        if (request.currency() == null
                || request.currency().isBlank()) {
            throw new IllegalArgumentException(
                    "Account currency is required"
            );
        }

        if (request.balance() < 0
                || request.equity() < 0
                || request.margin() < 0
                || request.freeMargin() < 0) {
            throw new IllegalArgumentException(
                    "Account values cannot be negative"
            );
        }

        AccountSnapshot snapshot = new AccountSnapshot();

        snapshot.setBroker(request.brokerServer());
        snapshot.setBrokerName(
                request.brokerName() == null || request.brokerName().isBlank()
                        ? request.brokerServer()
                        : request.brokerName()
        );
        snapshot.setBrokerServer(request.brokerServer());
        snapshot.setLeverage(request.leverage());
        snapshot.setTradingAllowed(
                request.tradingAllowed() != null
                        ? request.tradingAllowed()
                        : request.tradeAllowed()
        );
        snapshot.setAccountTradeMode(request.accountTradeMode());
        snapshot.setStopOutMode(request.stopOutMode());
        snapshot.setStopOutLevel(request.stopOutLevel() == null
                ? null : BigDecimal.valueOf(request.stopOutLevel()));
        snapshot.setAccountConnected(true);
        snapshot.setTerminalId(request.terminalId());
        snapshot.setHeartbeatAt(Instant.now());
        snapshot.setAccountType(accountTypeDetector.detect(
                request.accountTradeMode(), request.accountType()));
        snapshot.setUsedMargin(BigDecimal.valueOf(request.margin()));
        snapshot.setAccountLogin(
                String.valueOf(request.accountLogin())
        );
        snapshot.setAccountCurrency(request.currency());

        snapshot.setBalance(
                BigDecimal.valueOf(request.balance())
        );

        snapshot.setEquity(
                BigDecimal.valueOf(request.equity())
        );

        snapshot.setFreeMargin(
                BigDecimal.valueOf(request.freeMargin())
        );

        BigDecimal marginLevel = null;

        if (request.margin() > 0) {
            marginLevel = BigDecimal.valueOf(
                    request.equity() / request.margin() * 100.0
            );
        }

        snapshot.setMarginLevel(marginLevel);

        snapshot.setCapturedAt(
                request.capturedAt() != null
                        ? request.capturedAt()
                        : Instant.now()
        );

        AccountSnapshot saved = repository.save(snapshot);
        updateAccountProfile(request, saved);
        return saved;
    }

    private void updateAccountProfile(Mt5AccountSnapshotRequest request,
                                      AccountSnapshot snapshot) {
        Instant now = Instant.now();
        String accountId = Mt5AccountIdentityService.accountId(
                request.brokerServer(), String.valueOf(request.accountLogin()));
        AccountProfile profile = accountRepository
                .findById(accountId)
                .orElseGet(AccountProfile::new);

        boolean firstProfile = profile.getId() == null;
        if (firstProfile) {
            profile.setId(accountId);
            profile.setFirstSeenAt(now);
        }
        Instant previousHeartbeat = profile.getLastSeenAt();
        boolean interruptedHeartbeat = !firstProfile
                && accountId.equals(botControlService.getActiveAccountId())
                && (!Boolean.TRUE.equals(profile.getConnected())
                || !Boolean.TRUE.equals(profile.getTradingAllowed())
                || isStale(previousHeartbeat, now));

        profile.setAccountLogin(String.valueOf(request.accountLogin()));
        profile.setBrokerName(request.brokerName() == null || request.brokerName().isBlank()
                ? request.brokerServer() : request.brokerName());
        profile.setBrokerServer(request.brokerServer());
        profile.setAccountCurrency(request.currency());
        profile.setAccountType(snapshot.getAccountType());
        profile.setAccountTradeMode(request.accountTradeMode());
        profile.setTradingAllowed(
                request.tradingAllowed() != null
                        ? request.tradingAllowed()
                        : request.tradeAllowed());
        profile.setStopOutMode(request.stopOutMode());
        profile.setStopOutLevel(request.stopOutLevel() == null
                ? null : BigDecimal.valueOf(request.stopOutLevel()));
        brokerTimeZoneDiscovery.recordObservation(
                request.brokerServer(), request.brokerName(), request.currency(),
                request.serverUtcOffsetSeconds(), now, request.serverTimeLocal());
        profile.setTerminalId(request.terminalId());
        profile.setLeverage(request.leverage());
        profile.setConnected(true);
        profile.setDisconnectedAt(null);
        profile.setLastSeenAt(now);

        accountRepository.deactivateAll();
        profile.setActive(true);
        accountRepository.save(profile);
        if (accountRepository.activateById(accountId) != 1) {
            throw new IllegalStateException("Could not activate the connected MT5 account profile");
        }
        String previousAccountId = botControlService.getActiveAccountId();
        if (previousAccountId != null && !previousAccountId.equals(accountId)) {
            tradeCommandRepository.cancelForAccount(previousAccountId);
        }
        boolean identityChanged = botControlService.setActiveIdentity(
                accountId, request.terminalId(), snapshot.getAccountType());
        if (interruptedHeartbeat || identityChanged) {
            tradeCommandRepository.cancelForAccount(accountId);
        }
    }

    @Transactional
    public Optional<String> disconnectAccount(String brokerServer, String accountLogin) {
        Optional<AccountProfile> profile =
                accountRepository.findByBrokerServerAndAccountLogin(brokerServer, accountLogin);
        if (profile.isEmpty()) {
            return Optional.empty();
        }
        AccountProfile account = profile.get();
        account.setConnected(false);
        account.setActive(false);
        account.setDisconnectedAt(Instant.now());
        accountRepository.save(account);
        botControlService.deauthorizeActiveAccount(account.getId());
        tradeCommandRepository.cancelForAccount(account.getId());
        return Optional.of(account.getId());
    }

    @Transactional(readOnly = true)
    public AccountSnapshot getLatestSnapshot(
            String broker,
            String accountLogin) {

        return repository
                .findTopByBrokerAndAccountLoginOrderByCapturedAtDesc(
                        broker,
                        accountLogin
                )
                .orElseThrow(() -> new IllegalStateException(
                        "No account snapshot found"
                ));
    }

    @Transactional(readOnly = true)
    public AccountSnapshot getLatestSnapshot() {
        Instant now = Instant.now();
        AccountProfile profile = accountRepository.findFirstByActiveTrueAndConnectedTrue()
                .filter(value -> Boolean.TRUE.equals(value.getActive())
                        && Boolean.TRUE.equals(value.getConnected())
                        && !isStale(value.getLastSeenAt(), now))
                .orElseThrow(() -> new IllegalStateException(
                        "No fresh active connected MT5 account is available"));
        AccountSnapshot snapshot = repository
                .findTopByBrokerAndAccountLoginOrderByCapturedAtDesc(
                        profile.getBrokerServer(), profile.getAccountLogin())
                .filter(value -> !isStale(value.getCapturedAt(), now))
                .orElseThrow(() -> new IllegalStateException(
                        "No fresh MT5 account snapshot is available"));
        if (!profile.getId().equals(Mt5AccountIdentityService.accountId(
                snapshot.getBrokerServer(), snapshot.getAccountLogin()))
                || !java.util.Objects.equals(profile.getTerminalId(), snapshot.getTerminalId())) {
            throw new IllegalStateException(
                    "MT5 account snapshot identity does not match the active terminal");
        }
        return snapshot;
    }

    @Transactional(readOnly = true)
    public java.util.List<AccountSnapshot> getAllSnapshots() {
        return repository.findAllByOrderByCapturedAtDesc();
    }

    private boolean isStale(Instant timestamp, Instant now) {
        if (timestamp == null) {
            return true;
        }
        Duration age = Duration.between(timestamp, now);
        return age.isNegative() || age.compareTo(MAX_ACCOUNT_HEARTBEAT_AGE) > 0;
    }
}
