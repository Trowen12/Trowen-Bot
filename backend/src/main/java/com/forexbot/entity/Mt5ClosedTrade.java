package com.forexbot.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(
        name = "mt5_closed_trades",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_mt5_closed_trade_deal",
                columnNames = {"account_id", "broker_server", "terminal_id", "deal_ticket"}))
public class Mt5ClosedTrade {
    @Id
    private UUID id;

    @Column(name = "account_id", nullable = false, length = 200)
    private String accountId;

    @Column(name = "broker_server", nullable = false, length = 100)
    private String brokerServer;

    @Column(name = "terminal_id", nullable = false, length = 200)
    private String terminalId;

    @Column(name = "deal_ticket", nullable = false)
    private long dealTicket;

    @Column(name = "position_identifier", nullable = false)
    private long positionIdentifier;

    @Column(nullable = false, length = 100)
    private String symbol;

    @Column(name = "realized_pnl", nullable = false, precision = 20, scale = 8)
    private BigDecimal realizedPnl;

    @Column(name = "closed_at", nullable = false)
    private Instant closedAt;

    @Column(name = "source_time_local", nullable = false)
    private LocalDateTime sourceTimeLocal;

    @Column(name = "source_time_zone", nullable = false, length = 100)
    private String sourceTimeZone;

    @Column(name = "timezone_confidence", length = 30)
    private String timezoneConfidence;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getAccountId() { return accountId; }
    public void setAccountId(String accountId) { this.accountId = accountId; }
    public String getBrokerServer() { return brokerServer; }
    public void setBrokerServer(String brokerServer) { this.brokerServer = brokerServer; }
    public String getTerminalId() { return terminalId; }
    public void setTerminalId(String terminalId) { this.terminalId = terminalId; }
    public long getDealTicket() { return dealTicket; }
    public void setDealTicket(long dealTicket) { this.dealTicket = dealTicket; }
    public long getPositionIdentifier() { return positionIdentifier; }
    public void setPositionIdentifier(long positionIdentifier) { this.positionIdentifier = positionIdentifier; }
    public String getSymbol() { return symbol; }
    public void setSymbol(String symbol) { this.symbol = symbol; }
    public BigDecimal getRealizedPnl() { return realizedPnl; }
    public void setRealizedPnl(BigDecimal realizedPnl) { this.realizedPnl = realizedPnl; }
    public Instant getClosedAt() { return closedAt; }
    public void setClosedAt(Instant closedAt) { this.closedAt = closedAt; }
    public LocalDateTime getSourceTimeLocal() { return sourceTimeLocal; }
    public void setSourceTimeLocal(LocalDateTime sourceTimeLocal) { this.sourceTimeLocal = sourceTimeLocal; }
    public String getSourceTimeZone() { return sourceTimeZone; }
    public void setSourceTimeZone(String sourceTimeZone) { this.sourceTimeZone = sourceTimeZone; }
    public String getTimezoneConfidence() { return timezoneConfidence; }
    public void setTimezoneConfidence(String timezoneConfidence) { this.timezoneConfidence = timezoneConfidence; }
    public Instant getReceivedAt() { return receivedAt; }
    public void setReceivedAt(Instant receivedAt) { this.receivedAt = receivedAt; }
}
