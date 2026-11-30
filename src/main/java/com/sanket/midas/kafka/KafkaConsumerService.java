package com.sanket.midas.kafka;

import com.sanket.midas.repository.BankTransactionRepository;
import com.sanket.midas.service.IncentiveService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.util.Objects;

@Service
public class KafkaConsumerService {
    private static final Logger log = LoggerFactory.getLogger(KafkaConsumerService.class);
    private final IncentiveService incentiveService;
    private final JsonMapper jsonMapper;
    private final BankTransactionRepository transactions;

    public KafkaConsumerService(IncentiveService incentiveService, JsonMapper jsonMapper,
                                BankTransactionRepository transactions) {
        this.incentiveService = incentiveService;
        this.jsonMapper = jsonMapper;
        this.transactions = transactions;
    }

    @KafkaListener(topics = "banking-events", groupId = "midas-banking-consumer")
    public void consumeEvent(String message) {
        if (message == null) throw new InvalidBankingEventException("Missing event payload");

        BankingEvent event;
        try {
            event = jsonMapper.readValue(message, BankingEvent.class);
        } catch (JacksonException ex) {
            throw new InvalidBankingEventException("Malformed banking event JSON");
        }
        if (event == null || event.transactionId() == null || event.accountId() == null
                || event.type() == null || event.status() == null || event.amount() == null
                || event.amount().signum() <= 0 || event.timestamp() == null) {
            throw new InvalidBankingEventException("Missing or invalid banking event fields");
        }
        var transaction = transactions.findById(event.transactionId()).orElseThrow(
                () -> new InvalidBankingEventException("Unknown transaction reference"));
        if (!transaction.getType().name().equals(event.type())
                || !transaction.getStatus().name().equals(event.status())
                || !Objects.equals(transaction.getAccountId(), event.accountId())
                || !Objects.equals(transaction.getRecipientAccountId(), event.recipientAccountId())
                || transaction.getAmount().compareTo(event.amount()) != 0) {
            throw new InvalidBankingEventException("Event does not match stored transaction");
        }
        log.debug("Processing banking transaction {}", event.transactionId());
        incentiveService.processEvent(event);
    }
}
