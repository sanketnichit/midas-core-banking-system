package com.sanket.midas.service;

import com.sanket.midas.entity.BankTransaction;
import com.sanket.midas.exception.AccountConflictException;
import com.sanket.midas.exception.InvalidIdempotencyKeyException;
import com.sanket.midas.repository.BankTransactionRepository;
import com.sanket.midas.transaction.TransactionType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;

@Service
public class IdempotencyGuard {
    private final BankTransactionRepository transactions;

    public IdempotencyGuard(BankTransactionRepository transactions) {
        this.transactions = transactions;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<BankTransaction> existing(String key, TransactionType type,
            Long accountId, Long recipientId, BigDecimal amount) {
        if (key == null || !key.matches("[A-Za-z0-9._~-]{1,128}")) {
            throw new InvalidIdempotencyKeyException("Idempotency-Key must contain 1–128 URL-safe characters");
        }
        transactions.lockTransferKey(key);
        var existing = transactions.findByIdempotencyKey(key);
        if (existing.isPresent()) {
            BankTransaction previous = existing.get();
            if (previous.getType() != type
                    || !Objects.equals(previous.getAccountId(), accountId)
                    || !Objects.equals(previous.getRecipientAccountId(), recipientId)
                    || previous.getAmount().compareTo(amount) != 0) {
                throw new AccountConflictException("Idempotency-Key already used with different operation details");
            }
        }
        return existing;
    }
}
