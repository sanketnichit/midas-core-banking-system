package com.sanket.midas.service;

import com.sanket.midas.entity.BankTransaction;
import com.sanket.midas.kafka.BankingEvent;
import com.sanket.midas.repository.BankTransactionRepository;
import com.sanket.midas.transaction.TransactionStatus;
import com.sanket.midas.transaction.TransactionType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Service
public class TransactionRecorder {
    private final BankTransactionRepository transactions;
    private final LedgerService ledger;
    private final OutboxService outbox;

    public TransactionRecorder(BankTransactionRepository transactions, LedgerService ledger,
                               OutboxService outbox) {
        this.transactions = transactions;
        this.ledger = ledger;
        this.outbox = outbox;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public BankTransaction record(TransactionType type, Long account, Long recipient,
                                  BigDecimal amount, String key) {
        String description = switch (type) {
            case DEPOSIT -> "Cash deposit";
            case WITHDRAWAL -> "Cash withdrawal";
            case TRANSFER -> "Transfer between accounts";
            case REVERSAL -> throw new IllegalArgumentException("Use ReversalService");
        };
        LocalDateTime now = LocalDateTime.now();
        BankTransaction transaction = new BankTransaction(type, amount, TransactionStatus.COMPLETED,
                account, recipient, now, description);
        transaction.assignIdempotencyKey(key);
        transactions.save(transaction);
        switch (type) {
            case DEPOSIT -> ledger.deposit(transaction);
            case WITHDRAWAL -> ledger.withdraw(transaction);
            case TRANSFER -> ledger.transfer(transaction);
            case REVERSAL -> throw new IllegalArgumentException("Use ReversalService");
        }
        outbox.saveEvent(new BankingEvent(transaction.getId(), type.name(), account, recipient,
                amount, TransactionStatus.COMPLETED.name(), now, description));
        return transaction;
    }
}
