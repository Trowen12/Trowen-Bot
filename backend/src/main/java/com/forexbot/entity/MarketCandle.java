package com.forexbot.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;

@Entity
@Table(name = "market_candles")
public class MarketCandle {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_id", nullable = false, length = 200)
    private String accountId;

    @Column(nullable = false, length = 100)
    private String broker;

    @Column(nullable = false, length = 50)
    private String symbol;

    @Column(nullable = false, length = 10)
    private String timeframe;

    @Column(name = "candle_time", nullable = false)
    private Instant candleTime;

    @Column(name = "source_time_local")
    private LocalDateTime sourceTimeLocal;

    @Column(name = "source_time_zone", length = 100)
    private String sourceTimeZone;

    @Column(name = "timezone_confidence", length = 30)
    private String timezoneConfidence;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    @Column(name = "open_price", nullable = false, precision = 20, scale = 10)
    private BigDecimal open;

    @Column(name = "high_price", nullable = false, precision = 20, scale = 10)
    private BigDecimal high;

    @Column(name = "low_price", nullable = false, precision = 20, scale = 10)
    private BigDecimal low;

    @Column(name = "close_price", nullable = false, precision = 20, scale = 10)
    private BigDecimal close;

    @Column(name = "tick_volume")
    private Long tickVolume;

    @Column(name = "real_volume", nullable = false)
    private Long realVolume = 0L;

    public Long getId() { return id; }
    public String getAccountId() { return accountId; }
    public void setAccountId(String accountId) { this.accountId = accountId; }
    public String getBroker() { return broker; }
    public void setBroker(String broker) { this.broker = broker; }
    public String getSymbol() { return symbol; }
    public void setSymbol(String symbol) { this.symbol = symbol; }
    public String getTimeframe() { return timeframe; }
    public void setTimeframe(String timeframe) { this.timeframe = timeframe; }
    public Instant getCandleTime() { return candleTime; }
    public void setCandleTime(Instant candleTime) { this.candleTime = candleTime; }
    public LocalDateTime getSourceTimeLocal() { return sourceTimeLocal; }
    public void setSourceTimeLocal(LocalDateTime sourceTimeLocal) { this.sourceTimeLocal = sourceTimeLocal; }
    public String getSourceTimeZone() { return sourceTimeZone; }
    public void setSourceTimeZone(String sourceTimeZone) { this.sourceTimeZone = sourceTimeZone; }
    public String getTimezoneConfidence() { return timezoneConfidence; }
    public void setTimezoneConfidence(String timezoneConfidence) { this.timezoneConfidence = timezoneConfidence; }
    public Instant getReceivedAt() { return receivedAt; }
    public void setReceivedAt(Instant receivedAt) { this.receivedAt = receivedAt; }
    public BigDecimal getOpen() { return open; }
    public void setOpen(BigDecimal open) { this.open = open; }
    public BigDecimal getHigh() { return high; }
    public void setHigh(BigDecimal high) { this.high = high; }
    public BigDecimal getLow() { return low; }
    public void setLow(BigDecimal low) { this.low = low; }
    public BigDecimal getClose() { return close; }
    public void setClose(BigDecimal close) { this.close = close; }
    public Long getTickVolume() { return tickVolume; }
    public void setTickVolume(Long tickVolume) { this.tickVolume = tickVolume; }
    public Long getRealVolume() { return realVolume; }
    public void setRealVolume(Long realVolume) { this.realVolume = realVolume; }
}
