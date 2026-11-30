-- Old events retain null: do not invent historical insertion timestamps.
ALTER TABLE outbox_event ADD COLUMN inserted_at timestamp with time zone;
ALTER TABLE outbox_event ALTER COLUMN inserted_at SET DEFAULT clock_timestamp();
ALTER TABLE event_receipt ALTER COLUMN processed_at SET DEFAULT clock_timestamp();
