package com.sanket.midas.service;

import com.sanket.midas.exception.InsufficientBalanceException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "midas.security.operator-token=test-only-operator-token-0123456789")
class ConcurrencyIntegrationTest {
    @Autowired AccountService accounts;
    @Autowired LedgerService ledger;

    @Test
    void opposingTransfersCompleteWithoutLostUpdates() throws Exception {
        Long a = open("100.00"), b = open("100.00");
        List<Callable<Boolean>> operations = new ArrayList<>();
        // Ten transfers in each direction. A ten-paise transfer earns zero reward.
        for (int i = 0; i < 20; i++) {
            Long from = i % 2 == 0 ? a : b;
            Long to = i % 2 == 0 ? b : a;
            operations.add(() -> {
                accounts.transfer(from, to, new BigDecimal("0.10"), key());
                return true;
            });
        }
        assertTrue(parallel(operations).stream().allMatch(Boolean::booleanValue));
        assertBalance(a, "100.00");
        assertBalance(b, "100.00");
        assertEquals(20, accounts.getTransactionHistory(a).size());
    }

    @Test
    void simultaneousWithdrawalsCannotOverspend() throws Exception {
        Long id = open("100.00");
        Callable<Boolean> withdrawal = () -> {
            try {
                accounts.withdraw(id, new BigDecimal("60.00"), key());
                return true;
            } catch (InsufficientBalanceException expected) {
                return false;
            }
        };
        assertEquals(1, parallel(List.of(withdrawal, withdrawal)).stream().filter(Boolean::booleanValue).count());
        assertBalance(id, "40.00");
        assertEquals(1, accounts.getTransactionHistory(id).size());
    }

    private List<Boolean> parallel(List<Callable<Boolean>> operations) throws Exception {
        var pool = Executors.newFixedThreadPool(Math.min(operations.size(), 4));
        var start = new CountDownLatch(1);
        try {
            var futures = operations.stream().map(operation -> pool.submit(() -> {
                start.await();
                return operation.call();
            })).toList();
            start.countDown();
            List<Boolean> result = new ArrayList<>();
            for (var future : futures) result.add(future.get(30, TimeUnit.SECONDS));
            return result;
        } finally {
            pool.shutdownNow();
        }
    }

    private void assertBalance(Long id, String expected) {
        assertEquals(0, accounts.getAccount(id).getBalance().compareTo(new BigDecimal(expected)));
        assertEquals("MATCH", ledger.reconcile(id).status());
    }

    private Long open(String balance) {
        return accounts.createAccount("Concurrency test", key() + "@example.com",
                new BigDecimal(balance)).getId();
    }

    private String key() { return UUID.randomUUID().toString(); }
}
