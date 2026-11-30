package com.sanket.midas.validation;

import com.sanket.midas.exception.InvalidMoneyAmountException;

import java.math.BigDecimal;

public final class MoneyAmounts {

    private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999999999.99");

    private MoneyAmounts() {
    }

    public static void requireOpeningBalance(BigDecimal amount) {
        validate(amount, false);
    }

    public static void requirePositive(BigDecimal amount) {
        validate(amount, true);
    }

    private static void validate(BigDecimal amount, boolean strictlyPositive) {
        if (amount == null || amount.signum() < 0
                || (strictlyPositive && amount.signum() == 0)) {
            throw new InvalidMoneyAmountException(strictlyPositive
                    ? "Amount must be positive"
                    : "Initial balance must be non-negative");
        }
        if (amount.scale() > 2 || amount.compareTo(MAX_AMOUNT) > 0) {
            throw new InvalidMoneyAmountException(
                    "Use up to 16 integer digits and 2 decimal places");
        }
    }
}
