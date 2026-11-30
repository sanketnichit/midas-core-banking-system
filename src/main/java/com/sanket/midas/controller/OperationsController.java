package com.sanket.midas.controller;

import com.sanket.midas.repository.OutboxEventRepository;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/operator/operations")
public class OperationsController {
    private final OutboxEventRepository outbox;
    private final com.sanket.midas.service.EventReceiptService receipts;

    public OperationsController(OutboxEventRepository outbox, com.sanket.midas.service.EventReceiptService receipts) {
        this.outbox = outbox;
        this.receipts = receipts;
    }

    @GetMapping("/outbox")
    public OutboxStatus outboxStatus() {
        return new OutboxStatus(outbox.countByPublishedAtIsNull(),
                outbox.countByPublishedAtIsNullAndPublishAttemptsGreaterThan(0));
    }

    @GetMapping("/transactions/{id}/delivery")
    public com.sanket.midas.service.EventReceiptService.Delivery delivery(@PathVariable Long id) {
        return receipts.delivery(id);
    }

    public record OutboxStatus(long pending, long pendingWithFailures) {}
}
