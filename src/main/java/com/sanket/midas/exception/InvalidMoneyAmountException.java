package com.sanket.midas.exception;

public class InvalidMoneyAmountException extends RuntimeException {
    public InvalidMoneyAmountException(String message) {
        super(message);
    }
}
