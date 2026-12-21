package com.forexbot.repository;

import com.forexbot.entity.TradeCommand;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.List;

public interface TradeCommandRepository extends JpaRepository<TradeCommand, UUID> {
    Optional<TradeCommand> findByIdempotencyKey(String idempotencyKey);

    long countByAccountIdAndStatusIn(String accountId, List<String> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select command from TradeCommand command where command.id = :id")
    Optional<TradeCommand> findByIdForUpdate(@Param("id") UUID id);

    @Modifying
    @Query(value = """
            UPDATE order_commands
            SET status = 'EXPIRED'
            WHERE account_id = :accountId
              AND broker_server = :brokerServer
              AND terminal_id = :terminalId
              AND status = 'PENDING'
              AND expires_at <= :now
            """, nativeQuery = true)
    int expirePending(
            @Param("accountId") String accountId,
            @Param("brokerServer") String brokerServer,
            @Param("terminalId") String terminalId,
            @Param("now") Instant now);

    @Modifying
    @Query(value = """
            UPDATE order_commands
            SET status = 'CANCELLED'
            WHERE account_id = :accountId
              AND status IN ('CREATED', 'VALIDATED', 'APPROVED', 'PENDING')
            """, nativeQuery = true)
    int cancelForAccount(@Param("accountId") String accountId);

    @Modifying
    @Query(value = """
            UPDATE order_commands
            SET status = 'CANCELLED'
            WHERE account_id = :accountId
              AND command_type = 'OPEN_MARKET'
              AND status IN ('CREATED', 'VALIDATED', 'APPROVED', 'PENDING')
            """, nativeQuery = true)
    int cancelPendingEntriesForAccount(@Param("accountId") String accountId);

    @Query(value = """
            SELECT * FROM order_commands
            WHERE account_id = :accountId
              AND broker_server = :brokerServer
              AND terminal_id = :terminalId
              AND execution_mode = CASE
                  WHEN :executionMode = 'DEMO_AUTOMATED' THEN 'DEMO_AUTOMATED'
                  WHEN :executionMode = 'LIVE_AUTOMATED' THEN 'LIVE_AUTOMATED'
                  WHEN :executionMode = 'CONTEST_AUTOMATED' THEN 'CONTEST_AUTOMATED'
                  ELSE 'NONE'
                END
              AND status = 'PENDING'
              AND expires_at > :now
              AND (:allowEntries = TRUE OR command_type <> 'OPEN_MARKET')
              AND (:emergencyStopped = FALSE OR command_type = 'CLOSE_POSITION')
            ORDER BY created_at ASC
            LIMIT 1
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<TradeCommand> lockNextForTerminal(
            @Param("accountId") String accountId,
            @Param("brokerServer") String brokerServer,
            @Param("terminalId") String terminalId,
            @Param("allowEntries") boolean allowEntries,
            @Param("executionMode") String executionMode,
            @Param("emergencyStopped") boolean emergencyStopped,
            @Param("now") Instant now
    );
}
