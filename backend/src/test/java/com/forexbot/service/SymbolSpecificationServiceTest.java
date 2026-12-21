package com.forexbot.service;

import com.forexbot.dto.Mt5MarketTickRequest;
import com.forexbot.dto.Mt5SymbolSnapshotRequest;
import com.forexbot.entity.AccountProfile;
import com.forexbot.repository.AccountProfileRepository;
import com.forexbot.repository.MarketTickRepository;
import com.forexbot.repository.SymbolSpecificationRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SymbolSpecificationServiceTest {
    private final SymbolSpecificationRepository specificationRepository =
            mock(SymbolSpecificationRepository.class);
    private final MarketTickRepository tickRepository = mock(MarketTickRepository.class);
    private final AccountProfileRepository accountRepository = mock(AccountProfileRepository.class);
    private final Mt5AccountIdentityService identityService =
            new Mt5AccountIdentityService(accountRepository);
    private final SymbolSpecificationService service =
            new SymbolSpecificationService(specificationRepository, tickRepository, identityService);

    @Test
    void symbolSpecificationDoesNotInventMarketTickSourceTime() {
        AccountProfile account = account();
        when(accountRepository.findById("server:123")).thenReturn(Optional.of(account));
        when(accountRepository.findFirstByActiveTrueAndConnectedTrue()).thenReturn(Optional.of(account));
        when(specificationRepository.findByAccountIdAndSymbol("server:123", "EURUSD"))
                .thenReturn(Optional.empty());
        when(specificationRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        service.save(new Mt5SymbolSnapshotRequest(
                "server:123", "server", "EURUSD", "EURUSD",
                5, 0.00001, 1.0, 100000.0, 0.01, 100.0, 0.01,
                0L, 0L, 0.0002, true, 1, 3, 0.0, 0.0, 1.1, 1.1002));

        verify(specificationRepository).save(any());
        verifyNoInteractions(tickRepository);
    }

    @Test
    void persistsTickOnlyForActiveConnectedAccount() {
        AccountProfile account = account();
        when(accountRepository.findById("server:123")).thenReturn(Optional.of(account));
        when(accountRepository.findFirstByActiveTrueAndConnectedTrue()).thenReturn(Optional.of(account));
        when(tickRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(tickRepository.findByAccountIdAndSymbolAndSourceTime(
                eq("server:123"), eq("EURUSD.a"), any())).thenReturn(Optional.empty());
        when(tickRepository.findTopByAccountIdAndSymbolOrderBySourceTimeDesc(
                "server:123", "EURUSD.a")).thenReturn(Optional.empty());

        var saved = service.saveTick(new Mt5MarketTickRequest(
                "server:123", "server", "EURUSD.a", "EURUSD", 1.1, 1.1002,
                System.currentTimeMillis()));

        assertEquals("EURUSD.a", saved.getSymbol());
        assertEquals("0.0002", saved.getSpread().stripTrailingZeros().toPlainString());
        verify(tickRepository).save(any());
    }

    @Test
    void rejectsTicksForInactiveAccount() {
        AccountProfile account = account();
        account.setActive(false);
        when(accountRepository.findById("server:123")).thenReturn(Optional.of(account));
        when(accountRepository.findFirstByActiveTrueAndConnectedTrue()).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class,
                () -> service.saveTick(new Mt5MarketTickRequest(
                        "server:123", "server", "EURUSD", "EURUSD", 1.1, 1.1002,
                        System.currentTimeMillis())));
        verifyNoInteractions(tickRepository);
    }

    @Test
    void rejectsAnInvertedQuote() {
        AccountProfile account = account();
        when(accountRepository.findById("server:123")).thenReturn(Optional.of(account));
        when(accountRepository.findFirstByActiveTrueAndConnectedTrue()).thenReturn(Optional.of(account));

        assertThrows(IllegalArgumentException.class,
                () -> service.saveTick(new Mt5MarketTickRequest(
                        "server:123", "server", "EURUSD", "EURUSD", 1.101, 1.100,
                        System.currentTimeMillis())));
        verifyNoInteractions(tickRepository);
    }

    @Test
    void rejectsMarketDataForAnAccountOnTheWrongBrokerServer() {
        AccountProfile account = account();
        when(accountRepository.findById("server:123")).thenReturn(Optional.of(account));
        when(accountRepository.findFirstByActiveTrueAndConnectedTrue()).thenReturn(Optional.of(account));

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> service.saveTick(new Mt5MarketTickRequest(
                        "server:123", "other-server", "EURUSD", "EURUSD", 1.1, 1.1002,
                        System.currentTimeMillis())));
        assertTrue(exception.getMessage().contains("brokerServer"));
        verifyNoInteractions(tickRepository);
    }

    private AccountProfile account() {
        AccountProfile account = new AccountProfile();
        account.setId("server:123");
        account.setAccountLogin("123");
        account.setBrokerServer("server");
        account.setActive(true);
        account.setConnected(true);
        return account;
    }
}
