package com.sanket.midas.service;

import com.sanket.midas.exception.AccountConflictException;
import com.sanket.midas.exception.InsufficientBalanceException;
import com.sanket.midas.repository.BankTransactionRepository;
import com.sanket.midas.repository.LedgerRepository;
import com.sanket.midas.transaction.TransactionStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "midas.security.operator-token=test-only-operator-token-0123456789")
class ReversalIntegrationTest {
    @Autowired AccountService accounts;
    @Autowired ReversalService reversals;
    @Autowired LedgerService ledger;
    @Autowired LedgerRepository entries;
    @Autowired BankTransactionRepository transactions;

    @Test
    void reversesCashWithoutChangingOriginalPosting() {
        Long id = open("10.00");
        accounts.deposit(id, new BigDecimal("5.00"));
        var original = accounts.getTransactionHistory(id).get(0);
        var before = entries.findById("transaction:" + original.getId()).orElseThrow();
        var reversal = reversals.reverse(original.getId());
        var after = entries.findById("transaction:" + reversal.getId()).orElseThrow();
        assertEquals(original.getId(), reversal.getReversalOfId());
        assertEquals(before.getDebitAccount(), after.getCreditAccount());
        assertEquals(before.getCreditAccount(), after.getDebitAccount());
        assertEquals(0, before.getAmount().compareTo(after.getAmount()));
        assertEquals(TransactionStatus.COMPLETED, transactions.findById(original.getId()).orElseThrow().getStatus());
        assertEquals(reversal.getId(), reversals.reverse(original.getId()).getId());
        assertThrows(AccountConflictException.class, () -> reversals.reverse(reversal.getId()));
        balance(id, "10.00");
        accounts.withdraw(id, new BigDecimal("3.00"));
        var withdrawal = accounts.getTransactionHistory(id).get(0);
        reversals.reverse(withdrawal.getId());
        balance(id, "10.00");
    }

    @Test
    void transferReversalCannotOverdrawRecipientAndCanBeRetriedAfterFunding() {
        Long a = open("10.00"), b = open("0.00");
        var original = accounts.transfer(a, b, new BigDecimal("0.10"), key());
        accounts.withdraw(b, new BigDecimal("0.10"));
        assertThrows(InsufficientBalanceException.class, () -> reversals.reverse(original.getId()));
        assertTrue(transactions.findByReversalOfId(original.getId()).isEmpty());
        accounts.deposit(b, new BigDecimal("0.10"));
        reversals.reverse(original.getId());
        balance(a, "10.00");
        balance(b, "0.00");
    }

    @Test
    void concurrentReversalRequestsCreateOneCompensatingTransaction() throws Exception {
        Long a = open("10.00"), b = open("10.00");
        var original = accounts.transfer(a, b, new BigDecimal("0.10"), key());
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var first = pool.submit(() -> { start.await(); return reversals.reverse(original.getId()).getId(); });
            var second = pool.submit(() -> { start.await(); return reversals.reverse(original.getId()).getId(); });
            start.countDown();
            assertEquals(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS));
            balance(a, "10.00");
            balance(b, "10.00");
            assertEquals(2, accounts.getTransactionHistory(a).size());
        } finally {
            pool.shutdownNow();
        }
    }

    private Long open(String value) {
        return accounts.createAccount("Reversal test", key() + "@example.com", new BigDecimal(value)).getId();
    }

    private void balance(Long id, String expected) {
        assertEquals(0, accounts.getAccount(id).getBalance().compareTo(new BigDecimal(expected)));
        assertEquals("MATCH", ledger.reconcile(id).status());
    }
    private String key() { return UUID.randomUUID().toString(); }
}
