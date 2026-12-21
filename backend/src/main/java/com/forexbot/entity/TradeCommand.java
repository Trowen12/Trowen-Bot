package com.forexbot.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "order_commands")
public class TradeCommand {
    @Id
    private UUID id;

    @Column(name = "account_id", nullable = false, length = 200)
    private String accountId;

    @Column(name = "idempotency_key", nullable = false, length = 150)
    private String idempotencyKey;

    @Column(nullable = false, length = 20)
    private String symbol;

    @Column(nullable = false, length = 10)
    private String direction;

    @Column(nullable = false, precision = 20, scale = 8)
    private BigDecimal volume;

    @Column(name = "stop_loss", precision = 20, scale = 10)
    private BigDecimal stopLoss;

    @Column(name = "take_profit", precision = 20, scale = 10)
    private BigDecimal takeProfit;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(nullable = false, length = 30)
    private String status;

    @Column(name = "risk_explanation", nullable = false)
    private String riskExplanation;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "command_type", nullable = false, length = 30)
    private String commandType;

    @Column(name = "broker_server", length = 100)
    private String brokerServer;

    @Column(name = "terminal_id", length = 200)
    private String terminalId;

    @Column(name = "execution_mode", length = 30)
    private String executionMode;

    @Column(name = "target_position_ticket")
    private Long targetPositionTicket;

    @Column(name = "target_position_identifier")
    private Long targetPositionIdentifier;

    @Column(name = "claimed_at")
    private Instant claimedAt;

    @Column(name = "signal_id")
    private UUID signalId;

    @Column(name = "reference_price", precision = 20, scale = 10)
    private BigDecimal referencePrice;

    @Column(name = "max_slippage_ticks")
    private Integer maxSlippageTicks;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getAccountId() { return accountId; }
    public void setAccountId(String accountId) { this.accountId = accountId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public String getSymbol() { return symbol; }
    public void setSymbol(String symbol) { this.symbol = symbol; }
    public String getDirection() { return direction; }
    public void setDirection(String direction) { this.direction = direction; }
    public BigDecimal getVolume() { return volume; }
    public void setVolume(BigDecimal volume) { this.volume = volume; }
    public BigDecimal getStopLoss() { return stopLoss; }
    public void setStopLoss(BigDecimal stopLoss) { this.stopLoss = stopLoss; }
    public BigDecimal getTakeProfit() { return takeProfit; }
    public void setTakeProfit(BigDecimal takeProfit) { this.takeProfit = takeProfit; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getRiskExplanation() { return riskExplanation; }
    public void setRiskExplanation(String riskExplanation) { this.riskExplanation = riskExplanation; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public String getCommandType() { return commandType; }
    public void setCommandType(String commandType) { this.commandType = commandType; }
    public String getBrokerServer() { return brokerServer; }
    public void setBrokerServer(String brokerServer) { this.brokerServer = brokerServer; }
    public String getTerminalId() { return terminalId; }
    public void setTerminalId(String terminalId) { this.terminalId = terminalId; }
    public String getExecutionMode() { return executionMode; }
    public void setExecutionMode(String executionMode) { this.executionMode = executionMode; }
    public Long getTargetPositionTicket() { return targetPositionTicket; }
    public void setTargetPositionTicket(Long targetPositionTicket) { this.targetPositionTicket = targetPositionTicket; }
    public Long getTargetPositionIdentifier() { return targetPositionIdentifier; }
    public void setTargetPositionIdentifier(Long targetPositionIdentifier) { this.targetPositionIdentifier = targetPositionIdentifier; }
    public Instant getClaimedAt() { return claimedAt; }
    public void setClaimedAt(Instant claimedAt) { this.claimedAt = claimedAt; }
    public UUID getSignalId() { return signalId; }
    public void setSignalId(UUID signalId) { this.signalId = signalId; }
    public BigDecimal getReferencePrice() { return referencePrice; }
    public void setReferencePrice(BigDecimal referencePrice) { this.referencePrice = referencePrice; }
    public Integer getMaxSlippageTicks() { return maxSlippageTicks; }
    public void setMaxSlippageTicks(Integer maxSlippageTicks) { this.maxSlippageTicks = maxSlippageTicks; }
}
