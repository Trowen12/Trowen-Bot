package com.forexbot.service;

import com.forexbot.dto.Mt5SymbolSnapshotRequest;
import com.forexbot.entity.SymbolSpecification;
import com.forexbot.repository.SymbolSpecificationRepository;
import com.forexbot.entity.MarketTick;
import com.forexbot.repository.MarketTickRepository;
import com.forexbot.dto.Mt5MarketTickRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Service
public class SymbolSpecificationService {
    private final SymbolSpecificationRepository repository;
    private final MarketTickRepository tickRepository;
    private final Mt5AccountIdentityService accountIdentityService;

    public SymbolSpecificationService(SymbolSpecificationRepository repository,
                                      MarketTickRepository tickRepository,
                                      Mt5AccountIdentityService accountIdentityService) {
        this.repository = repository;
        this.tickRepository = tickRepository;
        this.accountIdentityService = accountIdentityService;
    }

    @Transactional
    public SymbolSpecification save(Mt5SymbolSnapshotRequest request) {
        requireActiveAccount(request.accountId(), request.brokerServer());
        SymbolSpecification spec = repository
                .findByAccountIdAndSymbol(request.accountId(), request.symbol())
                .orElseGet(SymbolSpecification::new);

        spec.setAccountId(request.accountId());
        spec.setBrokerServer(request.brokerServer());
        spec.setSymbol(request.symbol());
        spec.setCanonicalSymbol(request.canonicalSymbol());
        spec.setDigits(request.digits());
        spec.setTickSize(decimal(request.tickSize()));
        spec.setTickValue(decimal(request.tickValue()));
        spec.setContractSize(decimal(request.contractSize()));
        spec.setMinimumVolume(decimal(request.minimumVolume()));
        spec.setMaximumVolume(decimal(request.maximumVolume()));
        spec.setVolumeStep(decimal(request.volumeStep()));
        spec.setStopLevelPoints(request.stopLevelPoints());
        spec.setFreezeLevelPoints(request.freezeLevelPoints());
        spec.setSpread(request.spread() == null
                ? null
                : BigDecimal.valueOf(request.spread()));
        spec.setTradeAllowed(request.tradeAllowed());
        spec.setFillingMode(request.fillingMode());
        spec.setOrderMode(request.orderMode());
        spec.setMarginInitial(decimal(request.marginInitial()));
        spec.setMarginMaintenance(decimal(request.marginMaintenance()));
        spec.setBid(decimal(request.bid()));
        spec.setAsk(decimal(request.ask()));
        Instant receivedAt = Instant.now();
        spec.setCapturedAt(receivedAt);
        SymbolSpecification saved = repository.save(spec);
        return saved;
    }

    @Transactional
    public MarketTick saveTick(Mt5MarketTickRequest request) {
        requireActiveAccount(request.accountId(), request.brokerServer());
        if (request.ask() < request.bid()) {
            throw new IllegalArgumentException("Ask must not be below bid");
        }
        Instant sourceTime = Instant.ofEpochMilli(request.sourceTimeEpochMillis());
        if (sourceTime.isAfter(Instant.now().plusSeconds(30))) {
            throw new IllegalArgumentException("Tick source time cannot be in the future");
        }

        var existing = tickRepository.findByAccountIdAndSymbolAndSourceTime(
                request.accountId(), request.symbol(), sourceTime);
        if (existing.isPresent()) {
            MarketTick tick = existing.get();
            if (tick.getBid().compareTo(BigDecimal.valueOf(request.bid())) == 0
                    && tick.getAsk().compareTo(BigDecimal.valueOf(request.ask())) == 0) {
                return tick;
            }
            throw new IllegalArgumentException("Conflicting quote with duplicate source timestamp");
        }

        var latest = tickRepository.findTopByAccountIdAndSymbolOrderBySourceTimeDesc(
                request.accountId(), request.symbol());
        if (latest.isPresent() && sourceTime.isBefore(latest.get().getSourceTime())) {
            throw new IllegalArgumentException("Out-of-order market tick");
        }

        MarketTick tick = new MarketTick();
        tick.setAccountId(request.accountId());
        tick.setBrokerServer(request.brokerServer());
        tick.setSymbol(request.symbol());
        tick.setCanonicalSymbol(request.canonicalSymbol());
        tick.setBid(BigDecimal.valueOf(request.bid()));
        tick.setAsk(BigDecimal.valueOf(request.ask()));
        tick.setSpread(BigDecimal.valueOf(request.ask())
                .subtract(BigDecimal.valueOf(request.bid())));
        tick.setReceivedAt(Instant.now());
        tick.setSourceTime(sourceTime);
        return tickRepository.save(tick);
    }

    @Transactional(readOnly = true)
    public List<SymbolSpecification> getForAccount(String accountId) {
        return repository.findByAccountIdOrderByCapturedAtDesc(accountId);
    }

    @Transactional(readOnly = true)
    public List<MarketTick> getRecentPrices(String accountId, Instant receivedAfter) {
        return tickRepository.findTop100ByAccountIdAndReceivedAtAfterOrderByReceivedAtDesc(
                accountId, receivedAfter);
    }

    private BigDecimal decimal(Double value) {
        return value == null ? null : BigDecimal.valueOf(value);
    }

    private void requireActiveAccount(String accountId, String brokerServer) {
        accountIdentityService.requireActiveAccount(accountId, brokerServer);
    }
}
