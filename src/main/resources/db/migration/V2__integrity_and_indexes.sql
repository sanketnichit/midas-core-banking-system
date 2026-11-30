-- Validate existing rows as well as future writes. Do not silently repair history.
ALTER TABLE account ADD CONSTRAINT ck_account_nonnegative_balance
    CHECK (balance >= 0 AND balance < 'Infinity'::numeric);

ALTER TABLE bank_transaction
    ADD CONSTRAINT ck_transaction_positive_amount CHECK (amount > 0 AND amount < 'Infinity'::numeric),
    ADD CONSTRAINT ck_transaction_type CHECK (type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER')),
    ADD CONSTRAINT ck_transaction_status CHECK (status IN ('PENDING', 'COMPLETED', 'FAILED')),
    ADD CONSTRAINT ck_transaction_recipient CHECK (
        (type = 'TRANSFER' AND recipient_account_id IS NOT NULL AND recipient_account_id <> account_id)
        OR (type IN ('DEPOSIT', 'WITHDRAWAL') AND recipient_account_id IS NULL)
    ),
    ADD CONSTRAINT fk_transaction_account FOREIGN KEY (account_id) REFERENCES account (id),
    ADD CONSTRAINT fk_transaction_recipient FOREIGN KEY (recipient_account_id) REFERENCES account (id);

ALTER TABLE reward
    ADD CONSTRAINT ck_reward_amount CHECK (
        transaction_amount > 0 AND transaction_amount < 'Infinity'::numeric
        AND reward_amount >= 0 AND reward_amount <= 100
    ),
    ADD CONSTRAINT fk_reward_transaction FOREIGN KEY (transaction_id) REFERENCES bank_transaction (id),
    ADD CONSTRAINT fk_reward_account FOREIGN KEY (account_id) REFERENCES account (id);

ALTER TABLE outbox_event
    ADD CONSTRAINT ck_outbox_attempts CHECK (publish_attempts IS NULL OR publish_attempts >= 0),
    ADD CONSTRAINT fk_outbox_transaction FOREIGN KEY (transaction_id) REFERENCES bank_transaction (id);

ALTER TABLE ledger_entry
    ADD CONSTRAINT ck_ledger_kind CHECK (kind IN ('OPENING', 'LEGACY_BASELINE', 'DEPOSIT', 'WITHDRAWAL', 'TRANSFER', 'REWARD')),
    ADD CONSTRAINT ck_ledger_sides CHECK (debit_account <> credit_account),
    ADD CONSTRAINT ck_ledger_amount CHECK (
        amount >= 0 AND amount < 'Infinity'::numeric
        AND (amount > 0 OR kind IN ('OPENING', 'LEGACY_BASELINE'))
    );

CREATE INDEX IF NOT EXISTS idx_transaction_account_history ON bank_transaction (account_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_transaction_recipient_history ON bank_transaction (recipient_account_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_reward_account ON reward (account_id);
CREATE INDEX IF NOT EXISTS idx_outbox_ready ON outbox_event (created_at, id, next_attempt_at) WHERE published_at IS NULL;
CREATE INDEX IF NOT EXISTS idx_ledger_debit ON ledger_entry (debit_account);
CREATE INDEX IF NOT EXISTS idx_ledger_credit ON ledger_entry (credit_account);

CREATE FUNCTION reject_ledger_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Ledger records are append-only' USING ERRCODE = '23514';
END;
$$;

CREATE TRIGGER ledger_append_only
    BEFORE UPDATE OR DELETE OR TRUNCATE ON ledger_entry
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_mutation();
