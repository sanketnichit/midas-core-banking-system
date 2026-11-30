CREATE TABLE access_consent (
    id uuid PRIMARY KEY,
    account_id bigint NOT NULL REFERENCES account(id),
    client_label varchar(100) NOT NULL,
    scope varchar(24) NOT NULL CHECK (scope IN ('ACCOUNT_READ','PAYMENT_INITIATE')),
    token_hash varchar(64) NOT NULL UNIQUE,
    issued_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    expires_at timestamptz NOT NULL,
    revoked_at timestamptz,
    recipient_id bigint REFERENCES account(id),
    payment_limit numeric(18,2),
    CHECK (expires_at > issued_at),
    CHECK ((scope='ACCOUNT_READ' AND recipient_id IS NULL AND payment_limit IS NULL)
      OR (scope='PAYMENT_INITIATE' AND recipient_id IS NOT NULL AND recipient_id<>account_id
          AND payment_limit IS NOT NULL AND payment_limit>0 AND payment_limit<'Infinity'::numeric))
);
CREATE INDEX idx_consent_owner ON access_consent(account_id,issued_at);
CREATE TABLE consent_payment (
    consent_id uuid PRIMARY KEY REFERENCES access_consent(id),
    transaction_id bigint NOT NULL UNIQUE REFERENCES bank_transaction(id),
    request_key_hash varchar(64) NOT NULL
);
CREATE TABLE optional_customer_profile (
    account_id bigint PRIMARY KEY REFERENCES account(id),
    display_alias varchar(80) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE TABLE privacy_audit (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    account_id bigint NOT NULL REFERENCES account(id),
    action varchar(24) NOT NULL CHECK(action IN ('PROFILE_ERASED','CONSENTS_REVOKED')),
    affected_count integer NOT NULL CHECK(affected_count>=0),
    recorded_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE TRIGGER privacy_audit_append_only
    BEFORE UPDATE OR DELETE OR TRUNCATE ON privacy_audit
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_mutation();
