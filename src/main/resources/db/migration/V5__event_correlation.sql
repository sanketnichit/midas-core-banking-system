ALTER TABLE outbox_event ADD COLUMN correlation_id varchar(36);
CREATE TABLE event_receipt (
    transaction_id bigint PRIMARY KEY REFERENCES bank_transaction(id),
    correlation_id varchar(36),
    processed_at timestamp with time zone NOT NULL DEFAULT current_timestamp
);
CREATE INDEX idx_outbox_correlation ON outbox_event(correlation_id);
