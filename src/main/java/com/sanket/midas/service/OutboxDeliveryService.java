package com.sanket.midas.service;

import com.sanket.midas.entity.OutboxEvent;
import com.sanket.midas.repository.OutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

@Service
public class OutboxDeliveryService {
    private static final Logger log = LoggerFactory.getLogger(OutboxDeliveryService.class);
    private final OutboxEventRepository repository;
    private final KafkaTemplate<String, String> kafka;

    public OutboxDeliveryService(OutboxEventRepository repository, KafkaTemplate<String, String> kafka) {
        this.repository = repository;
        this.kafka = kafka;
    }

    @Transactional
    public boolean publishNext() {
        var next = repository.lockNextReady(LocalDateTime.now());
        if (next.isEmpty()) return false;
        OutboxEvent event = next.get();
        try {
            var record = new org.apache.kafka.clients.producer.ProducerRecord<>(
                    "banking-events", event.getAggregateId(), event.getPayload());
            if (event.getCorrelationId() != null) {
                record.headers().add("X-Correlation-Id", event.getCorrelationId().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            kafka.send(record)
                    .get(15, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            recordFailure(event, ex);
            return false;
        } catch (Exception ex) {
            recordFailure(event, ex);
            return true;
        }
        event.markPublished();
        log.info("Published outbox transaction {} correlationId={}", event.getTransactionId(), event.getCorrelationId());
        return true;
    }

    private void recordFailure(OutboxEvent event, Exception ex) {
        event.markFailed(LocalDateTime.now(), ex.getClass().getSimpleName());
        log.warn("Outbox transaction {} failed (attempt {}, type {}); next attempt {}",
                event.getTransactionId(), event.getPublishAttempts(),
                event.getLastError(), event.getNextAttemptAt());
    }
}
