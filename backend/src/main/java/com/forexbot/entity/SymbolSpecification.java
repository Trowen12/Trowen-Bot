package com.forexbot.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "symbol_specs")
public class SymbolSpecification {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_id", nullable = false, length = 200)
    private String accountId;

    @Column(name = "broker_server", nullable = false, length = 100)
    private String brokerServer;

    @Column(nullable = false, length = 50)
    private String symbol;

    @Column(name = "canonical_symbol", nullable = false, length = 20)
    private String canonicalSymbol;

    private Integer digits;

    @Column(name = "tick_size", precision = 20, scale = 10)
    private BigDecimal tickSize;

    @Column(name = "tick_value", precision = 20, scale = 10)
    private BigDecimal tickValue;

    @Column(name = "contract_size", precision = 20, scale = 10)
    private BigDecimal contractSize;

    @Column(name = "minimum_volume", precision = 20, scale = 8)
    private BigDecimal minimumVolume;

    @Column(name = "maximum_volume", precision = 20, scale = 8)
    private BigDecimal maximumVolume;

    @Column(name = "volume_step", precision = 20, scale = 8)
    private BigDecimal volumeStep;

    @Column(name = "stop_level_points")
    private Long stopLevelPoints;

    @Column(name = "freeze_level_points")
    private Long freezeLevelPoints;

    @Column(precision = 20, scale = 10)
    private BigDecimal spread;

    @Column(name = "trade_allowed", nullable = false)
    private boolean tradeAllowed;

    @Column(name = "filling_mode")
    private Integer fillingMode;

    @Column(name = "order_mode")
    private Integer orderMode;

    @Column(name = "margin_initial", precision = 20, scale = 10)
    private BigDecimal marginInitial;

    @Column(name = "margin_maintenance", precision = 20, scale = 10)
    private BigDecimal marginMaintenance;

    @Column(precision = 20, scale = 10)
    private BigDecimal bid;

    @Column(precision = 20, scale = 10)
    private BigDecimal ask;

    @Column(name = "captured_at", nullable = false)
    private Instant capturedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getAccountId() { return accountId; }
    public void setAccountId(String accountId) { this.accountId = accountId; }
    public String getBrokerServer() { return brokerServer; }
    public void setBrokerServer(String brokerServer) { this.brokerServer = brokerServer; }
    public String getSymbol() { return symbol; }
    public void setSymbol(String symbol) { this.symbol = symbol; }
    public String getCanonicalSymbol() { return canonicalSymbol; }
    public void setCanonicalSymbol(String canonicalSymbol) { this.canonicalSymbol = canonicalSymbol; }
    public Integer getDigits() { return digits; }
    public void setDigits(Integer digits) { this.digits = digits; }
    public BigDecimal getTickSize() { return tickSize; }
    public void setTickSize(BigDecimal tickSize) { this.tickSize = tickSize; }
    public BigDecimal getTickValue() { return tickValue; }
    public void setTickValue(BigDecimal tickValue) { this.tickValue = tickValue; }
    public BigDecimal getContractSize() { return contractSize; }
    public void setContractSize(BigDecimal contractSize) { this.contractSize = contractSize; }
    public BigDecimal getMinimumVolume() { return minimumVolume; }
    public void setMinimumVolume(BigDecimal minimumVolume) { this.minimumVolume = minimumVolume; }
    public BigDecimal getMaximumVolume() { return maximumVolume; }
    public void setMaximumVolume(BigDecimal maximumVolume) { this.maximumVolume = maximumVolume; }
    public BigDecimal getVolumeStep() { return volumeStep; }
    public void setVolumeStep(BigDecimal volumeStep) { this.volumeStep = volumeStep; }
    public Long getStopLevelPoints() { return stopLevelPoints; }
    public void setStopLevelPoints(Long stopLevelPoints) { this.stopLevelPoints = stopLevelPoints; }
    public Long getFreezeLevelPoints() { return freezeLevelPoints; }
    public void setFreezeLevelPoints(Long freezeLevelPoints) { this.freezeLevelPoints = freezeLevelPoints; }
    public BigDecimal getSpread() { return spread; }
    public void setSpread(BigDecimal spread) { this.spread = spread; }
    public boolean isTradeAllowed() { return tradeAllowed; }
    public void setTradeAllowed(boolean tradeAllowed) { this.tradeAllowed = tradeAllowed; }
    public Integer getFillingMode() { return fillingMode; }
    public void setFillingMode(Integer fillingMode) { this.fillingMode = fillingMode; }
    public Integer getOrderMode() { return orderMode; }
    public void setOrderMode(Integer orderMode) { this.orderMode = orderMode; }
    public BigDecimal getMarginInitial() { return marginInitial; }
    public void setMarginInitial(BigDecimal marginInitial) { this.marginInitial = marginInitial; }
    public BigDecimal getMarginMaintenance() { return marginMaintenance; }
    public void setMarginMaintenance(BigDecimal marginMaintenance) { this.marginMaintenance = marginMaintenance; }
    public BigDecimal getBid() { return bid; }
    public void setBid(BigDecimal bid) { this.bid = bid; }
    public BigDecimal getAsk() { return ask; }
    public void setAsk(BigDecimal ask) { this.ask = ask; }
    public Instant getCapturedAt() { return capturedAt; }
    public void setCapturedAt(Instant capturedAt) { this.capturedAt = capturedAt; }
}
