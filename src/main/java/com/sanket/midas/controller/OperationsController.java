package com.sanket.midas.controller;

import com.sanket.midas.repository.OutboxEventRepository;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/operator/operations")
public class OperationsController {
    private final OutboxEventRepository outbox;

    public OperationsController(OutboxEventRepository outbox) {
        this.outbox = outbox;
    }

    @GetMapping("/outbox")
    public OutboxStatus outboxStatus() {
        return new OutboxStatus(outbox.countByPublishedAtIsNull(),
                outbox.countByPublishedAtIsNullAndPublishAttemptsGreaterThan(0));
    }

    public record OutboxStatus(long pending, long pendingWithFailures) {}
}
