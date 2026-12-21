package com.forexbot.repository;

import com.forexbot.entity.Mt5PositionSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface Mt5PositionSnapshotRepository extends JpaRepository<Mt5PositionSnapshot, UUID> {
    Optional<Mt5PositionSnapshot> findByAccountIdAndBrokerServerAndTerminalIdAndPositionTicket(
            String accountId, String brokerServer, String terminalId, long positionTicket);

    List<Mt5PositionSnapshot> findByAccountIdAndBrokerServerAndTerminalIdAndActiveTrueOrderByPositionTicketAsc(
            String accountId, String brokerServer, String terminalId);

    @Modifying
    @Query("""
            update Mt5PositionSnapshot position
            set position.active = false
            where position.accountId = :accountId
              and position.brokerServer = :brokerServer
              and position.terminalId = :terminalId
              and position.active = true
            """)
    int deactivateForTerminal(
            @Param("accountId") String accountId,
            @Param("brokerServer") String brokerServer,
            @Param("terminalId") String terminalId);
}
