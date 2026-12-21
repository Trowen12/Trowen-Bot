package com.forexbot.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDateTime;

@Entity
@Table(name = "broker_time_zone_observations")
public class BrokerTimeZoneObservation {
    @Id
    @Column(name = "broker_server", length = 100)
    private String brokerServer;

    @Column(name = "broker_name", length = 100)
    private String brokerName;

    @Column(name = "account_currency", length = 10)
    private String accountCurrency;

    @Column(name = "utc_offset_seconds", nullable = false)
    private Integer utcOffsetSeconds;

    @Column(name = "server_time_local")
    private LocalDateTime serverTimeLocal;

    @Column(name = "observed_at", nullable = false)
    private Instant observedAt;

    @Column(name = "candidate_zone_ids", columnDefinition = "TEXT")
    private String candidateZoneIds;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public String getBrokerServer() { return brokerServer; }
    public void setBrokerServer(String brokerServer) { this.brokerServer = brokerServer; }
    public String getBrokerName() { return brokerName; }
    public void setBrokerName(String brokerName) { this.brokerName = brokerName; }
    public String getAccountCurrency() { return accountCurrency; }
    public void setAccountCurrency(String accountCurrency) { this.accountCurrency = accountCurrency; }
    public Integer getUtcOffsetSeconds() { return utcOffsetSeconds; }
    public void setUtcOffsetSeconds(Integer utcOffsetSeconds) { this.utcOffsetSeconds = utcOffsetSeconds; }
    public LocalDateTime getServerTimeLocal() { return serverTimeLocal; }
    public void setServerTimeLocal(LocalDateTime serverTimeLocal) { this.serverTimeLocal = serverTimeLocal; }
    public Instant getObservedAt() { return observedAt; }
    public void setObservedAt(Instant observedAt) { this.observedAt = observedAt; }
    public String getCandidateZoneIds() { return candidateZoneIds; }
    public void setCandidateZoneIds(String candidateZoneIds) { this.candidateZoneIds = candidateZoneIds; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
