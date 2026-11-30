package com.sanket.midas.service;

import com.sanket.midas.entity.Account;
import com.sanket.midas.entity.BankTransaction;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
public class AccountService {
    private final AccountLifecycleService lifecycle;
    private final CashOperationService cash;
    private final TransferOrchestrator transfers;

    public AccountService(AccountLifecycleService lifecycle, CashOperationService cash,
                          TransferOrchestrator transfers) {
        this.lifecycle = lifecycle;
        this.cash = cash;
        this.transfers = transfers;
    }

    @Transactional
    public Account createAccount(String name, String email, BigDecimal balance) {
        return lifecycle.create(name, email, balance);
    }

    public Account getAccount(Long id) { return lifecycle.get(id); }
    public List<Account> getAllAccounts() { return lifecycle.list(); }
    public List<BankTransaction> getTransactionHistory(Long id) { return lifecycle.history(id); }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Account deposit(Long id, BigDecimal amount) {
        return cash.execute(id, amount, null, false, false);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Account deposit(Long id, BigDecimal amount, String key) {
        return cash.execute(id, amount, key, false, true);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Account withdraw(Long id, BigDecimal amount) {
        return cash.execute(id, amount, null, true, false);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Account withdraw(Long id, BigDecimal amount, String key) {
        return cash.execute(id, amount, key, true, true);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BankTransaction transfer(Long sender, Long recipient, BigDecimal amount) {
        return transfers.execute(sender, recipient, amount, null, false);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BankTransaction transfer(Long sender, Long recipient, BigDecimal amount, String key) {
        return transfers.execute(sender, recipient, amount, key, true);
    }
}
