package com.sanket.midas.service;

import com.sanket.midas.entity.OutboxEvent;
import com.sanket.midas.repository.OutboxEventRepository;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class OutboxDeliveryServiceTest {
    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final OutboxEventRepository repository = mock(OutboxEventRepository.class);
    private final OutboxDeliveryService delivery = new OutboxDeliveryService(repository, kafka);

    @Test
    void recordsFailureAndClearsRetryStateAfterAcknowledgement() {
        var event = new OutboxEvent(1L, "TRANSFER", "1", "{}", LocalDateTime.now());
        when(repository.lockNextReady(any())).thenReturn(Optional.of(event));
        when(kafka.send(org.mockito.ArgumentMatchers.<org.apache.kafka.clients.producer.ProducerRecord<String, String>>any()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("offline")))
                .thenReturn(CompletableFuture.<SendResult<String, String>>completedFuture(null));
        assertTrue(delivery.publishNext());
        assertNull(event.getPublishedAt());
        assertEquals(1, event.getPublishAttempts());
        assertNotNull(event.getNextAttemptAt());
        assertNotNull(event.getLastError());
        assertTrue(delivery.publishNext());
        assertNotNull(event.getPublishedAt());
        assertNull(event.getNextAttemptAt());
        assertNull(event.getLastError());
    }

    @Test
    void stopsWhenNoEventIsReady() {
        when(repository.lockNextReady(any())).thenReturn(Optional.empty());
        assertFalse(delivery.publishNext());
        verifyNoInteractions(kafka);
    }

    @Test
    void capsWorkPerScheduledRun() {
        var worker = mock(OutboxDeliveryService.class);
        when(worker.publishNext()).thenReturn(true);
        new OutboxPublisher(worker).publishPendingEvents();
        verify(worker, times(20)).publishNext();
    }

    @Test
    void retryDelayIsCapped() {
        var now = LocalDateTime.now();
        var event = new OutboxEvent(1L, "TRANSFER", "1", "{}", now);
        for (int i = 0; i < 20; i++) event.markFailed(now, "TimeoutException");
        assertEquals(now.plusMinutes(5), event.getNextAttemptAt());
        assertEquals(20, event.getPublishAttempts());
    }
}
