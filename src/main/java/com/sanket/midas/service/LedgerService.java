package com.sanket.midas.service;

import com.sanket.midas.entity.Account;
import com.sanket.midas.entity.BankTransaction;
import com.sanket.midas.entity.LedgerEntry;
import com.sanket.midas.entity.Reward;
import com.sanket.midas.exception.AccountNotFoundException;
import com.sanket.midas.repository.AccountRepository;
import com.sanket.midas.repository.LedgerRepository;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Service
public class LedgerService {
    private final LedgerRepository entries;
    private final AccountRepository accounts;
    private final EntityManager entityManager;

    public LedgerService(LedgerRepository entries, AccountRepository accounts, EntityManager entityManager) {
        this.entries = entries;
        this.accounts = accounts;
        this.entityManager = entityManager;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void initialize(Account account, boolean newAccount) {
        String reference = "opening:" + account.getId();
        if (!entries.existsById(reference)) {
            post(reference, newAccount ? "OPENING" : "LEGACY_BASELINE",
                    newAccount ? "CASH" : "OPENING_EQUITY",
                    customer(account.getId()), account.getBalance());
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deposit(BankTransaction transaction) {
        post("transaction:" + transaction.getId(), "DEPOSIT",
                "CASH", customer(transaction.getAccountId()), transaction.getAmount());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void withdraw(BankTransaction transaction) {
        post("transaction:" + transaction.getId(), "WITHDRAWAL",
                customer(transaction.getAccountId()), "CASH", transaction.getAmount());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void transfer(BankTransaction transaction) {
        post("transaction:" + transaction.getId(), "TRANSFER",
                customer(transaction.getAccountId()), customer(transaction.getRecipientAccountId()),
                transaction.getAmount());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void reward(Reward reward) {
        if (reward.getRewardAmount().signum() != 0) {
            post("reward:" + reward.getTransactionId(), "REWARD",
                    "REWARD_EXPENSE", customer(reward.getAccountId()), reward.getRewardAmount());
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void reverse(BankTransaction reversal, LedgerEntry original) {
        post("transaction:" + reversal.getId(), "REVERSAL",
                original.getCreditAccount(), original.getDebitAccount(), original.getAmount());
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Reconciliation reconcile(Long id) {
        Account account = accounts.findById(id).orElseThrow(
                () -> new AccountNotFoundException("Account with ID " + id + " not found"));
        if (!entries.existsById("opening:" + id)) {
            return new Reconciliation(id, account.getBalance(), null, null, "UNINITIALIZED");
        }
        BigDecimal ledgerBalance = zeroIfNull(entries.totalCredits(customer(id)))
                .subtract(zeroIfNull(entries.totalDebits(customer(id))));
        BigDecimal difference = account.getBalance().subtract(ledgerBalance);
        return new Reconciliation(id, account.getBalance(), ledgerBalance, difference,
                difference.signum() == 0 ? "MATCH" : "MISMATCH");
    }

    private void post(String reference, String kind, String debit, String credit, BigDecimal amount) {
        entityManager.persist(new LedgerEntry(reference, kind, debit, credit, amount));
    }

    private static String customer(Long id) {
        if (id == null) throw new IllegalArgumentException("Account ID is required");
        return "CUSTOMER:" + id;
    }

    private static BigDecimal zeroIfNull(BigDecimal amount) {
        return amount == null ? BigDecimal.ZERO : amount;
    }

    public record Reconciliation(Long accountId, BigDecimal storedBalance,
                                 BigDecimal ledgerBalance, BigDecimal difference, String status) {
    }
}
