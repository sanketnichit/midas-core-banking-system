# Midas Core architecture

Midas is an independent local portfolio implementation inspired by a virtual banking engineering exercise. It models INR account operations and asynchronous transfer incentives using synthetic data.

```mermaid
flowchart TD
    B[Browser console or API client] --> S[Stateless bearer authentication]
    S --> O[Operator API]
    S --> C[Account-scoped customer API]
    O --> A[Account service]
    C --> A
    A --> P[(PostgreSQL)]
    P --> J[Balanced journal and reconciliation]
    P --> U[Transactional outbox]
    U --> K[Kafka banking-events]
    K --> V[Validate stored transaction]
    V --> R[Reward service]
    R --> P
    K --> D[Dead-letter topic after failure]
```

## Transaction boundaries

Account balance, transaction record, journal entry and outbox record commit together. A keyed request obtains a transaction-scoped PostgreSQL advisory lock and checks the unique stored key before mutating balances. Different operation types, accounts or amounts using the same key conflict. The AccountService facade delegates to AccountLifecycleService, CashOperationService, TransferOrchestrator, IdempotencyGuard and TransactionRecorder. Monetary writes and rewards acquire pessimistic account locks; transfers take both rows in ascending ID order. Optimistic versions remain a secondary safeguard. Lock timeouts and other transient failures may still require retry with the same key.

Outbox workers acquire one row at a time using SKIP LOCKED and persist retry state. A send acknowledged before a process crash can be delivered again; the consumer validates against the persisted transaction and the reward transaction ID is unique. This is at-least-once delivery, not distributed exactly-once semantics.

## Ledger

Customer balances represent bank liabilities. Each journal record contains two distinct accounts and a common amount. Reconciliation compares credits minus debits with the stored balance within one database snapshot. Legacy balances are explicitly marked rather than reconstructed from incomplete history.

## Local deployment

Docker Compose supplies PostgreSQL and Kafka, with optional app packaging. Flyway migrations create and validate the schema. The browser serves static assets from the same origin. Host ports bind to loopback; the app container runs as a non-root user.

## Limits

This project does not model multi-currency settlement, regulated banking, customer KYC, external payment rails or production HA. See [security model](../SECURITY.md).

System reconciliation counts per-account mismatches, uninitialized accounts and orphan customer ledger codes from a consistent snapshot. A net-zero journal does not establish completeness on its own.

A reversal links to exactly one original transaction and reverses its journal posting under the same ordered account locks. The original record remains unchanged; the database enforces uniqueness of the reversal link. Reward clawback and partial reversal are outside this demonstration.

HTTP-to-Kafka correlation uses server-generated UUIDs stored on outbox rows and propagated as Kafka headers. A first-success event receipt is inserted after consumer work; if the process crashes between the reward commit and receipt insertion, redelivery is safe because reward processing is deduplicated. This is not an atomic distributed trace or a count of all delivery attempts.

The optional CDC research mode disables the scheduled polling relay, reads inserts through a PostgreSQL logical replication publication and routes them via Debezium to the existing Kafka topic. The consumer receipt is shared across both modes; CDC does not mark a polling acknowledgement. Fresh isolated stacks are required for the current comparison.
