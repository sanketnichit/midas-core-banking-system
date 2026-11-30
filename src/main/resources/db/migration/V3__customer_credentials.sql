CREATE TABLE customer_credential (
    id uuid PRIMARY KEY,
    account_id bigint NOT NULL REFERENCES account(id),
    token_hash varchar(64) NOT NULL UNIQUE,
    issued_at timestamp with time zone NOT NULL,
    expires_at timestamp with time zone NOT NULL,
    revoked_at timestamp with time zone,
    CONSTRAINT ck_credential_expiry CHECK (expires_at > issued_at)
);
CREATE INDEX idx_customer_credential_account ON customer_credential(account_id);
