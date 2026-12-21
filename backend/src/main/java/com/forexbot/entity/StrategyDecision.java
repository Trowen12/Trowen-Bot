package com.forexbot.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "strategy_decisions",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_strategy_decision_candle",
                columnNames = {"account_id", "terminal_id", "symbol", "strategy_name", "source_candle_time"}))
public class StrategyDecision {
    @Id
    private UUID id;

    @Column(name = "account_id", nullable = false, length = 200)
    private String accountId;

    @Column(name = "broker_server", nullable = false, length = 100)
    private String brokerServer;

    @Column(name = "terminal_id", nullable = false, length = 200)
    private String terminalId;

    @Column(nullable = false, length = 20)
    private String symbol;

    @Column(name = "broker_symbol", nullable = false, length = 50)
    private String brokerSymbol;

    @Column(nullable = false, length = 10)
    private String timeframe;

    @Column(name = "strategy_name", nullable = false, length = 100)
    private String strategyName;

    @Column(nullable = false, length = 10)
    private String direction;

    @Column(name = "entry_price", precision = 20, scale = 10)
    private BigDecimal entryPrice;

    @Column(name = "stop_loss", precision = 20, scale = 10)
    private BigDecimal stopLoss;

    @Column(name = "take_profit", precision = 20, scale = 10)
    private BigDecimal takeProfit;

    @Column(name = "risk_reward_ratio", precision = 12, scale = 6)
    private BigDecimal riskRewardRatio;

    @Column(name = "signal_strength", precision = 8, scale = 6)
    private BigDecimal signalStrength;

    @Column(name = "supporting_indicators", nullable = false, columnDefinition = "TEXT")
    private String supportingIndicators;

    @Column(name = "entry_conditions", nullable = false, columnDefinition = "TEXT")
    private String entryConditions;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String explanation;

    @Column(name = "data_status", nullable = false, length = 30)
    private String dataStatus;

    @Column(name = "decision_status", nullable = false, length = 40)
    private String decisionStatus;

    @Column(name = "risk_amount", precision = 20, scale = 8)
    private BigDecimal riskAmount;

    @Column(name = "approved_volume", precision = 20, scale = 8)
    private BigDecimal approvedVolume;

    @Column(name = "risk_explanation", columnDefinition = "TEXT")
    private String riskExplanation;

    @Column(name = "minimum_risk_usd", precision = 20, scale = 8)
    private BigDecimal minimumRiskUsd;

    @Column(name = "maximum_risk_usd", precision = 20, scale = 8)
    private BigDecimal maximumRiskUsd;

    @Column(name = "selected_risk_usd", precision = 20, scale = 8)
    private BigDecimal selectedRiskUsd;

    @Column(name = "permitted_risk_usd", precision = 20, scale = 8)
    private BigDecimal permittedRiskUsd;

    @Column(name = "actual_risk_usd", precision = 20, scale = 8)
    private BigDecimal actualRiskUsd;

    @Column(name = "risk_percent_of_equity", precision = 12, scale = 8)
    private BigDecimal riskPercentOfEquity;

    @Column(name = "selected_risk_level", length = 30)
    private String selectedRiskLevel;

    @Column(name = "risk_selection_reason", columnDefinition = "TEXT")
    private String riskSelectionReason;

    @Column(name = "expected_profit_usd", precision = 20, scale = 8)
    private BigDecimal expectedProfitUsd;

    @Column(name = "remaining_daily_loss_usd", precision = 20, scale = 8)
    private BigDecimal remainingDailyLossUsd;

    @Column(name = "remaining_weekly_loss_usd", precision = 20, scale = 8)
    private BigDecimal remainingWeeklyLossUsd;

    @Column(name = "command_id")
    private UUID commandId;

    @Column(name = "source_candle_time", nullable = false)
    private Instant sourceCandleTime;

    @Column(name = "evaluated_at", nullable = false)
    private Instant evaluatedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getAccountId() { return accountId; }
    public void setAccountId(String accountId) { this.accountId = accountId; }
    public String getBrokerServer() { return brokerServer; }
    public void setBrokerServer(String brokerServer) { this.brokerServer = brokerServer; }
    public String getTerminalId() { return terminalId; }
    public void setTerminalId(String terminalId) { this.terminalId = terminalId; }
    public String getSymbol() { return symbol; }
    public void setSymbol(String symbol) { this.symbol = symbol; }
    public String getBrokerSymbol() { return brokerSymbol; }
    public void setBrokerSymbol(String brokerSymbol) { this.brokerSymbol = brokerSymbol; }
    public String getTimeframe() { return timeframe; }
    public void setTimeframe(String timeframe) { this.timeframe = timeframe; }
    public String getStrategyName() { return strategyName; }
    public void setStrategyName(String strategyName) { this.strategyName = strategyName; }
    public String getDirection() { return direction; }
    public void setDirection(String direction) { this.direction = direction; }
    public BigDecimal getEntryPrice() { return entryPrice; }
    public void setEntryPrice(BigDecimal entryPrice) { this.entryPrice = entryPrice; }
    public BigDecimal getStopLoss() { return stopLoss; }
    public void setStopLoss(BigDecimal stopLoss) { this.stopLoss = stopLoss; }
    public BigDecimal getTakeProfit() { return takeProfit; }
    public void setTakeProfit(BigDecimal takeProfit) { this.takeProfit = takeProfit; }
    public BigDecimal getRiskRewardRatio() { return riskRewardRatio; }
    public void setRiskRewardRatio(BigDecimal riskRewardRatio) { this.riskRewardRatio = riskRewardRatio; }
    public BigDecimal getSignalStrength() { return signalStrength; }
    public void setSignalStrength(BigDecimal signalStrength) { this.signalStrength = signalStrength; }
    public String getSupportingIndicators() { return supportingIndicators; }
    public void setSupportingIndicators(String supportingIndicators) { this.supportingIndicators = supportingIndicators; }
    public String getEntryConditions() { return entryConditions; }
    public void setEntryConditions(String entryConditions) { this.entryConditions = entryConditions; }
    public String getExplanation() { return explanation; }
    public void setExplanation(String explanation) { this.explanation = explanation; }
    public String getDataStatus() { return dataStatus; }
    public void setDataStatus(String dataStatus) { this.dataStatus = dataStatus; }
    public String getDecisionStatus() { return decisionStatus; }
    public void setDecisionStatus(String decisionStatus) { this.decisionStatus = decisionStatus; }
    public BigDecimal getRiskAmount() { return riskAmount; }
    public void setRiskAmount(BigDecimal riskAmount) { this.riskAmount = riskAmount; }
    public BigDecimal getApprovedVolume() { return approvedVolume; }
    public void setApprovedVolume(BigDecimal approvedVolume) { this.approvedVolume = approvedVolume; }
    public String getRiskExplanation() { return riskExplanation; }
    public void setRiskExplanation(String riskExplanation) { this.riskExplanation = riskExplanation; }
    public BigDecimal getMinimumRiskUsd() { return minimumRiskUsd; }
    public void setMinimumRiskUsd(BigDecimal minimumRiskUsd) { this.minimumRiskUsd = minimumRiskUsd; }
    public BigDecimal getMaximumRiskUsd() { return maximumRiskUsd; }
    public void setMaximumRiskUsd(BigDecimal maximumRiskUsd) { this.maximumRiskUsd = maximumRiskUsd; }
    public BigDecimal getSelectedRiskUsd() { return selectedRiskUsd; }
    public void setSelectedRiskUsd(BigDecimal selectedRiskUsd) { this.selectedRiskUsd = selectedRiskUsd; }
    public BigDecimal getPermittedRiskUsd() { return permittedRiskUsd; }
    public void setPermittedRiskUsd(BigDecimal permittedRiskUsd) { this.permittedRiskUsd = permittedRiskUsd; }
    public BigDecimal getActualRiskUsd() { return actualRiskUsd; }
    public void setActualRiskUsd(BigDecimal actualRiskUsd) { this.actualRiskUsd = actualRiskUsd; }
    public BigDecimal getRiskPercentOfEquity() { return riskPercentOfEquity; }
    public void setRiskPercentOfEquity(BigDecimal riskPercentOfEquity) { this.riskPercentOfEquity = riskPercentOfEquity; }
    public String getSelectedRiskLevel() { return selectedRiskLevel; }
    public void setSelectedRiskLevel(String selectedRiskLevel) { this.selectedRiskLevel = selectedRiskLevel; }
    public String getRiskSelectionReason() { return riskSelectionReason; }
    public void setRiskSelectionReason(String riskSelectionReason) { this.riskSelectionReason = riskSelectionReason; }
    public BigDecimal getExpectedProfitUsd() { return expectedProfitUsd; }
    public void setExpectedProfitUsd(BigDecimal expectedProfitUsd) { this.expectedProfitUsd = expectedProfitUsd; }
    public BigDecimal getRemainingDailyLossUsd() { return remainingDailyLossUsd; }
    public void setRemainingDailyLossUsd(BigDecimal remainingDailyLossUsd) { this.remainingDailyLossUsd = remainingDailyLossUsd; }
    public BigDecimal getRemainingWeeklyLossUsd() { return remainingWeeklyLossUsd; }
    public void setRemainingWeeklyLossUsd(BigDecimal remainingWeeklyLossUsd) { this.remainingWeeklyLossUsd = remainingWeeklyLossUsd; }
    public UUID getCommandId() { return commandId; }
    public void setCommandId(UUID commandId) { this.commandId = commandId; }
    public Instant getSourceCandleTime() { return sourceCandleTime; }
    public void setSourceCandleTime(Instant sourceCandleTime) { this.sourceCandleTime = sourceCandleTime; }
    public Instant getEvaluatedAt() { return evaluatedAt; }
    public void setEvaluatedAt(Instant evaluatedAt) { this.evaluatedAt = evaluatedAt; }
}
