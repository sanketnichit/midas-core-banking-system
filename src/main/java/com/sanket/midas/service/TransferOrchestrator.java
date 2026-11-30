package com.sanket.midas.service;

import com.sanket.midas.entity.Account;
import com.sanket.midas.entity.BankTransaction;
import com.sanket.midas.exception.InsufficientBalanceException;
import com.sanket.midas.exception.SelfTransferException;
import com.sanket.midas.repository.AccountRepository;
import com.sanket.midas.transaction.TransactionType;
import com.sanket.midas.validation.MoneyAmounts;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Service
public class TransferOrchestrator {
    private final AccountRepository accounts;
    private final IdempotencyGuard guard;
    private final LedgerService ledger;
    private final TransactionRecorder recorder;

    public TransferOrchestrator(AccountRepository accounts, IdempotencyGuard guard,
                                LedgerService ledger, TransactionRecorder recorder) {
        this.accounts = accounts;
        this.guard = guard;
        this.ledger = ledger;
        this.recorder = recorder;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public BankTransaction execute(Long senderId, Long recipientId, BigDecimal amount,
                                   String key, boolean keyed) {
        MoneyAmounts.requirePositive(amount);
        if (senderId.equals(recipientId)) {
            throw new SelfTransferException("Sender and recipient accounts must be different");
        }
        if (keyed) {
            var previous = guard.existing(key, TransactionType.TRANSFER, senderId, recipientId, amount);
            if (previous.isPresent()) return previous.get();
        }
        // All balance mutations lock account rows; acquire pairs in ascending ID order.
        Long firstId = Math.min(senderId, recipientId);
        Long secondId = Math.max(senderId, recipientId);
        Account first = accounts.findLockedById(firstId).orElseThrow(() -> AccountLifecycleService.missing(firstId));
        Account second = accounts.findLockedById(secondId).orElseThrow(() -> AccountLifecycleService.missing(secondId));
        Account sender = senderId.equals(firstId) ? first : second;
        Account recipient = senderId.equals(firstId) ? second : first;
        if (sender.getBalance().compareTo(amount) < 0) {
            throw new InsufficientBalanceException("Insufficient balance. Sender balance: "
                    + sender.getBalance() + ", requested transfer: " + amount);
        }
        ledger.initialize(sender, false);
        ledger.initialize(recipient, false);
        sender.setBalance(sender.getBalance().subtract(amount));
        recipient.setBalance(recipient.getBalance().add(amount));
        accounts.save(sender);
        accounts.save(recipient);
        return recorder.record(TransactionType.TRANSFER, sender.getId(), recipient.getId(), amount, key);
    }
}
