package com.forexbot.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "mt5_execution_reports")
public class Mt5ExecutionReport {
    @Id
    @Column(name = "command_id")
    private UUID commandId;

    @Column(name = "account_id", nullable = false, length = 200)
    private String accountId;

    @Column(name = "broker_server", nullable = false, length = 100)
    private String brokerServer;

    @Column(name = "terminal_id", nullable = false, length = 200)
    private String terminalId;

    @Column(name = "result_status", nullable = false, length = 30)
    private String resultStatus;

    @Column(name = "broker_retcode", nullable = false)
    private int brokerRetcode;

    @Column(name = "broker_order_id", nullable = false)
    private long brokerOrderId;

    @Column(name = "broker_deal_id", nullable = false)
    private long brokerDealId;

    @Column(name = "broker_position_id", nullable = false)
    private long brokerPositionId;

    @Column(name = "requested_volume", nullable = false, precision = 20, scale = 8)
    private BigDecimal requestedVolume;

    @Column(name = "executed_volume", nullable = false, precision = 20, scale = 8)
    private BigDecimal executedVolume;

    @Column(name = "executed_price", nullable = false, precision = 20, scale = 10)
    private BigDecimal executedPrice;

    @Column(name = "broker_comment")
    private String brokerComment;

    @Column(name = "reported_at", nullable = false)
    private Instant reportedAt;

    public UUID getCommandId() { return commandId; }
    public void setCommandId(UUID commandId) { this.commandId = commandId; }
    public String getAccountId() { return accountId; }
    public void setAccountId(String accountId) { this.accountId = accountId; }
    public String getBrokerServer() { return brokerServer; }
    public void setBrokerServer(String brokerServer) { this.brokerServer = brokerServer; }
    public String getTerminalId() { return terminalId; }
    public void setTerminalId(String terminalId) { this.terminalId = terminalId; }
    public String getResultStatus() { return resultStatus; }
    public void setResultStatus(String resultStatus) { this.resultStatus = resultStatus; }
    public int getBrokerRetcode() { return brokerRetcode; }
    public void setBrokerRetcode(int brokerRetcode) { this.brokerRetcode = brokerRetcode; }
    public long getBrokerOrderId() { return brokerOrderId; }
    public void setBrokerOrderId(long brokerOrderId) { this.brokerOrderId = brokerOrderId; }
    public long getBrokerDealId() { return brokerDealId; }
    public void setBrokerDealId(long brokerDealId) { this.brokerDealId = brokerDealId; }
    public long getBrokerPositionId() { return brokerPositionId; }
    public void setBrokerPositionId(long brokerPositionId) { this.brokerPositionId = brokerPositionId; }
    public BigDecimal getRequestedVolume() { return requestedVolume; }
    public void setRequestedVolume(BigDecimal requestedVolume) { this.requestedVolume = requestedVolume; }
    public BigDecimal getExecutedVolume() { return executedVolume; }
    public void setExecutedVolume(BigDecimal executedVolume) { this.executedVolume = executedVolume; }
    public BigDecimal getExecutedPrice() { return executedPrice; }
    public void setExecutedPrice(BigDecimal executedPrice) { this.executedPrice = executedPrice; }
    public String getBrokerComment() { return brokerComment; }
    public void setBrokerComment(String brokerComment) { this.brokerComment = brokerComment; }
    public Instant getReportedAt() { return reportedAt; }
    public void setReportedAt(Instant reportedAt) { this.reportedAt = reportedAt; }
}
