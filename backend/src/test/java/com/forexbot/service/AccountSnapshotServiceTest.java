package com.forexbot.service;

import com.forexbot.dto.Mt5AccountSnapshotRequest;
import com.forexbot.entity.AccountProfile;
import com.forexbot.entity.AccountSnapshot;
import com.forexbot.repository.AccountProfileRepository;
import com.forexbot.repository.AccountSnapshotRepository;
import com.forexbot.repository.TradeCommandRepository;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AccountSnapshotServiceTest {
    @Test
    void explicitlyReactivatesTheSameProfileAfterBulkDeactivation() {
        AccountSnapshotRepository snapshotRepository = mock(AccountSnapshotRepository.class);
        AccountProfileRepository accountRepository = mock(AccountProfileRepository.class);
        BotControlService botControlService = new BotControlService();
        TradeCommandRepository tradeCommandRepository = mock(TradeCommandRepository.class);
        AccountSnapshotService service = new AccountSnapshotService(
                snapshotRepository,
                accountRepository,
                botControlService,
                new AccountTypeDetector(),
                tradeCommandRepository,
                new BrokerTimeZoneDiscovery("", null));
        String accountId = "MetaQuotes-Demo:116841429";
        AccountProfile profile = new AccountProfile();
        profile.setId(accountId);
        profile.setActive(true);
        profile.setConnected(true);
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(profile));
        when(accountRepository.activateById(accountId)).thenReturn(1);
        when(snapshotRepository.save(any(AccountSnapshot.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(accountRepository.save(any(AccountProfile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.saveSnapshot(new Mt5AccountSnapshotRequest(
                116841429L, "MetaQuotes Ltd.", "MetaQuotes-Demo", "USD",
                100_000, 100_000, 0, 100_000, 100,
                true, null, "DEMO", 0, 0, null,
                "", Instant.now()));

        InOrder accountWrites = inOrder(accountRepository);
        accountWrites.verify(accountRepository).deactivateAll();
        accountWrites.verify(accountRepository).save(profile);
        accountWrites.verify(accountRepository).activateById(accountId);
        assertTrue(profile.getActive());
    }

    @Test
    void doesNotReturnHistoricalSnapshotWhenThereIsNoFreshActiveAccount() {
        AccountSnapshotRepository snapshotRepository = mock(AccountSnapshotRepository.class);
        AccountProfileRepository accountRepository = mock(AccountProfileRepository.class);
        AccountSnapshotService service = new AccountSnapshotService(
                snapshotRepository,
                accountRepository,
                new BotControlService(),
                new AccountTypeDetector(),
                mock(TradeCommandRepository.class),
                new BrokerTimeZoneDiscovery("", null));
        when(accountRepository.findFirstByActiveTrueAndConnectedTrue()).thenReturn(Optional.empty());

        assertThrows(IllegalStateException.class, service::getLatestSnapshot);

        verify(snapshotRepository, never()).findTopByOrderByCapturedAtDesc();
    }

    @Test
    void disconnectRevokesAccountAuthorizationAndCancelsUnclaimedCommands() {
        AccountSnapshotRepository snapshotRepository = mock(AccountSnapshotRepository.class);
        AccountProfileRepository accountRepository = mock(AccountProfileRepository.class);
        TradeCommandRepository tradeCommandRepository = mock(TradeCommandRepository.class);
        BotControlService botControlService = new BotControlService();
        AccountSnapshotService service = new AccountSnapshotService(
                snapshotRepository,
                accountRepository,
                botControlService,
                new AccountTypeDetector(),
                tradeCommandRepository,
                new BrokerTimeZoneDiscovery("", null));
        AccountProfile profile = new AccountProfile();
        profile.setId("server:123");
        profile.setBrokerServer("server");
        profile.setAccountLogin("123");
        profile.setConnected(true);
        profile.setActive(true);
        when(accountRepository.findByBrokerServerAndAccountLogin("server", "123"))
                .thenReturn(Optional.of(profile));
        when(accountRepository.save(profile)).thenReturn(profile);
        botControlService.setActiveIdentity("server:123", "terminal-a", "DEMO");
        botControlService.authorizeDemo("server:123");
        botControlService.start();

        assertTrue(service.disconnectAccount("server", "123").isPresent());

        assertFalse(profile.getConnected());
        assertFalse(profile.getActive());
        assertFalse(botControlService.canSubmitNewEntry());
        verify(tradeCommandRepository).cancelForAccount("server:123");
    }
}
