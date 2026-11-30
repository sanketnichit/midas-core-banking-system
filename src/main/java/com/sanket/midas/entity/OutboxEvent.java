package com.sanket.midas.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "outbox_event",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_outbox_transaction_id",
                        columnNames = "transaction_id"
                )
        }
)
public class OutboxEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "transaction_id", nullable = false, unique = true)
    private Long transactionId;

    @Column(name = "event_type", nullable = false)
    private String eventType;

    @Column(name = "aggregate_id", nullable = false)
    private String aggregateId;

    @Column(
            nullable = false,
            columnDefinition = "TEXT"
    )
    private String payload;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    private LocalDateTime publishedAt;

    @Column(length = 36)
    private String correlationId;

    public String getCorrelationId() { return correlationId; }
    public void assignCorrelationId(String id) { correlationId = id; }

    private Integer publishAttempts;
    private LocalDateTime nextAttemptAt;
    private String lastError;

    public OutboxEvent() {
    }

    public OutboxEvent(
            Long transactionId,
            String eventType,
            String aggregateId,
            String payload,
            LocalDateTime createdAt) {

        this.transactionId = transactionId;
        this.eventType = eventType;
        this.aggregateId = aggregateId;
        this.payload = payload;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public Long getTransactionId() {
        return transactionId;
    }

    public String getEventType() {
        return eventType;
    }

    public String getAggregateId() {
        return aggregateId;
    }

    public String getPayload() {
        return payload;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getPublishedAt() {
        return publishedAt;
    }

    public int getPublishAttempts() {
        return publishAttempts == null ? 0 : publishAttempts;
    }

    public LocalDateTime getNextAttemptAt() { return nextAttemptAt; }
    public String getLastError() { return lastError; }

    public void markPublished() {
        this.publishedAt = LocalDateTime.now();
        this.nextAttemptAt = null;
        this.lastError = null;
    }

    public void markFailed(LocalDateTime now, String errorType) {
        publishAttempts = Math.min(getPublishAttempts() + 1, 1_000_000);
        long delaySeconds = Math.min(300L, 2L << Math.min(publishAttempts - 1, 8));
        nextAttemptAt = now.plusSeconds(delaySeconds);
        lastError = errorType.substring(0, Math.min(errorType.length(), 200));
    }
}