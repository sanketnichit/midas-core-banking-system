package com.sanket.midas.service;

import com.sanket.midas.entity.Account;
import com.sanket.midas.entity.BankTransaction;
import com.sanket.midas.exception.AccountConflictException;
import com.sanket.midas.exception.InsufficientBalanceException;
import com.sanket.midas.kafka.BankingEvent;
import com.sanket.midas.repository.AccountRepository;
import com.sanket.midas.repository.BankTransactionRepository;
import com.sanket.midas.repository.LedgerRepository;
import com.sanket.midas.transaction.TransactionStatus;
import com.sanket.midas.transaction.TransactionType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;

@Service
public class ReversalService {
    private final BankTransactionRepository transactions;
    private final AccountRepository accounts;
    private final LedgerRepository entries;
    private final LedgerService ledger;
    private final OutboxService outbox;

    public ReversalService(BankTransactionRepository transactions, AccountRepository accounts,
                           LedgerRepository entries, LedgerService ledger, OutboxService outbox) {
        this.transactions = transactions;
        this.accounts = accounts;
        this.entries = entries;
        this.ledger = ledger;
        this.outbox = outbox;
    }

    // The original transaction ID is the natural idempotency key for a full reversal.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BankTransaction reverse(Long originalId) {
        BankTransaction original = transactions.findById(originalId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Original transaction not found"));
        if (original.getType() == TransactionType.REVERSAL || original.getStatus() != TransactionStatus.COMPLETED) {
            throw new AccountConflictException("Only completed original transactions can be reversed");
        }
        var posting = entries.findById("transaction:" + originalId).orElseThrow(() ->
                new AccountConflictException("Original journal entry is unavailable; cannot safely reverse"));

        Long accountId = original.getAccountId();
        Long recipientId = original.getRecipientAccountId();
        Long firstId = recipientId == null ? accountId : Math.min(accountId, recipientId);
        Account first = accounts.findLockedById(firstId).orElseThrow(() -> AccountLifecycleService.missing(firstId));
        Account second = null;
        if (recipientId != null) {
            Long secondId = Math.max(accountId, recipientId);
            second = accounts.findLockedById(secondId).orElseThrow(() -> AccountLifecycleService.missing(secondId));
        }

        // The same original always locks the same accounts; recheck after the locks.
        var existing = transactions.findByReversalOfId(originalId);
        if (existing.isPresent()) return existing.get();

        Account source = accountId.equals(firstId) ? first : second;
        Account destination = recipientId == null ? null : recipientId.equals(firstId) ? first : second;
        Account debited = switch (original.getType()) {
            case DEPOSIT -> source;
            case WITHDRAWAL -> null;
            case TRANSFER -> destination;
            case REVERSAL -> throw new IllegalStateException("Unexpected reversal");
        };
        if (debited != null && debited.getBalance().compareTo(original.getAmount()) < 0) {
            throw new InsufficientBalanceException("Insufficient balance for full reversal");
        }
        ledger.initialize(source, false);
        if (destination != null) ledger.initialize(destination, false);
        if (original.getType() == TransactionType.DEPOSIT) {
            source.setBalance(source.getBalance().subtract(original.getAmount()));
        } else {
            source.setBalance(source.getBalance().add(original.getAmount()));
            if (destination != null) destination.setBalance(destination.getBalance().subtract(original.getAmount()));
        }

        Long from = destination == null ? accountId : recipientId;
        Long to = destination == null ? null : accountId;
        LocalDateTime now = LocalDateTime.now();
        String description = "Full principal reversal of transaction " + originalId;
        BankTransaction reversal = new BankTransaction(TransactionType.REVERSAL, original.getAmount(),
                TransactionStatus.COMPLETED, from, to, now, description);
        reversal.linkReversal(originalId);
        transactions.save(reversal);
        ledger.reverse(reversal, posting);
        outbox.saveEvent(new BankingEvent(reversal.getId(), "REVERSAL", from, to, original.getAmount(),
                "COMPLETED", now, description));
        return reversal;
    }
}
