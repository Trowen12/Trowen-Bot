package com.forexbot.repository;

import com.forexbot.entity.AccountSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.time.Instant;
import java.math.BigDecimal;

public interface AccountSnapshotRepository
        extends JpaRepository<AccountSnapshot, Long> {

    Optional<AccountSnapshot> findTopByBrokerAndAccountLoginOrderByCapturedAtDesc(
            String broker,
            String accountLogin
    );

    Optional<AccountSnapshot> findTopByBrokerServerAndAccountLoginOrderByCapturedAtDesc(
            String brokerServer, String accountLogin);

    Optional<AccountSnapshot> findTopByOrderByCapturedAtDesc();

    List<AccountSnapshot> findAllByOrderByCapturedAtDesc();

    Optional<AccountSnapshot> findFirstByBrokerServerAndAccountLoginAndCapturedAtGreaterThanEqualOrderByCapturedAtAsc(
            String brokerServer, String accountLogin, Instant capturedAt);

    Optional<AccountSnapshot> findTopByBrokerServerAndAccountLoginAndCapturedAtBeforeOrderByCapturedAtDesc(
            String brokerServer, String accountLogin, Instant capturedAt);

    @Query("""
            select max(snapshot.equity) from AccountSnapshot snapshot
            where snapshot.brokerServer = :brokerServer
              and snapshot.accountLogin = :accountLogin
              and snapshot.capturedAt >= :from
              and snapshot.capturedAt <= :to
            """)
    BigDecimal findPeakEquity(
            @Param("brokerServer") String brokerServer,
            @Param("accountLogin") String accountLogin,
            @Param("from") Instant from,
            @Param("to") Instant to);

    @Query("""
            select max(snapshot.equity) from AccountSnapshot snapshot
            where snapshot.brokerServer = :brokerServer
              and snapshot.accountLogin = :accountLogin
              and snapshot.capturedAt <= :to
            """)
    BigDecimal findAllTimePeakEquity(
            @Param("brokerServer") String brokerServer,
            @Param("accountLogin") String accountLogin,
            @Param("to") Instant to);
}
