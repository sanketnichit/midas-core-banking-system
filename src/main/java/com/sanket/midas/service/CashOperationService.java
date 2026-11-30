package com.sanket.midas.service;

import com.sanket.midas.entity.Account;
import com.sanket.midas.exception.InsufficientBalanceException;
import com.sanket.midas.repository.AccountRepository;
import com.sanket.midas.transaction.TransactionType;
import com.sanket.midas.validation.MoneyAmounts;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Service
public class CashOperationService {
    private final AccountRepository accounts;
    private final IdempotencyGuard guard;
    private final LedgerService ledger;
    private final TransactionRecorder recorder;

    public CashOperationService(AccountRepository accounts, IdempotencyGuard guard,
                                LedgerService ledger, TransactionRecorder recorder) {
        this.accounts = accounts;
        this.guard = guard;
        this.ledger = ledger;
        this.recorder = recorder;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Account execute(Long id, BigDecimal amount, String key, boolean withdrawal, boolean keyed) {
        MoneyAmounts.requirePositive(amount);
        TransactionType type = withdrawal ? TransactionType.WITHDRAWAL : TransactionType.DEPOSIT;
        boolean replay = keyed && guard.existing(key, type, id, null, amount).isPresent();
        Account account = accounts.findLockedById(id).orElseThrow(() -> AccountLifecycleService.missing(id));
        if (replay) return account;
        if (withdrawal && account.getBalance().compareTo(amount) < 0) {
            throw new InsufficientBalanceException("Insufficient balance. Current balance: "
                    + account.getBalance() + ", requested withdrawal: " + amount);
        }
        ledger.initialize(account, false);
        account.setBalance(withdrawal ? account.getBalance().subtract(amount) : account.getBalance().add(amount));
        Account updated = accounts.save(account);
        recorder.record(type, account.getId(), null, amount, key);
        return updated;
    }
}
