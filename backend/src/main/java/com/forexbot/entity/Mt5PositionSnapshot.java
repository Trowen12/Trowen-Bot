package com.forexbot.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "mt5_position_snapshots",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_mt5_position_snapshot_identity",
                columnNames = {"account_id", "broker_server", "terminal_id", "position_ticket"}))
public class Mt5PositionSnapshot {
    @Id
    private UUID id;

    @Column(name = "account_id", nullable = false, length = 200)
    private String accountId;

    @Column(name = "broker_server", nullable = false, length = 100)
    private String brokerServer;

    @Column(name = "terminal_id", nullable = false, length = 200)
    private String terminalId;

    @Column(name = "position_ticket", nullable = false)
    private long positionTicket;

    @Column(name = "position_identifier", nullable = false)
    private long positionIdentifier;

    @Column(nullable = false, length = 100)
    private String symbol;

    @Column(nullable = false, length = 4)
    private String direction;

    @Column(nullable = false, precision = 20, scale = 8)
    private BigDecimal volume;

    @Column(name = "open_price", nullable = false, precision = 20, scale = 10)
    private BigDecimal openPrice;

    @Column(name = "stop_loss", nullable = false, precision = 20, scale = 10)
    private BigDecimal stopLoss;

    @Column(name = "take_profit", nullable = false, precision = 20, scale = 10)
    private BigDecimal takeProfit;

    @Column(nullable = false, precision = 20, scale = 8)
    private BigDecimal profit;

    @Column(nullable = false, precision = 20, scale = 8)
    private BigDecimal swap;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "observed_at", nullable = false)
    private Instant observedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getAccountId() { return accountId; }
    public void setAccountId(String accountId) { this.accountId = accountId; }
    public String getBrokerServer() { return brokerServer; }
    public void setBrokerServer(String brokerServer) { this.brokerServer = brokerServer; }
    public String getTerminalId() { return terminalId; }
    public void setTerminalId(String terminalId) { this.terminalId = terminalId; }
    public long getPositionTicket() { return positionTicket; }
    public void setPositionTicket(long positionTicket) { this.positionTicket = positionTicket; }
    public long getPositionIdentifier() { return positionIdentifier; }
    public void setPositionIdentifier(long positionIdentifier) { this.positionIdentifier = positionIdentifier; }
    public String getSymbol() { return symbol; }
    public void setSymbol(String symbol) { this.symbol = symbol; }
    public String getDirection() { return direction; }
    public void setDirection(String direction) { this.direction = direction; }
    public BigDecimal getVolume() { return volume; }
    public void setVolume(BigDecimal volume) { this.volume = volume; }
    public BigDecimal getOpenPrice() { return openPrice; }
    public void setOpenPrice(BigDecimal openPrice) { this.openPrice = openPrice; }
    public BigDecimal getStopLoss() { return stopLoss; }
    public void setStopLoss(BigDecimal stopLoss) { this.stopLoss = stopLoss; }
    public BigDecimal getTakeProfit() { return takeProfit; }
    public void setTakeProfit(BigDecimal takeProfit) { this.takeProfit = takeProfit; }
    public BigDecimal getProfit() { return profit; }
    public void setProfit(BigDecimal profit) { this.profit = profit; }
    public BigDecimal getSwap() { return swap; }
    public void setSwap(BigDecimal swap) { this.swap = swap; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Instant getObservedAt() { return observedAt; }
    public void setObservedAt(Instant observedAt) { this.observedAt = observedAt; }
}
