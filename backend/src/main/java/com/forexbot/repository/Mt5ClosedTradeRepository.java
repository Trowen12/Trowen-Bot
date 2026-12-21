package com.forexbot.repository;

import com.forexbot.entity.Mt5ClosedTrade;
import com.forexbot.service.StrategyPerformanceSample;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface Mt5ClosedTradeRepository extends JpaRepository<Mt5ClosedTrade, UUID> {
    Optional<Mt5ClosedTrade> findByAccountIdAndBrokerServerAndTerminalIdAndDealTicket(
            String accountId, String brokerServer, String terminalId, long dealTicket);

    List<Mt5ClosedTrade> findTop100ByAccountIdAndBrokerServerAndTerminalIdOrderByClosedAtDesc(
            String accountId, String brokerServer, String terminalId);

    @Query("""
            select coalesce(sum(trade.realizedPnl), 0)
            from Mt5ClosedTrade trade
            where trade.accountId = :accountId
              and trade.brokerServer = :brokerServer
              and trade.terminalId = :terminalId
              and trade.closedAt >= :since
            """)
    BigDecimal sumRealizedPnlSince(
            @Param("accountId") String accountId,
            @Param("brokerServer") String brokerServer,
            @Param("terminalId") String terminalId,
            @Param("since") Instant since);

    @Query("""
            select new com.forexbot.service.StrategyPerformanceSample(
                decision.strategyName, trade.positionIdentifier, sum(trade.realizedPnl))
            from Mt5ClosedTrade trade, Mt5ExecutionReport report, TradeCommand command,
                 StrategyDecision decision
            where trade.accountId = :accountId
              and trade.brokerServer = :brokerServer
              and trade.terminalId = :terminalId
              and report.accountId = trade.accountId
              and report.brokerServer = trade.brokerServer
              and report.terminalId = trade.terminalId
              and report.brokerPositionId = trade.positionIdentifier
              and report.resultStatus in ('FILLED', 'PARTIALLY_FILLED')
              and report.executedVolume > 0
              and command.id = report.commandId
              and command.commandType = 'OPEN_MARKET'
              and command.signalId = decision.id
              and decision.accountId = trade.accountId
              and decision.brokerServer = trade.brokerServer
              and decision.terminalId = trade.terminalId
              and trade.closedAt >= :since
              and trade.closedAt <= :now
              and (
                  select count(distinct priorReport.commandId)
                  from Mt5ExecutionReport priorReport
                  where priorReport.accountId = trade.accountId
                    and priorReport.brokerServer = trade.brokerServer
                    and priorReport.terminalId = trade.terminalId
                    and priorReport.brokerPositionId = trade.positionIdentifier
                    and priorReport.resultStatus in ('FILLED', 'PARTIALLY_FILLED')
                    and priorReport.executedVolume > 0
              ) = 1
            group by decision.strategyName, trade.positionIdentifier
            """)
    List<StrategyPerformanceSample> findStrategyPerformanceSamples(
            @Param("accountId") String accountId,
            @Param("brokerServer") String brokerServer,
            @Param("terminalId") String terminalId,
            @Param("since") Instant since,
            @Param("now") Instant now);
}
