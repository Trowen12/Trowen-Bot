package com.forexbot.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "mt5_execution_audit_events")
public class Mt5ExecutionAuditEvent {
    @Id
    private UUID id;

    @Column(name = "command_id")
    private UUID commandId;

    @Column(name = "event_type", nullable = false, length = 40)
    private String eventType;

    @Column(name = "account_id", nullable = false, length = 200)
    private String accountId;

    @Column(name = "broker_server", nullable = false, length = 100)
    private String brokerServer;

    @Column(name = "terminal_id", nullable = false, length = 200)
    private String terminalId;

    @Column(name = "command_status", length = 30)
    private String commandStatus;

    @Column(name = "details")
    private String details;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getCommandId() { return commandId; }
    public void setCommandId(UUID commandId) { this.commandId = commandId; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public String getAccountId() { return accountId; }
    public void setAccountId(String accountId) { this.accountId = accountId; }
    public String getBrokerServer() { return brokerServer; }
    public void setBrokerServer(String brokerServer) { this.brokerServer = brokerServer; }
    public String getTerminalId() { return terminalId; }
    public void setTerminalId(String terminalId) { this.terminalId = terminalId; }
    public String getCommandStatus() { return commandStatus; }
    public void setCommandStatus(String commandStatus) { this.commandStatus = commandStatus; }
    public String getDetails() { return details; }
    public void setDetails(String details) { this.details = details; }
    public Instant getOccurredAt() { return occurredAt; }
    public void setOccurredAt(Instant occurredAt) { this.occurredAt = occurredAt; }
}
