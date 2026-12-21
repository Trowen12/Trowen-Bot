package com.forexbot.repository;

import com.forexbot.entity.Mt5ClosedTradeSync;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface Mt5ClosedTradeSyncRepository extends JpaRepository<Mt5ClosedTradeSync, UUID> {
    Optional<Mt5ClosedTradeSync> findByAccountIdAndBrokerServerAndTerminalId(
            String accountId, String brokerServer, String terminalId);
}
