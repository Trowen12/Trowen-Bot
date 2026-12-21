package com.forexbot.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "news_provider_syncs")
public class NewsProviderSync {
    @Id
    private UUID id;

    @Column(nullable = false, length = 50)
    private String provider;

    @Column(nullable = false, length = 30)
    private String status;

    @Column(name = "ingested_count", nullable = false)
    private int ingestedCount;

    @Column(columnDefinition = "TEXT")
    private String error;

    @Column(name = "synced_at", nullable = false)
    private Instant syncedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public int getIngestedCount() { return ingestedCount; }
    public void setIngestedCount(int ingestedCount) { this.ingestedCount = ingestedCount; }
    public String getError() { return error; }
    public void setError(String error) { this.error = error; }
    public Instant getSyncedAt() { return syncedAt; }
    public void setSyncedAt(Instant syncedAt) { this.syncedAt = syncedAt; }
}
