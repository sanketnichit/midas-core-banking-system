package com.sanket.midas.service;

import com.sanket.midas.entity.Account;
import com.sanket.midas.repository.AccountRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "midas.security.operator-token=test-only-operator-token-0123456789")
class SystemReconciliationIntegrationTest {
    @Autowired AccountService accounts;
    @Autowired AccountRepository repository;
    @Autowired SystemReconciliationService reconciliation;
    @Autowired JdbcTemplate jdbc;

    @Test
    void identifiesUninitializedAccountsAndMismatchWithoutCancellingDifferences() {
        var baseline = reconciliation.reconcile();
        Long a = accounts.createAccount("System test A", email(), new BigDecimal("20.00")).getId();
        Long b = accounts.createAccount("System test B", email(), new BigDecimal("20.00")).getId();
        Long legacy = repository.save(new Account("Legacy test", email(), new BigDecimal("10.00"))).getId();
        try {
            jdbc.update("update account set balance = balance + 1 where id = ?", a);
            jdbc.update("update account set balance = balance - 1 where id = ?", b);
            var summary = reconciliation.reconcile();
            assertEquals(baseline.accountCount() + 3, summary.accountCount());
            assertEquals(baseline.uninitializedAccounts() + 1, summary.uninitializedAccounts());
            assertEquals(baseline.mismatchedAccounts() + 2, summary.mismatchedAccounts());
            assertEquals("MISMATCH", summary.status());
            assertEquals(0, summary.netJournalAmount().signum());
        } finally {
            jdbc.update("update account set balance = 20 where id in (?, ?)", a, b);
            // Initialize the legacy account rather than delete a test record.
            accounts.deposit(legacy, new BigDecimal("0.01"));
        }
        assertEquals(baseline.mismatchedAccounts(), reconciliation.reconcile().mismatchedAccounts());
        assertEquals(baseline.uninitializedAccounts(), reconciliation.reconcile().uninitializedAccounts());
    }

    private String email() { return UUID.randomUUID() + "@example.com"; }
}
