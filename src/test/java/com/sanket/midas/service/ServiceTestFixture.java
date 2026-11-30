package com.sanket.midas.service;

import com.sanket.midas.repository.AccountRepository;
import com.sanket.midas.repository.BankTransactionRepository;

final class ServiceTestFixture {
    private ServiceTestFixture() {}

    static AccountService accounts(AccountRepository accounts, BankTransactionRepository transactions,
                                   OutboxService outbox, LedgerService ledger) {
        var guard = new IdempotencyGuard(transactions);
        var recorder = new TransactionRecorder(transactions, ledger, outbox);
        return new AccountService(new AccountLifecycleService(accounts, transactions, ledger),
                new CashOperationService(accounts, guard, ledger, recorder),
                new TransferOrchestrator(accounts, guard, ledger, recorder));
    }
}
