package com.sanket.midas.service;

import com.sanket.midas.entity.Account;
import com.sanket.midas.entity.BankTransaction;
import com.sanket.midas.exception.AccountNotFoundException;
import com.sanket.midas.exception.AccountConflictException;
import com.sanket.midas.exception.InvalidIdempotencyKeyException;
import com.sanket.midas.exception.InsufficientBalanceException;
import com.sanket.midas.validation.MoneyAmounts;
import com.sanket.midas.exception.SelfTransferException;
import com.sanket.midas.kafka.BankingEvent;
import com.sanket.midas.repository.AccountRepository;
import com.sanket.midas.repository.BankTransactionRepository;
import com.sanket.midas.transaction.TransactionStatus;
import com.sanket.midas.transaction.TransactionType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class AccountService {

    private final AccountRepository accountRepository;
    private final BankTransactionRepository bankTransactionRepository;
    private final OutboxService outboxService;
    private final LedgerService ledger;

    public AccountService(
            AccountRepository accountRepository,
            BankTransactionRepository bankTransactionRepository,
            OutboxService outboxService, LedgerService ledger) {

        this.accountRepository = accountRepository;
        this.bankTransactionRepository = bankTransactionRepository;
        this.outboxService = outboxService;
        this.ledger = ledger;
    }

    @Transactional
    public Account createAccount(
            String name,
            String email,
            BigDecimal balance) {

        MoneyAmounts.requireOpeningBalance(balance);

        Account account =
                new Account(
                        name,
                        email,
                        balance
                );

        Account saved = accountRepository.save(account);
        ledger.initialize(saved, true);
        return saved;
    }

    public Account getAccount(Long id) {

        return accountRepository.findById(id)
                .orElseThrow(() ->
                        new AccountNotFoundException(
                                "Account with ID "
                                        + id
                                        + " not found"
                        )
                );
    }

    public List<Account> getAllAccounts() {

        return accountRepository.findAll();
    }

    @Transactional
    public Account deposit(Long id, BigDecimal amount) {
        return depositInternal(id, amount, null);
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public Account deposit(Long id, BigDecimal amount, String key) {
        MoneyAmounts.requirePositive(amount);
        var previous = existingOperation(key, TransactionType.DEPOSIT, id, null, amount);
        return previous.isPresent() ? getAccount(id) : depositInternal(id, amount, key);
    }

    private Account depositInternal(Long id, BigDecimal amount, String key) {
        MoneyAmounts.requirePositive(amount);

        Account account =
                accountRepository.findById(id)
                        .orElseThrow(() ->
                                new AccountNotFoundException(
                                        "Account with ID "
                                                + id
                                                + " not found"
                                )
                        );

        ledger.initialize(account, false);
        account.setBalance(
                account.getBalance().add(amount)
        );

        Account updatedAccount =
                accountRepository.save(account);

        LocalDateTime transactionTime =
                LocalDateTime.now();

        BankTransaction transaction =
                new BankTransaction(
                        TransactionType.DEPOSIT,
                        amount,
                        TransactionStatus.COMPLETED,
                        account.getId(),
                        null,
                        transactionTime,
                        "Cash deposit"
                );

        transaction.assignIdempotencyKey(key);
        bankTransactionRepository.save(transaction);
        ledger.deposit(transaction);

        BankingEvent event =
                new BankingEvent(
                        transaction.getId(),
                        "DEPOSIT",
                        account.getId(),
                        null,
                        amount,
                        "COMPLETED",
                        transactionTime,
                        "Cash deposit"
                );

        outboxService.saveEvent(event);

        return updatedAccount;
    }

    @Transactional
    public Account withdraw(Long id, BigDecimal amount) {
        return withdrawInternal(id, amount, null);
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public Account withdraw(Long id, BigDecimal amount, String key) {
        MoneyAmounts.requirePositive(amount);
        var previous = existingOperation(key, TransactionType.WITHDRAWAL, id, null, amount);
        return previous.isPresent() ? getAccount(id) : withdrawInternal(id, amount, key);
    }

    private Account withdrawInternal(Long id, BigDecimal amount, String key) {
        MoneyAmounts.requirePositive(amount);

        Account account =
                accountRepository.findById(id)
                        .orElseThrow(() ->
                                new AccountNotFoundException(
                                        "Account with ID "
                                                + id
                                                + " not found"
                                )
                        );

        if (account.getBalance().compareTo(amount) < 0) {

            throw new InsufficientBalanceException(
                    "Insufficient balance. Current balance: "
                            + account.getBalance()
                            + ", requested withdrawal: "
                            + amount
            );
        }

        ledger.initialize(account, false);
        account.setBalance(
                account.getBalance().subtract(amount)
        );

        Account updatedAccount =
                accountRepository.save(account);

        LocalDateTime transactionTime =
                LocalDateTime.now();

        BankTransaction transaction =
                new BankTransaction(
                        TransactionType.WITHDRAWAL,
                        amount,
                        TransactionStatus.COMPLETED,
                        account.getId(),
                        null,
                        transactionTime,
                        "Cash withdrawal"
                );

        transaction.assignIdempotencyKey(key);
        bankTransactionRepository.save(transaction);
        ledger.withdraw(transaction);

        BankingEvent event =
                new BankingEvent(
                        transaction.getId(),
                        "WITHDRAWAL",
                        account.getId(),
                        null,
                        amount,
                        "COMPLETED",
                        transactionTime,
                        "Cash withdrawal"
                );

        outboxService.saveEvent(event);

        return updatedAccount;
    }

    @Transactional
    public BankTransaction transfer(
            Long senderAccountId,
            Long recipientAccountId,
            BigDecimal amount) {

        return transferInternal(senderAccountId, recipientAccountId, amount, null);
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public BankTransaction transfer(Long senderAccountId, Long recipientAccountId,
                                    BigDecimal amount, String idempotencyKey) {
        MoneyAmounts.requirePositive(amount);
        var previous = existingOperation(idempotencyKey, TransactionType.TRANSFER,
                senderAccountId, recipientAccountId, amount);
        if (previous.isPresent()) return previous.get();
        return transferInternal(senderAccountId, recipientAccountId, amount, idempotencyKey);
    }

    private java.util.Optional<BankTransaction> existingOperation(String key, TransactionType type,
            Long accountId, Long recipientId, BigDecimal amount) {
        if (key == null || !key.matches("[A-Za-z0-9._~-]{1,128}")) {
            throw new InvalidIdempotencyKeyException("Idempotency-Key must contain 1–128 URL-safe characters");
        }
        bankTransactionRepository.lockTransferKey(key);
        var existing = bankTransactionRepository.findByIdempotencyKey(key);
        if (existing.isPresent()) {
            BankTransaction previous = existing.get();
            if (previous.getType() != type
                    || !java.util.Objects.equals(previous.getAccountId(), accountId)
                    || !java.util.Objects.equals(previous.getRecipientAccountId(), recipientId)
                    || previous.getAmount().compareTo(amount) != 0) {
                throw new AccountConflictException("Idempotency-Key already used with different operation details");
            }
        }
        return existing;
    }

    private BankTransaction transferInternal(Long senderAccountId, Long recipientAccountId,
                                             BigDecimal amount, String idempotencyKey) {
        MoneyAmounts.requirePositive(amount);

        if (senderAccountId.equals(recipientAccountId)) {

            throw new SelfTransferException(
                    "Sender and recipient accounts must be different"
            );
        }

        Account sender =
                accountRepository.findById(senderAccountId)
                        .orElseThrow(() ->
                                new AccountNotFoundException(
                                        "Sender account with ID "
                                                + senderAccountId
                                                + " not found"
                                )
                        );

        Account recipient =
                accountRepository.findById(recipientAccountId)
                        .orElseThrow(() ->
                                new AccountNotFoundException(
                                        "Recipient account with ID "
                                                + recipientAccountId
                                                + " not found"
                                )
                        );

        if (sender.getBalance().compareTo(amount) < 0) {

            throw new InsufficientBalanceException(
                    "Insufficient balance. Sender balance: "
                            + sender.getBalance()
                            + ", requested transfer: "
                            + amount
            );
        }

        ledger.initialize(sender, false);
        ledger.initialize(recipient, false);
        sender.setBalance(
                sender.getBalance().subtract(amount)
        );

        recipient.setBalance(
                recipient.getBalance().add(amount)
        );

        accountRepository.save(sender);
        accountRepository.save(recipient);

        LocalDateTime transactionTime =
                LocalDateTime.now();

        BankTransaction transaction =
                new BankTransaction(
                        TransactionType.TRANSFER,
                        amount,
                        TransactionStatus.COMPLETED,
                        sender.getId(),
                        recipient.getId(),
                        transactionTime,
                        "Transfer between accounts"
                );
        transaction.assignIdempotencyKey(idempotencyKey);

        bankTransactionRepository.save(transaction);
        ledger.transfer(transaction);

        BankingEvent event =
                new BankingEvent(
                        transaction.getId(),
                        "TRANSFER",
                        sender.getId(),
                        recipient.getId(),
                        amount,
                        "COMPLETED",
                        transactionTime,
                        "Transfer between accounts"
                );

        outboxService.saveEvent(event);

        return transaction;
    }

    public List<BankTransaction> getTransactionHistory(
            Long accountId) {

        getAccount(accountId);

        return bankTransactionRepository
                .findByAccountIdOrRecipientAccountIdOrderByCreatedAtDesc(
                        accountId,
                        accountId
                );
    }
}