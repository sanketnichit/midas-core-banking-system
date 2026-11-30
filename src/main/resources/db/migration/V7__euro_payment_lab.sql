-- Separate EUR simulation: no conversion to or settlement against INR accounts.
CREATE TABLE euro_account (
    iban varchar(34) PRIMARY KEY,
    holder varchar(140) NOT NULL,
    balance numeric(38,2) NOT NULL CHECK (balance >= 0 AND balance < 'Infinity'::numeric),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE TABLE euro_payment (
    id uuid PRIMARY KEY,
    debtor varchar(34) NOT NULL REFERENCES euro_account(iban),
    creditor varchar(34) NOT NULL REFERENCES euro_account(iban),
    instructed_name varchar(140) NOT NULL,
    amount numeric(18,2) NOT NULL CHECK (amount > 0 AND amount < 'Infinity'::numeric),
    verification varchar(24) NOT NULL CHECK (verification IN ('MATCH','CLOSE_MATCH','NO_MATCH')),
    acknowledged boolean NOT NULL,
    settled_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK (debtor <> creditor),
    CHECK (verification = 'MATCH' OR acknowledged)
);
CREATE TABLE euro_journal (
    reference varchar(80) PRIMARY KEY,
    debit_code varchar(48) NOT NULL,
    credit_code varchar(48) NOT NULL,
    amount numeric(38,2) NOT NULL CHECK (amount >= 0 AND amount < 'Infinity'::numeric),
    CHECK (debit_code <> credit_code)
);
CREATE INDEX idx_euro_debit ON euro_journal(debit_code);
CREATE INDEX idx_euro_credit ON euro_journal(credit_code);
CREATE TRIGGER euro_journal_append_only
    BEFORE UPDATE OR DELETE OR TRUNCATE ON euro_journal
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_mutation();
CREATE TRIGGER euro_payment_append_only
    BEFORE UPDATE OR DELETE OR TRUNCATE ON euro_payment
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_mutation();
