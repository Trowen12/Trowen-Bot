package com.forexbot.repository;

import com.forexbot.entity.AccountProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AccountProfileRepository extends JpaRepository<AccountProfile, String> {
    Optional<AccountProfile> findByBrokerServerAndAccountLogin(String brokerServer, String accountLogin);
    Optional<AccountProfile> findFirstByActiveTrueAndConnectedTrue();

    @Modifying(flushAutomatically = true)
    @Query("update AccountProfile a set a.active = false")
    void deactivateAll();

    @Modifying(flushAutomatically = true)
    @Query("update AccountProfile a set a.active = true where a.id = :accountId")
    int activateById(@Param("accountId") String accountId);
}
