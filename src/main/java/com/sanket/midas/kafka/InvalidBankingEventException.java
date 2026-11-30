package com.sanket.midas.kafka;

public class InvalidBankingEventException extends RuntimeException {
    public InvalidBankingEventException(String message) {
        super(message);
    }
}
