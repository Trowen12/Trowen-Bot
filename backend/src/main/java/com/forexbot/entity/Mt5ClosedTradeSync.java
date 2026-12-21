package com.forexbot.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "mt5_closed_trade_syncs",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_mt5_closed_trade_sync_identity",
                columnNames = {"account_id", "broker_server", "terminal_id"}))
public class Mt5ClosedTradeSync {
    @Id
    private UUID id;

    @Column(name = "account_id", nullable = false, length = 200)
    private String accountId;

    @Column(name = "broker_server", nullable = false, length = 100)
    private String brokerServer;

    @Column(name = "terminal_id", nullable = false, length = 200)
    private String terminalId;

    @Column(name = "synced_at", nullable = false)
    private Instant syncedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getAccountId() { return accountId; }
    public void setAccountId(String accountId) { this.accountId = accountId; }
    public String getBrokerServer() { return brokerServer; }
    public void setBrokerServer(String brokerServer) { this.brokerServer = brokerServer; }
    public String getTerminalId() { return terminalId; }
    public void setTerminalId(String terminalId) { this.terminalId = terminalId; }
    public Instant getSyncedAt() { return syncedAt; }
    public void setSyncedAt(Instant syncedAt) { this.syncedAt = syncedAt; }
}
