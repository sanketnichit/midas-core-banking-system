package com.sanket.midas.service;

import com.sanket.midas.exception.InvalidMoneyAmountException;
import com.sanket.midas.repository.AccountRepository;
import com.sanket.midas.repository.BankTransactionRepository;
import com.sanket.midas.validation.MoneyAmounts;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class MoneyValidationTest {

    @Test
    void rejectsInvalidAmountsBeforeAccessingPersistence() {
        AccountRepository accounts = mock(AccountRepository.class);
        BankTransactionRepository transactions = mock(BankTransactionRepository.class);
        OutboxService outbox = mock(OutboxService.class);
        AccountService service = ServiceTestFixture.accounts(accounts, transactions, outbox, mock(LedgerService.class));

        BigDecimal[] invalid = {null, BigDecimal.ZERO, new BigDecimal("-1.00"),
                new BigDecimal("0.001"), new BigDecimal("10000000000000000.00")};

        for (BigDecimal amount : invalid) {
            assertThrows(InvalidMoneyAmountException.class, () -> service.deposit(1L, amount));
            assertThrows(InvalidMoneyAmountException.class, () -> service.withdraw(1L, amount));
            assertThrows(InvalidMoneyAmountException.class, () -> service.transfer(1L, 2L, amount));
        }
        verifyNoInteractions(accounts, transactions, outbox);
    }

    @Test
    void rejectsInvalidOpeningBalancesBeforePersistence() {
        AccountRepository accounts = mock(AccountRepository.class);
        BankTransactionRepository transactions = mock(BankTransactionRepository.class);
        OutboxService outbox = mock(OutboxService.class);
        AccountService service = ServiceTestFixture.accounts(accounts, transactions, outbox, mock(LedgerService.class));

        BigDecimal[] invalid = {null, new BigDecimal("-0.01"),
                new BigDecimal("1.001"), new BigDecimal("10000000000000000.00")};
        for (BigDecimal amount : invalid) {
            assertThrows(InvalidMoneyAmountException.class,
                    () -> service.createAccount("Test", "test@example.com", amount));
        }
        verifyNoInteractions(accounts, transactions, outbox);
    }

    @Test
    void acceptsValidMonetaryBoundaries() {
        assertDoesNotThrow(() -> MoneyAmounts.requireOpeningBalance(BigDecimal.ZERO));
        assertDoesNotThrow(() -> MoneyAmounts.requirePositive(new BigDecimal("0.01")));
        assertDoesNotThrow(() -> MoneyAmounts.requirePositive(new BigDecimal("9999999999999999.99")));
    }
}
