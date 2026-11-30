# Open Banking and privacy laboratory

This local demonstration explores scoped delegated access and optional-data erasure. It is not an OAuth authorization server, a FAPI implementation, PSD2/PSD3 certification, GDPR compliance certification, or a real payment-service provider.

## Consent model

An existing authenticated customer can issue a 15-minute opaque 256-bit bearer credential for an identified local account. Only the SHA-256 digest is stored; the raw token is returned once. The client label is customer-supplied descriptive metadata, not a verified third-party identity.

- ACCOUNT_READ: balance, currency and paginated account transaction history. No name or email in the balance response.
- PAYMENT_INITIATE: one successful INR transfer, bound to a fixed existing recipient and maximum amount. A keyed identical retry returns the original transaction; changing the key or amount after consumption conflicts. The consent row, transfer and consumption record share a database transaction. This does not permit EUR transfers.
- Revocation: owner-only, idempotent. Each delegated operation rechecks expiry, revocation and scope under a row lock. Revocation waits for an already-running operation to complete; it does not undo a committed transfer.

| Method | Path | Required role |
|---|---|---|
| POST/GET | /api/customer/consents | Customer |
| DELETE | /api/customer/consents/{id} | Owning customer |
| GET | /api/open-banking/account | Third party, ACCOUNT_READ |
| GET | /api/open-banking/transactions | Third party, ACCOUNT_READ |
| POST | /api/open-banking/payments | Third party, PAYMENT_INITIATE |

Payment body contains only amount; payer and recipient are derived from consent. Idempotency-Key is mandatory.

## Optional data erasure

GET/PUT/DELETE /api/customer/privacy/profile operate on the authenticated customer's separate optional alias record. DELETE removes the alias and revokes currently active delegated consents. Minimal append-only audit rows store account ID, action, count and timestamp, not deleted alias text. Financial records and core identity remain intact.

This demonstrates data segregation and selective erasure, not an implementation of a statutory retention schedule. Core identity remains in the existing account table, backups and logs are not purged, and no automatic legal hold or ten-year retention decision is made. Consent labels and hashes are retained with consent metadata. An account holder may create new optional data or consents after erasure. No real personal data should be used.

## Security boundaries

No verified third-party registration, authorization-code flow, PAR, PKCE, mTLS, DPoP, SCA, independent authorization server, TLS, or token audience binding is implemented. Bearer credentials can be replayed if stolen until revoked, expired, or payment consumption prevents a different transfer. The local operator remains privileged. A production system would need independently verified regulatory and privacy requirements, identity assurance, key management, retention rules and security testing.

Tests exercise role separation, account ownership, expiry, revocation, scoped payment restrictions, concurrent retries and preservation of ledger records after optional-profile deletion.

Candidate hardening: issuing a consent, modifying an optional profile and selective erasure acquire the same per-owner transaction advisory lock. This defines a serialized order; an operation occurring after erasure may create new optional data or a new grant, as intentionally allowed by this lab.
