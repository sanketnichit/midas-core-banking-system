package com.sanket.midas.service;

import com.sanket.midas.entity.BankTransaction;
import com.sanket.midas.exception.AccountConflictException;
import com.sanket.midas.exception.InvalidIdempotencyKeyException;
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
class TransferIdempotencyIntegrationTest {

    @Autowired
    private AccountService accounts;

    @Autowired
    private BankTransactionRepository transactions;

    @Test
    void replaysOriginalTransferAndRejectsChangedDetails() {
        Long sender = account("100.00");
        Long recipient = account("0.00");
        String key = UUID.randomUUID().toString();

        BankTransaction first = accounts.transfer(sender, recipient, new BigDecimal("20.00"), key);
        BankTransaction replay = accounts.transfer(sender, recipient, new BigDecimal("20.0"), key);

        assertEquals(first.getId(), replay.getId());
        assertEquals(0, accounts.getAccount(recipient).getBalance().compareTo(new BigDecimal("20.00")));
        assertThrows(AccountConflictException.class,
                () -> accounts.transfer(sender, recipient, new BigDecimal("21.00"), key));
        assertEquals(first.getId(), transactions.findByIdempotencyKey(key).orElseThrow().getId());
    }

    @Test
    void concurrentRetriesOnlyCreditRecipientOnce() throws Exception {
        Long sender = account("100.00");
        Long recipient = account("0.00");
        String key = UUID.randomUUID().toString();
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var a = pool.submit(() -> {
                start.await();
                return accounts.transfer(sender, recipient, new BigDecimal("30.00"), key).getId();
            });
            var b = pool.submit(() -> {
                start.await();
                return accounts.transfer(sender, recipient, new BigDecimal("30.00"), key).getId();
            });
            start.countDown();
            assertEquals(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS));
            assertEquals(0, accounts.getAccount(recipient).getBalance().compareTo(new BigDecimal("30.00")));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void failedTransferDoesNotConsumeKey() {
        Long sender = account("10.00");
        Long recipient = account("0.00");
        String key = UUID.randomUUID().toString();
        assertThrows(InsufficientBalanceException.class,
                () -> accounts.transfer(sender, recipient, new BigDecimal("20.00"), key));
        assertTrue(transactions.findByIdempotencyKey(key).isEmpty());
        accounts.deposit(sender, new BigDecimal("20.00"));
        assertNotNull(accounts.transfer(sender, recipient, new BigDecimal("20.00"), key).getId());
    }

    @Test
    void rejectsInvalidKey() {
        assertThrows(InvalidIdempotencyKeyException.class,
                () -> accounts.transfer(1L, 2L, new BigDecimal("1.00"), "bad key"));
    }

    private Long account(String balance) {
        return accounts.createAccount("Test", UUID.randomUUID() + "@example.com",
                new BigDecimal(balance)).getId();
    }
}
