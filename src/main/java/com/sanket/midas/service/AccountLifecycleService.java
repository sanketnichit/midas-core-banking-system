package com.sanket.midas.service;

import com.sanket.midas.entity.Account;
import com.sanket.midas.entity.BankTransaction;
import com.sanket.midas.exception.AccountNotFoundException;
import com.sanket.midas.repository.AccountRepository;
import com.sanket.midas.repository.BankTransactionRepository;
import com.sanket.midas.validation.MoneyAmounts;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
public class AccountLifecycleService {
    private final AccountRepository accounts;
    private final BankTransactionRepository transactions;
    private final LedgerService ledger;

    public AccountLifecycleService(AccountRepository accounts, BankTransactionRepository transactions,
                                   LedgerService ledger) {
        this.accounts = accounts;
        this.transactions = transactions;
        this.ledger = ledger;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Account create(String name, String email, BigDecimal balance) {
        MoneyAmounts.requireOpeningBalance(balance);
        Account saved = accounts.save(new Account(name, email, balance));
        ledger.initialize(saved, true);
        return saved;
    }

    public Account get(Long id) {
        return accounts.findById(id).orElseThrow(() -> missing(id));
    }

    public List<Account> list() { return accounts.findAll(); }

    public List<BankTransaction> history(Long id) {
        get(id);
        return transactions.findByAccountIdOrRecipientAccountIdOrderByCreatedAtDesc(id, id);
    }

    static AccountNotFoundException missing(Long id) {
        return new AccountNotFoundException("Account with ID " + id + " not found");
    }
}
