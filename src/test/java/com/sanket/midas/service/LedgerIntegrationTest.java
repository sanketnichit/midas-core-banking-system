package com.sanket.midas.service;

import com.sanket.midas.entity.Account;
import com.sanket.midas.repository.AccountRepository;
import com.sanket.midas.repository.LedgerRepository;
import com.sanket.midas.exception.InsufficientBalanceException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "midas.security.operator-token=test-only-operator-token-0123456789")
class LedgerIntegrationTest {
    @Autowired AccountService accounts;
    @Autowired AccountRepository accountRepository;
    @Autowired LedgerService ledger;
    @Autowired LedgerRepository entries;

    @Test
    void reconcilesOpeningDepositWithdrawalAndTransfer() {
        Long sender = open("100.00");
        Long recipient = open("0.00");
        accounts.deposit(sender, new BigDecimal("20.00"));
        accounts.withdraw(sender, new BigDecimal("10.00"));
        var tx = accounts.transfer(sender, recipient, new BigDecimal("30.00"), UUID.randomUUID().toString());

        var posting = entries.findById("transaction:" + tx.getId()).orElseThrow();
        assertEquals("CUSTOMER:" + sender, posting.getDebitAccount());
        assertEquals("CUSTOMER:" + recipient, posting.getCreditAccount());
        assertEquals(0, posting.getAmount().compareTo(new BigDecimal("30.00")));
        assertEquals("MATCH", ledger.reconcile(sender).status());
        assertEquals("MATCH", ledger.reconcile(recipient).status());
        assertEquals(0, ledger.reconcile(recipient).ledgerBalance().compareTo(new BigDecimal("30.00")));
    }

    @Test
    void initializesLegacyAccountWithoutInventingHistory() {
        Long id = accountRepository.save(new Account("Legacy", email(), new BigDecimal("42.00"))).getId();
        assertEquals("UNINITIALIZED", ledger.reconcile(id).status());
        accounts.deposit(id, new BigDecimal("8.00"));
        var baseline = entries.findById("opening:" + id).orElseThrow();
        assertEquals("LEGACY_BASELINE", baseline.getKind());
        assertEquals(0, baseline.getAmount().compareTo(new BigDecimal("42.00")));
        assertEquals("MATCH", ledger.reconcile(id).status());
        assertEquals(0, ledger.reconcile(id).ledgerBalance().compareTo(new BigDecimal("50.00")));
    }

    @Test
    void detectsDivergenceAndRejectsInsufficientFundsWithoutChangingLedger() {
        Long id = open("10.00");
        assertThrows(InsufficientBalanceException.class,
                () -> accounts.withdraw(id, new BigDecimal("20.00")));
        assertEquals("MATCH", ledger.reconcile(id).status());
        Account account = accountRepository.findById(id).orElseThrow();
        account.setBalance(new BigDecimal("11.00"));
        accountRepository.save(account);
        assertEquals("MISMATCH", ledger.reconcile(id).status());
        assertEquals(0, ledger.reconcile(id).difference().compareTo(BigDecimal.ONE));
    }

    @Test
    void asynchronousRewardPostsBalancedEntry() throws Exception {
        Long sender = open("100.00");
        Long recipient = open("0.00");
        var tx = accounts.transfer(sender, recipient, new BigDecimal("20.00"), UUID.randomUUID().toString());
        String reference = "reward:" + tx.getId();
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
        while (entries.findById(reference).isEmpty() && System.nanoTime() < deadline) {
            Thread.sleep(200);
        }
        var posting = entries.findById(reference).orElseThrow();
        assertEquals("REWARD_EXPENSE", posting.getDebitAccount());
        assertEquals("CUSTOMER:" + sender, posting.getCreditAccount());
        assertEquals(0, posting.getAmount().compareTo(new BigDecimal("0.20")));
        assertEquals("MATCH", ledger.reconcile(sender).status());
        assertEquals(0, ledger.reconcile(sender).ledgerBalance().compareTo(new BigDecimal("80.20")));
    }

    private Long open(String amount) {
        return accounts.createAccount("Ledger Test", email(), new BigDecimal(amount)).getId();
    }

    private String email() {
        return UUID.randomUUID() + "@example.com";
    }
}
