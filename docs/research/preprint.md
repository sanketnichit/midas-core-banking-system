# Transactional outbox polling and change data capture in a local banking workload

Preprint draft for author review — 30 November 2026. Code release: v1.1.0.

## Abstract

This study compares scheduled transactional outbox polling with Debezium-based change data capture (CDC) in a local Java banking backend. Both relays use the same PostgreSQL data model, Kafka topic, consumer and accounting checks. The release experiment comprises 24 runs and 576 measured transfers, with two execution orders, one or four HTTP workers, and three repetitions per configuration in each order block. Median run P50 insertion-to-receipt latency ranges from 1588.887 to 1807.077 ms for polling and from 347.751 to 817.600 ms for CDC. All measured transfers reached a durable consumer receipt and the financial checks passed. Separate application verification passed 83 tests, including concurrent monetary operations and retry behavior. These results describe a small synthetic workload with a two-second polling delay; they do not establish that CDC is universally faster or that the system meets production banking requirements.

## 1. Introduction

A banking transaction and its downstream message should not depend on two unrelated writes succeeding. The transactional outbox stores the event in the same database transaction as the account changes. A separate relay sends it to Kafka, either by polling the outbox or reading changes from PostgreSQL's write-ahead log. This case study asks how the two relays differ in observed receipt latency and whether the selected accounting checks hold. It is not a new outbox algorithm. The backend is an independent project inspired by the JPMorgan Chase Midas Core Forage exercise.

## 2. System design

The Java 17 Spring Boot application stores account balances, transaction records, debit/credit journal entries and outbox events together. Transfers lock account rows in ascending ID order. Transaction-scoped advisory locks and unique keys prevent duplicate effects on keyed retries. A reversal appends a linked compensating entry instead of rewriting the original.

The polling relay checks up to 20 ready records on a two-second schedule. It uses SKIP LOCKED and records failed sends for retry. Kafka acknowledgement precedes marking the row published, so a crash between these steps can cause redelivery. CDC disables the polling publisher and uses Debezium 3.4 with PostgreSQL logical replication, an insert-only publication and an outbox event router. Both use the same consumer, which validates the stored transaction and deduplicates rewards. A saved receipt records first successful processing, not every delivery attempt.

## 3. Method

The v1.1.0 experiment used fresh disposable databases for each relay. One hosted runner executed polling first, the other CDC first. Within each block the same packaged application, database model, consumer and workload were used. Each mode received a two-transfer warmup. Three repetitions at each of one and four concurrent HTTP workers used 24 opposing INR 0.10 transfers per repetition. Rewards round to zero for these amounts. Two orders × two relays × two worker counts × three repetitions × 24 transfers = 576 measured transfers, excluding warmup.

The common metric is the time from database-assigned outbox insertion to durable consumer receipt; it is not commit-to-broker latency. Each run reports nearest-rank P50, P95 and P99. The comparison uses the median of three run-level percentiles. The verifier checks counts, sample uniqueness, percentile calculations, reported financial checks and commit/order identifiers, then hashes the evidence. Each batch checks expected balances, history counts and journal reconciliation.

## 4. Results

Both order blocks passed: 24 runs, 576 measured transfers and zero missing receipts. Values are milliseconds, medians of three run-level percentiles.

| Order | Workers | Poll P50 | CDC P50 | Poll P95 | CDC P95 |
|---|---:|---:|---:|---:|---:|
| Polling first | 1 | 1729.893 | 817.600 | 3724.209 | 846.981 |
| Polling first | 4 | 1807.077 | 521.281 | 3860.202 | 526.944 |
| CDC first | 1 | 1588.887 | 734.271 | 3598.876 | 774.844 |
| CDC first | 4 | 1673.678 | 347.751 | 3723.512 | 473.527 |

CDC had lower median run P50 and P95 in every configuration. Polling tail latency is consistent with the finite batch size and scheduled delay, but their individual effects were not isolated. Earlier 144-transfer results are separate and not pooled.

## 5. Financial checks and recovery

The release application CI passed 83 tests without failures, errors or skips. A separate 40-transfer write benchmark with four workers recorded 76.44 successful requests/s. All 12 event correlation checks passed. The Kafka stop/restart drill recorded recovery from the restart command in 5.040 s, with no lost transfer or duplicate financial effect observed. The PostgreSQL stop/restart drill recorded read recovery in 0.729 s and first successful keyed retry in 0.775 s. These single-run drills used default polling; they are not matched CDC-versus-polling failure comparisons.

## 6. Limitations

Small synthetic batches, only two worker counts and separate hosted runners limit the comparison. Hardware and order effects cannot be fully separated. Three repetitions offer limited precision, particularly for tail percentiles. Database activity counters include monitoring queries and do not measure CPU use. Zero missing receipts does not establish zero repeated deliveries. Reconciliation cannot prove completeness of all external business events. Larger workloads, polling-interval sensitivity, independent repetitions and matched failures would strengthen the evidence. EUR and consent features remain simulations, not certified banking implementations.

## 7. Conclusion

Both relays completed the selected workload and the accounting checks passed. CDC produced lower observed receipt latency in each tested configuration. The finding applies to the implementation and workload studied, not to all deployments.

## References and reproduction

- [Release v1.1.0 and raw evidence](https://github.com/sanketnichit/midas-core-banking-system/releases/tag/v1.1.0)
- [Application verification](https://github.com/sanketnichit/midas-core-banking-system/actions/runs/46412978328)
- [Relay comparison](https://github.com/sanketnichit/midas-core-banking-system/actions/runs/46412978279)
- [Debezium PostgreSQL connector](https://debezium.io/documentation/reference/3.4/connectors/postgresql.html) and [outbox event router](https://debezium.io/documentation/reference/3.4/transformations/outbox-event-router.html)
- [Reproduction guide](reproduction-v1.1.md)

Source commit: 9211a98422eafdf12cbb68d1bde3e28acd70488e. This is a preprint draft for author review, not peer-reviewed work. Confirm authorship, contributions and applicable disclosure requirements before submission.
