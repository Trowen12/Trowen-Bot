package com.forexbot.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "accounts")
public class AccountProfile {
    @Id
    @Column(length = 200)
    private String id;

    @Column(name = "account_login", nullable = false, length = 80)
    private String accountLogin;

    @Column(name = "broker_name", nullable = false, length = 100)
    private String brokerName;

    @Column(name = "broker_server", nullable = false, length = 100)
    private String brokerServer;

    @Column(name = "account_currency", nullable = false, length = 10)
    private String accountCurrency;

    @Column(name = "account_type", nullable = false, length = 20)
    private String accountType = "UNKNOWN";

    @Column(name = "account_trade_mode")
    private Integer accountTradeMode;

    @Column(name = "trading_allowed")
    private Boolean tradingAllowed;

    @Column(name = "stop_out_mode")
    private Integer stopOutMode;

    @Column(name = "stop_out_level", precision = 20, scale = 8)
    private BigDecimal stopOutLevel;

    @Column(nullable = false)
    private Boolean active = false;

    @Column(nullable = false)
    private Boolean connected = false;

    @Column(name = "terminal_id", length = 200)
    private String terminalId;

    @Column
    private Long leverage;

    @Column(name = "first_seen_at", nullable = false)
    private Instant firstSeenAt;

    @Column(name = "last_seen_at", nullable = false)
    private Instant lastSeenAt;

    @Column(name = "last_position_snapshot_at")
    private Instant lastPositionSnapshotAt;

    @Column(name = "disconnected_at")
    private Instant disconnectedAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getAccountLogin() { return accountLogin; }
    public void setAccountLogin(String accountLogin) { this.accountLogin = accountLogin; }
    public String getBrokerName() { return brokerName; }
    public void setBrokerName(String brokerName) { this.brokerName = brokerName; }
    public String getBrokerServer() { return brokerServer; }
    public void setBrokerServer(String brokerServer) { this.brokerServer = brokerServer; }
    public String getAccountCurrency() { return accountCurrency; }
    public void setAccountCurrency(String accountCurrency) { this.accountCurrency = accountCurrency; }
    public String getAccountType() { return accountType; }
    public void setAccountType(String accountType) { this.accountType = accountType; }
    public Integer getAccountTradeMode() { return accountTradeMode; }
    public void setAccountTradeMode(Integer accountTradeMode) { this.accountTradeMode = accountTradeMode; }
    public Boolean getTradingAllowed() { return tradingAllowed; }
    public void setTradingAllowed(Boolean tradingAllowed) { this.tradingAllowed = tradingAllowed; }
    public Integer getStopOutMode() { return stopOutMode; }
    public void setStopOutMode(Integer stopOutMode) { this.stopOutMode = stopOutMode; }
    public BigDecimal getStopOutLevel() { return stopOutLevel; }
    public void setStopOutLevel(BigDecimal stopOutLevel) { this.stopOutLevel = stopOutLevel; }
    public Boolean getActive() { return active; }
    public void setActive(Boolean active) { this.active = active; }
    public Boolean getConnected() { return connected; }
    public void setConnected(Boolean connected) { this.connected = connected; }
    public String getTerminalId() { return terminalId; }
    public void setTerminalId(String terminalId) { this.terminalId = terminalId; }
    public Long getLeverage() { return leverage; }
    public void setLeverage(Long leverage) { this.leverage = leverage; }
    public Instant getFirstSeenAt() { return firstSeenAt; }
    public void setFirstSeenAt(Instant firstSeenAt) { this.firstSeenAt = firstSeenAt; }
    public Instant getLastSeenAt() { return lastSeenAt; }
    public void setLastSeenAt(Instant lastSeenAt) { this.lastSeenAt = lastSeenAt; }
    public Instant getLastPositionSnapshotAt() { return lastPositionSnapshotAt; }
    public void setLastPositionSnapshotAt(Instant lastPositionSnapshotAt) {
        this.lastPositionSnapshotAt = lastPositionSnapshotAt;
    }
    public Instant getDisconnectedAt() { return disconnectedAt; }
    public void setDisconnectedAt(Instant disconnectedAt) { this.disconnectedAt = disconnectedAt; }
}
