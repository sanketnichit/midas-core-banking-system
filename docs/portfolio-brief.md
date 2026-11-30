# Midas Core — portfolio and research brief

[Repository](https://github.com/sanketnichit/midas-core-banking-system) · [Stable v1.1.0](https://github.com/sanketnichit/midas-core-banking-system/releases/tag/v1.1.0) · [Technical report](research/technical-report.md) · [Verified results](research/release-1.1-results.md)

## What the project demonstrates

An independent event-driven banking engineering laboratory inspired by the JPMorgan Chase Forage simulation. Built with Java 17, Spring Boot, PostgreSQL, Kafka, Flyway and Docker Compose. The core question is how to preserve financial consistency while separating transaction commits from asynchronous event processing.

## Engineering contributions

- Atomic account, transaction, balanced journal and outbox writes; deterministic row locking and keyed retries.
- Compensating reversals and independent seeded financial-model tests.
- At-least-once Kafka delivery, reward deduplication, persistent retry state, recovery drills and end-to-end event correlation.
- Matched polling-versus-Debezium CDC experiments with counterbalanced relay order and reproducible evidence.
- Separate EUR payment and delegated consent/privacy laboratories.

## Evidence at v1.1.0

83 automated tests passed. Both counterbalanced comparison blocks validated 576 measured transfers across 24 runs. CDC had lower median run P50 receipt latency in all four configurations; the result is specific to this workload and polling settings. Controlled Kafka recovery took 5.040 seconds and PostgreSQL read recovery 0.729 seconds in the release CI run.

## Suggested CV description

Midas Core — Event-driven banking and distributed systems laboratory (Java, Spring Boot, PostgreSQL, Kafka, Debezium). Implemented replay-safe monetary operations, ordered locking, append-only journal reconciliation and controlled failure recovery; validated 83 automated tests and a 576-transfer polling-versus-CDC comparison with reproducible release evidence.

Use only claims that you can personally explain and defend. This is an independent educational project, not employment at JPMorgan Chase, a regulated payment system, peer-reviewed research, or certified ISO 20022/FAPI/GDPR implementation.

## Demonstration sequence

1. Start the local stack using the README and open the dashboard with synthetic data.
2. Create accounts, make a keyed transfer and retry it; inspect transaction history and reconciliation.
3. View the correlated outbox/consumer receipt and demonstrate a principal reversal.
4. Explain the two relay architectures and show the released raw evidence rather than claiming live benchmark results.
5. Discuss the limitations: local security, polling interval sensitivity, small synthetic workloads and absence of matched comparative fault experiments.
