ALTER TABLE bank_transaction ADD COLUMN reversal_of_id bigint;
ALTER TABLE bank_transaction
    ADD CONSTRAINT uk_transaction_reversal UNIQUE (reversal_of_id),
    ADD CONSTRAINT fk_transaction_reversal FOREIGN KEY (reversal_of_id) REFERENCES bank_transaction(id);

ALTER TABLE bank_transaction DROP CONSTRAINT ck_transaction_type;
ALTER TABLE bank_transaction ADD CONSTRAINT ck_transaction_type
    CHECK (type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER', 'REVERSAL'));
ALTER TABLE bank_transaction DROP CONSTRAINT ck_transaction_recipient;
ALTER TABLE bank_transaction ADD CONSTRAINT ck_transaction_recipient CHECK (
    (type = 'TRANSFER' AND recipient_account_id IS NOT NULL AND recipient_account_id <> account_id)
    OR (type IN ('DEPOSIT', 'WITHDRAWAL') AND recipient_account_id IS NULL)
    OR (type = 'REVERSAL' AND (recipient_account_id IS NULL OR recipient_account_id <> account_id))
);
ALTER TABLE bank_transaction ADD CONSTRAINT ck_transaction_reversal_link CHECK (
    (type = 'REVERSAL' AND reversal_of_id IS NOT NULL AND reversal_of_id <> id)
    OR (type <> 'REVERSAL' AND reversal_of_id IS NULL)
);
ALTER TABLE ledger_entry DROP CONSTRAINT ck_ledger_kind;
ALTER TABLE ledger_entry ADD CONSTRAINT ck_ledger_kind
    CHECK (kind IN ('OPENING', 'LEGACY_BASELINE', 'DEPOSIT', 'WITHDRAWAL', 'TRANSFER', 'REWARD', 'REVERSAL'));
