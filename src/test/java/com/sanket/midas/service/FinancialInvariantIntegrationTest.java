package com.sanket.midas.service;

import com.sanket.midas.exception.InsufficientBalanceException;
import com.sanket.midas.repository.BankTransactionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.Random;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "midas.security.operator-token=test-only-operator-token-0123456789")
class FinancialInvariantIntegrationTest {
    @Autowired AccountService accounts;
    @Autowired ReversalService reversals;
    @Autowired BankTransactionRepository transactions;
    @Autowired LedgerService ledger;

    @Test
    void seededOperationsAgreeWithIndependentIntegerCentModel() {
        for (long seed : new long[]{17, 73, 2026}) runScenario(seed);
    }

    private void runScenario(long seed) {
        Random random = new Random(seed);
        Long[] ids = new Long[3];
        long[] cents = {25, 25, 25};
        for (int i = 0; i < ids.length; i++) {
            ids[i] = accounts.createAccount("Invariant test", UUID.randomUUID() + "@example.com",
                    money(cents[i])).getId();
        }
        for (int step = 0; step < 30; step++) {
            int from = random.nextInt(3);
            int to = (from + 1 + random.nextInt(2)) % 3;
            int operation = random.nextInt(3);
            // Below fifty paise, the demo transfer reward rounds to zero.
            long amount = 1 + random.nextInt(20);
            String key = UUID.randomUUID().toString();
            if (operation != 0 && cents[from] < amount) {
                if (operation == 1) {
                    assertThrows(InsufficientBalanceException.class,
                            () -> accounts.withdraw(ids[from], money(amount), key));
                } else {
                    assertThrows(InsufficientBalanceException.class,
                            () -> accounts.transfer(ids[from], ids[to], money(amount), key));
                }
                assertTrue(transactions.findByIdempotencyKey(key).isEmpty());
            } else {
                switch (operation) {
                    case 0 -> {
                        accounts.deposit(ids[from], money(amount), key);
                        accounts.deposit(ids[from], money(amount), key);
                        cents[from] += amount;
                    }
                    case 1 -> {
                        accounts.withdraw(ids[from], money(amount), key);
                        accounts.withdraw(ids[from], money(amount), key);
                        cents[from] -= amount;
                    }
                    case 2 -> {
                        var first = accounts.transfer(ids[from], ids[to], money(amount), key);
                        assertEquals(first.getId(), accounts.transfer(ids[from], ids[to], money(amount), key).getId());
                        cents[from] -= amount;
                        cents[to] += amount;
                    }
                }
                if (random.nextInt(4) == 0) {
                    Long original = transactions.findByIdempotencyKey(key).orElseThrow().getId();
                    var reversal = reversals.reverse(original);
                    assertEquals(reversal.getId(), reversals.reverse(original).getId());
                    if (operation == 0) cents[from] -= amount;
                    else cents[from] += amount;
                    if (operation == 2) cents[to] -= amount;
                }
            }
            for (int i = 0; i < ids.length; i++) {
                var result = ledger.reconcile(ids[i]);
                assertEquals("MATCH", result.status(), "seed=" + seed + " step=" + step);
                assertEquals(0, money(cents[i]).compareTo(result.storedBalance()),
                        "seed=" + seed + " step=" + step + " account=" + i);
                assertTrue(result.storedBalance().signum() >= 0);
            }
        }
    }

    private static BigDecimal money(long cents) { return BigDecimal.valueOf(cents, 2); }
}
