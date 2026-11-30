# Architecture

Midas uses PostgreSQL for account balances and accounting records, and Kafka for asynchronous rewards. The INR and EUR simulations keep their balances and journals separate.

```mermaid
flowchart TD
    B[Browser or API client] --> S[Bearer token check]
    S --> O[Operator API]
    S --> C[Customer API]
    O --> A[Account service]
    C --> A
    A --> P[(PostgreSQL)]
    P --> J[Journal and reconciliation]
    P --> U[Outbox]
    U --> K[Kafka banking-events]
    K --> V[Validate transaction]
    V --> R[Reward service]
    R --> P
    K --> D[Dead-letter topic]
```

## Money operations

AccountService delegates to separate services for account creation, cash operations and transfers. The balance update, transaction, journal and outbox event commit together.

A request with an idempotency key locks that key before touching account rows. If the same key was already used, the service checks the original operation and amount. Transfers lock both accounts in ascending ID order. JPA version checks provide another safeguard against conflicting writes.

## Journal

Customer balances are bank liabilities. Each journal entry has one amount and two distinct accounts. Reconciliation compares credits minus debits with the saved account balance. A legacy account gets an explicit opening baseline instead of a reconstructed history.

System reconciliation also checks mismatched accounts, missing baselines and orphan customer codes. A balanced journal does not prove that every business event was recorded.

A reversal adds a new transaction and flips the original debit and credit. The original record stays unchanged. The database permits only one reversal per original transaction. Partial reversals and reward clawbacks are not supported.

## Kafka delivery

The polling publisher locks one ready outbox row at a time using SKIP LOCKED. It records retry state if publishing fails. If the process crashes after Kafka acknowledges a message but before PostgreSQL commits, the message may be delivered again.

The consumer checks the event against the original transaction. A unique transaction ID prevents duplicate rewards. Delivery is at least once, not exactly once.

A request ID is saved in the outbox and passed in a Kafka header. The consumer records a receipt after processing. A crash between crediting a reward and recording the receipt can cause redelivery; the reward check still applies. These IDs are not full distributed traces.

The optional CDC mode turns off the polling publisher. Debezium reads new outbox rows from PostgreSQL's transaction log and sends them to the same Kafka topic. Both modes use the same consumer receipt; CDC does not fill the polling acknowledgement field. Use fresh research databases for CDC.

## Local setup and limits

Docker Compose starts PostgreSQL and Kafka and can run the application as a non-root user. Flyway manages database changes. HTTP and infrastructure ports are bound to loopback.

The EUR module simulates local transfers only. There is no FX conversion, real interbank clearing, KYC or high-availability setup. See [security](../SECURITY.md) and [API guide](banking-api.md).
