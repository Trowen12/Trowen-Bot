package com.forexbot.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "market_ticks")
public class MarketTick {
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

    @Column(nullable = false, precision = 20, scale = 10)
    private BigDecimal bid;

    @Column(nullable = false, precision = 20, scale = 10)
    private BigDecimal ask;

    @Column(nullable = false, precision = 20, scale = 10)
    private BigDecimal spread;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    @Column(name = "source_time", nullable = false)
    private Instant sourceTime;

    public Long getId() { return id; }
    public String getAccountId() { return accountId; }
    public void setAccountId(String accountId) { this.accountId = accountId; }
    public String getBrokerServer() { return brokerServer; }
    public void setBrokerServer(String brokerServer) { this.brokerServer = brokerServer; }
    public String getSymbol() { return symbol; }
    public void setSymbol(String symbol) { this.symbol = symbol; }
    public String getCanonicalSymbol() { return canonicalSymbol; }
    public void setCanonicalSymbol(String canonicalSymbol) { this.canonicalSymbol = canonicalSymbol; }
    public BigDecimal getBid() { return bid; }
    public void setBid(BigDecimal bid) { this.bid = bid; }
    public BigDecimal getAsk() { return ask; }
    public void setAsk(BigDecimal ask) { this.ask = ask; }
    public BigDecimal getSpread() { return spread; }
    public void setSpread(BigDecimal spread) { this.spread = spread; }
    public Instant getReceivedAt() { return receivedAt; }
    public void setReceivedAt(Instant receivedAt) { this.receivedAt = receivedAt; }
    public Instant getSourceTime() { return sourceTime; }
    public void setSourceTime(Instant sourceTime) { this.sourceTime = sourceTime; }
}
