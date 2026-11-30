package com.sanket.midas.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

@Service
public class EventReceiptService {
    private final JdbcTemplate jdbc;

    public EventReceiptService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    // A crash after reward commit but before receipt insertion may cause redelivery.
    // Existing reward deduplication makes that safe; receipt records first observed success.
    @Transactional
    public void record(Long id, String correlation) {
        jdbc.update("""
                insert into event_receipt(transaction_id, correlation_id)
                values (?, ?) on conflict (transaction_id) do nothing
                """, id, correlation);
    }

    @Transactional(readOnly = true)
    public Delivery delivery(Long id) {
        return jdbc.query("""
                select o.transaction_id, o.correlation_id, r.correlation_id as received_correlation,
                    o.created_at, o.published_at, r.processed_at, coalesce(o.publish_attempts,0) as failures,
                    extract(epoch from (o.published_at-o.created_at))*1000 as relay_ms,
                    extract(epoch from (r.processed_at-o.inserted_at))*1000 as receipt_ms
                from outbox_event o left join event_receipt r on r.transaction_id=o.transaction_id
                where o.transaction_id=?
                """, (rs,n) -> {
            var processed = rs.getTimestamp("processed_at");
            return new Delivery(rs.getLong("transaction_id"), rs.getString("correlation_id"),
                    rs.getString("received_correlation"), rs.getTimestamp("created_at").toLocalDateTime().toString(),
                    rs.getTimestamp("published_at") == null ? null : rs.getTimestamp("published_at").toLocalDateTime().toString(),
                    processed == null ? null : processed.toInstant(), rs.getInt("failures"),
                    rs.getBigDecimal("relay_ms"), rs.getBigDecimal("receipt_ms"));
        }, id).stream().findFirst().orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Outbox event not found"));
    }

    public record Delivery(Long transactionId, String correlationId, String receivedCorrelationId,
                           String createdAt, String publishedAt, Instant processedAt,
                           int failedAttempts, java.math.BigDecimal relayMs, java.math.BigDecimal receiptMs) {}
}
