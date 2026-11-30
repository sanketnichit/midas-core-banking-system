package com.sanket.midas.controller;

import com.sanket.midas.repository.OutboxEventRepository;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/operator/operations")
public class OperationsController {
    private final OutboxEventRepository outbox;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final String relayMode;
    private final com.sanket.midas.service.EventReceiptService receipts;

    public OperationsController(OutboxEventRepository outbox, com.sanket.midas.service.EventReceiptService receipts,
            org.springframework.jdbc.core.JdbcTemplate jdbc,
            @org.springframework.beans.factory.annotation.Value("${midas.outbox.relay}") String relayMode) {
        this.outbox = outbox;
        this.receipts = receipts;
        this.jdbc = jdbc;
        if (!java.util.Set.of("polling", "cdc").contains(relayMode)) throw new IllegalArgumentException("Unknown outbox relay");
        this.relayMode = relayMode;
    }

    @GetMapping("/outbox")
    public OutboxStatus outboxStatus() {
        if ("cdc".equals(relayMode)) {
            Long pending = jdbc.queryForObject("""
                    select count(*) from outbox_event o
                    where not exists (select 1 from event_receipt r where r.transaction_id=o.transaction_id)
                    """, Long.class);
            return new OutboxStatus(pending, null, relayMode);
        }
        return new OutboxStatus(outbox.countByPublishedAtIsNull(),
                outbox.countByPublishedAtIsNullAndPublishAttemptsGreaterThan(0), relayMode);
    }

    @GetMapping("/transactions/{id}/delivery")
    public com.sanket.midas.service.EventReceiptService.Delivery delivery(@PathVariable Long id) {
        return receipts.delivery(id);
    }

    public record OutboxStatus(long pending, Long pendingWithFailures, String relayMode) {}
}
