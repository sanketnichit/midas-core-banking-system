# Changelog

## 1.1.0 — 2026-11-30

[Published release](https://github.com/sanketnichit/midas-core-banking-system/releases/tag/v1.1.0) · [Verified results](docs/research/release-1.1-results.md)

- Bundled local XML schema with additional validation and regression checks.
- Serialize optional profile changes, consent issuance and erasure per customer.
- Counterbalanced relay experiments with 24 transfers per run and evidence validation.
- Consolidated technical report and release checklist.

- Customer-owned, expiring scoped consent for delegated account reads and one-time payment initiation.
- Optional profile deletion, consent revocation and privacy audit records.
- Document measured preliminary polling-versus-CDC results.

- Separate EUR payment simulation with local payee verification, IBAN validation, replay-safe settlement and restricted XML handling.
- Retry transient connector status initialization responses in the CDC experiment.

- Optional Debezium relay profile, database-clock receipt latency, and matched preliminary research workflow.

- HTTP-to-outbox-to-Kafka correlation and durable consumer receipts with operator delivery inspection.
- Polling latency experiment, PostgreSQL stop/restart drill and a controlled CDC comparison protocol.

- Full principal reversals with immutable original journal postings and a unique original transaction link.
- Seeded independent balance-model tests and a real Kafka stop/restart recovery experiment.

- Split account lifecycle, cash operations, transfer orchestration, idempotency and transaction recording into separate services behind the existing API.
- Acquire pessimistic account locks in deterministic order and recheck reward deduplication under the account lock.
- Add system-wide reconciliation and contention/invariant tests.
- Add a repeatable synthetic write-contention benchmark.


## 1.0.0

- Monetary input validation and database-level integrity checks.
- Stateless operator authentication and expiring, revocable account-scoped customer credentials.
- Keyed transfers, deposits and withdrawals with conflict detection.
- Balanced double-entry journal, reconciliation and explicitly labelled legacy baselines.
- Transactional outbox with retry tracking, Kafka validation and dead-letter recovery.
- Flyway-managed PostgreSQL schema, indexes and journal mutation guard.
- Browser operator/customer console, paginated transaction history and operational endpoints.
- Non-root Docker app packaging and repeatable integration, browser, smoke and benchmark checks.

Publication is gated on successful automated verification. This is a stable local portfolio demonstration, not a production banking system.
