
package com.forexbot.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "account_snapshots")
public class AccountSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "broker", nullable = false, length = 40)
    private String broker;

    @Column(name = "account_login", length = 80)
    private String accountLogin;

    @Column(name = "account_currency", length = 10)
    private String accountCurrency;

    @Column(name = "balance", precision = 20, scale = 8)
    private BigDecimal balance;

    @Column(name = "equity", precision = 20, scale = 8)
    private BigDecimal equity;

    @Column(name = "free_margin", precision = 20, scale = 8)
    private BigDecimal freeMargin;

    @Column(name = "margin_level", precision = 20, scale = 8)
    private BigDecimal marginLevel;

    @Column(name = "broker_name", length = 100)
    private String brokerName;

    @Column(name = "broker_server", length = 100)
    private String brokerServer;

    @Column(name = "used_margin", precision = 20, scale = 8)
    private BigDecimal usedMargin;

    @Column(name = "leverage")
    private Long leverage;

    @Column(name = "trading_allowed")
    private Boolean tradingAllowed;

    @Column(name = "account_type", nullable = false, length = 20)
    private String accountType = "UNKNOWN";

    @Column(name = "account_trade_mode")
    private Integer accountTradeMode;

    @Column(name = "stop_out_mode")
    private Integer stopOutMode;

    @Column(name = "stop_out_level", precision = 20, scale = 8)
    private BigDecimal stopOutLevel;

    @Column(name = "account_connected", nullable = false)
    private Boolean accountConnected = true;

    @Column(name = "terminal_id", length = 200)
    private String terminalId;

    @Column(name = "heartbeat_at")
    private Instant heartbeatAt;

    @Column(name = "captured_at", nullable = false)
    private Instant capturedAt;

    public AccountSnapshot() {
    }

    public Long getId() {
        return id;
    }

    public String getBroker() {
        return broker;
    }

    public void setBroker(String broker) {
        this.broker = broker;
    }

    public String getAccountLogin() {
        return accountLogin;
    }

    public void setAccountLogin(String accountLogin) {
        this.accountLogin = accountLogin;
    }

    public String getAccountCurrency() {
        return accountCurrency;
    }

    public void setAccountCurrency(String accountCurrency) {
        this.accountCurrency = accountCurrency;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public void setBalance(BigDecimal balance) {
        this.balance = balance;
    }

    public BigDecimal getEquity() {
        return equity;
    }

    public void setEquity(BigDecimal equity) {
        this.equity = equity;
    }

    public BigDecimal getFreeMargin() {
        return freeMargin;
    }

    public void setFreeMargin(BigDecimal freeMargin) {
        this.freeMargin = freeMargin;
    }

    public BigDecimal getMarginLevel() {
        return marginLevel;
    }

    public void setMarginLevel(BigDecimal marginLevel) {
        this.marginLevel = marginLevel;
    }

    public String getBrokerName() { return brokerName; }
    public void setBrokerName(String brokerName) { this.brokerName = brokerName; }
    public String getBrokerServer() { return brokerServer; }
    public void setBrokerServer(String brokerServer) { this.brokerServer = brokerServer; }
    public BigDecimal getUsedMargin() { return usedMargin; }
    public void setUsedMargin(BigDecimal usedMargin) { this.usedMargin = usedMargin; }
    public Long getLeverage() { return leverage; }
    public void setLeverage(Long leverage) { this.leverage = leverage; }
    public Boolean getTradingAllowed() { return tradingAllowed; }
    public void setTradingAllowed(Boolean tradingAllowed) { this.tradingAllowed = tradingAllowed; }
    public String getAccountType() { return accountType; }
    public void setAccountType(String accountType) { this.accountType = accountType; }
    public Integer getAccountTradeMode() { return accountTradeMode; }
    public void setAccountTradeMode(Integer accountTradeMode) { this.accountTradeMode = accountTradeMode; }
    public Integer getStopOutMode() { return stopOutMode; }
    public void setStopOutMode(Integer stopOutMode) { this.stopOutMode = stopOutMode; }
    public BigDecimal getStopOutLevel() { return stopOutLevel; }
    public void setStopOutLevel(BigDecimal stopOutLevel) { this.stopOutLevel = stopOutLevel; }
    public Boolean getAccountConnected() { return accountConnected; }
    public void setAccountConnected(Boolean accountConnected) { this.accountConnected = accountConnected; }
    public String getTerminalId() { return terminalId; }
    public void setTerminalId(String terminalId) { this.terminalId = terminalId; }
    public Instant getHeartbeatAt() { return heartbeatAt; }
    public void setHeartbeatAt(Instant heartbeatAt) { this.heartbeatAt = heartbeatAt; }

    public Instant getCapturedAt() {
        return capturedAt;
    }

    public void setCapturedAt(Instant capturedAt) {
        this.capturedAt = capturedAt;
    }
}
