# Changelog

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
