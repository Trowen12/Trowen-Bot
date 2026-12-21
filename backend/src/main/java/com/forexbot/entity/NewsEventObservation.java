package com.forexbot.entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "news_event_observations")
public class NewsEventObservation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", nullable = false)
    private Long eventId;

    @Column(name = "observed_at", nullable = false)
    private Instant observedAt;

    @Column(name = "data_as_of", nullable = false)
    private Instant dataAsOf;

    @Column(name = "previous_value")
    private String previousValue;

    @Column(name = "forecast_value")
    private String forecastValue;

    @Column(name = "actual_value")
    private String actualValue;

    @Column(name = "revised_previous_value")
    private String revisedPreviousValue;

    public Long getId() { return id; }
    public Long getEventId() { return eventId; }
    public void setEventId(Long eventId) { this.eventId = eventId; }
    public Instant getObservedAt() { return observedAt; }
    public void setObservedAt(Instant observedAt) { this.observedAt = observedAt; }
    public Instant getDataAsOf() { return dataAsOf; }
    public void setDataAsOf(Instant dataAsOf) { this.dataAsOf = dataAsOf; }
    public String getPreviousValue() { return previousValue; }
    public void setPreviousValue(String previousValue) { this.previousValue = previousValue; }
    public String getForecastValue() { return forecastValue; }
    public void setForecastValue(String forecastValue) { this.forecastValue = forecastValue; }
    public String getActualValue() { return actualValue; }
    public void setActualValue(String actualValue) { this.actualValue = actualValue; }
    public String getRevisedPreviousValue() { return revisedPreviousValue; }
    public void setRevisedPreviousValue(String revisedPreviousValue) { this.revisedPreviousValue = revisedPreviousValue; }
}
