package com.sanket.midas.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "midas.outbox.relay", havingValue = "polling", matchIfMissing = true)
public class OutboxPublisher {
    private static final int BATCH_SIZE = 20;
    private final OutboxDeliveryService delivery;

    public OutboxPublisher(OutboxDeliveryService delivery) {
        this.delivery = delivery;
    }

    @Scheduled(fixedDelayString = "${midas.outbox.publish-interval-ms:2000}")
    public void publishPendingEvents() {
        for (int i = 0; i < BATCH_SIZE && !Thread.currentThread().isInterrupted(); i++) {
            if (!delivery.publishNext()) {
                break;
            }
        }
    }
}
