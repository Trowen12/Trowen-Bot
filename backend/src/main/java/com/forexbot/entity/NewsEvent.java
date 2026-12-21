package com.forexbot.entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "news_events")
public class NewsEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String source;

    @Column(name = "external_id", length = 200)
    private String externalId;

    @Column(nullable = false)
    private String headline;

    @Column(columnDefinition = "TEXT")
    private String body;

    @Column(name = "affected_currencies", length = 100)
    private String affectedCurrencies;

    @Column(name = "impact_level", length = 30)
    private String impactLevel;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    @Column(name = "source_url", columnDefinition = "TEXT")
    private String sourceUrl;

    @Column(length = 3)
    private String country;

    @Column(name = "event_name", length = 300)
    private String eventName;

    @Column(name = "event_category", length = 100)
    private String eventCategory;

    @Column(name = "previous_value")
    private String previousValue;

    @Column(name = "forecast_value")
    private String forecastValue;

    @Column(name = "actual_value")
    private String actualValue;

    @Column(name = "revised_previous_value")
    private String revisedPreviousValue;

    @Column(name = "data_as_of")
    private Instant dataAsOf;

    @Column(nullable = false, length = 30)
    private String status = "RECEIVED";

    public Long getId() { return id; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public String getExternalId() { return externalId; }
    public void setExternalId(String externalId) { this.externalId = externalId; }
    public String getHeadline() { return headline; }
    public void setHeadline(String headline) { this.headline = headline; }
    public String getBody() { return body; }
    public void setBody(String body) { this.body = body; }
    public String getAffectedCurrencies() { return affectedCurrencies; }
    public void setAffectedCurrencies(String affectedCurrencies) { this.affectedCurrencies = affectedCurrencies; }
    public String getImpactLevel() { return impactLevel; }
    public void setImpactLevel(String impactLevel) { this.impactLevel = impactLevel; }
    public Instant getPublishedAt() { return publishedAt; }
    public void setPublishedAt(Instant publishedAt) { this.publishedAt = publishedAt; }
    public Instant getReceivedAt() { return receivedAt; }
    public void setReceivedAt(Instant receivedAt) { this.receivedAt = receivedAt; }
    public String getSourceUrl() { return sourceUrl; }
    public void setSourceUrl(String sourceUrl) { this.sourceUrl = sourceUrl; }
    public String getCountry() { return country; }
    public void setCountry(String country) { this.country = country; }
    public String getEventName() { return eventName; }
    public void setEventName(String eventName) { this.eventName = eventName; }
    public String getEventCategory() { return eventCategory; }
    public void setEventCategory(String eventCategory) { this.eventCategory = eventCategory; }
    public String getPreviousValue() { return previousValue; }
    public void setPreviousValue(String previousValue) { this.previousValue = previousValue; }
    public String getForecastValue() { return forecastValue; }
    public void setForecastValue(String forecastValue) { this.forecastValue = forecastValue; }
    public String getActualValue() { return actualValue; }
    public void setActualValue(String actualValue) { this.actualValue = actualValue; }
    public String getRevisedPreviousValue() { return revisedPreviousValue; }
    public void setRevisedPreviousValue(String revisedPreviousValue) { this.revisedPreviousValue = revisedPreviousValue; }
    public Instant getDataAsOf() { return dataAsOf; }
    public void setDataAsOf(Instant dataAsOf) { this.dataAsOf = dataAsOf; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}
