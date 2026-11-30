package com.sanket.midas.service;

import com.sanket.midas.exception.AccountConflictException;
import com.sanket.midas.exception.InsufficientBalanceException;
import com.sanket.midas.repository.BankTransactionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "midas.security.operator-token=test-only-operator-token-0123456789")
class CashIdempotencyIntegrationTest {
    @Autowired AccountService accounts;
    @Autowired LedgerService ledger;
    @Autowired BankTransactionRepository transactions;

    @Test
    void cashRetriesAndCrossOperationConflicts() {
        Long id = open("100.00");
        String deposit = key(), withdrawal = key();
        accounts.deposit(id, new BigDecimal("20.00"), deposit);
        accounts.deposit(id, new BigDecimal("20.0"), deposit);
        accounts.withdraw(id, new BigDecimal("5.00"), withdrawal);
        accounts.withdraw(id, new BigDecimal("5.00"), withdrawal);
        assertEquals(0, accounts.getAccount(id).getBalance().compareTo(new BigDecimal("115.00")));
        assertThrows(AccountConflictException.class, () -> accounts.withdraw(id, new BigDecimal("20.00"), deposit));
        assertThrows(AccountConflictException.class, () -> accounts.deposit(id, new BigDecimal("21.00"), deposit));
        assertThrows(AccountConflictException.class, () -> accounts.transfer(id, open("0.00"), new BigDecimal("20.00"), deposit));
        assertEquals("MATCH", ledger.reconcile(id).status());
    }

    @Test
    void failedWithdrawalDoesNotConsumeKey() {
        Long id = open("10.00");
        String key = key();
        assertThrows(InsufficientBalanceException.class, () -> accounts.withdraw(id, new BigDecimal("20.00"), key));
        assertTrue(transactions.findByIdempotencyKey(key).isEmpty());
        accounts.deposit(id, new BigDecimal("20.00"));
        accounts.withdraw(id, new BigDecimal("20.00"), key);
        assertEquals(0, accounts.getAccount(id).getBalance().compareTo(new BigDecimal("10.00")));
    }

    @Test
    void concurrentSameKeyDepositCreditsOnlyOnce() throws Exception {
        Long id = open("10.00");
        String key = key();
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var a = pool.submit(() -> { start.await(); return accounts.deposit(id, new BigDecimal("5.00"), key); });
            var b = pool.submit(() -> { start.await(); return accounts.deposit(id, new BigDecimal("5.00"), key); });
            start.countDown();
            a.get(30, TimeUnit.SECONDS);
            b.get(30, TimeUnit.SECONDS);
            assertEquals(0, accounts.getAccount(id).getBalance().compareTo(new BigDecimal("15.00")));
            assertEquals("MATCH", ledger.reconcile(id).status());
        } finally {
            pool.shutdownNow();
        }
    }

    private Long open(String balance) {
        return accounts.createAccount("Cash test", key() + "@example.com", new BigDecimal(balance)).getId();
    }
    private String key() { return UUID.randomUUID().toString(); }
}
