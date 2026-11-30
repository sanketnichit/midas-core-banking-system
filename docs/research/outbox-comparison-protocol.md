# Outbox relay comparison — experiment protocol

Status: both relay configurations and the counterbalanced v1.1.0 comparison passed verification. See [release results](release-1.1-results.md).

## Question

For this banking workload, how do scheduled PostgreSQL outbox polling and a WAL-based change-data-capture relay differ in publication latency, consumer completion, database overhead and recovery?

## Controls

Use the same database schema, Kafka broker, hardware/runner, message payload, synthetic transaction sequence, producer key, consumer, and financial verification. Compare one relay at a time using fresh synthetic transaction IDs and equivalent warm-up. Keep the polling configuration recorded (batch 20, 2-second scheduled delay, bounded retry backoff). Run multiple repetitions at each load level and report the individual runs and dispersion, not just the best run.

## Measures

- Outbox insertion to broker-acknowledgement timestamp: polling baseline only; the value is not exact commit-to-broker latency.
- Common relay-independent measure: client-observed request start to durable consumer receipt, sampled by a fixed polling interval. Includes HTTP/database work and observation lag.
- Successful unique deliveries, repeat deliveries where observable, missing receipts, throughput and latency percentiles.
- Financial reconciliation, retry effects and eventual reward deduplication.
- Database CPU/query activity and replication slot lag (for CDC), with measurement methods recorded.
- Controlled broker interruption and recovery, using the same outage duration and recovery criteria.

Do not compare the polling-only acknowledgement metric directly with a CDC timestamp of different semantics. Use equivalent common measurements for the comparison.

## Current instrumentation

Run the existing write benchmark and scripts/outbox_latency_experiment.py against the disposable local stack. The latter submits 12 keyed ten-paise transfers, verifies HTTP-to-outbox-to-consumer correlation and emits raw per-event latency records. Earlier rows may lack correlation or receipts; do not include them in this experiment. The 12-event run is a CI smoke experiment, not statistically robust performance evidence.

## CDC implementation acceptance criteria

A separate optional Compose profile must provide PostgreSQL logical replication, a pinned Debezium connector, a compatible event router and bounded WAL retention. Validate its output against the existing banking consumer contract. Disable the polling publisher when CDC is active so the comparison does not run two relays. Preserve original transaction identifiers and correlation metadata, and record connector health and lag. Run equivalent load and outage experiments before drawing conclusions.

## Limitations

This is a local distributed-systems research design, not a regulatory compliance assessment. Local CDC latency observations have been measured; no universal speedup or production recovery guarantees have been established.

## Matched preliminary experiment

The separate relay-research workflow runs polling first, then CDC, on the same hosted runner with fresh disposable volumes for each mode. Both use the same application JAR and consumer. A two-transfer warmup precedes three repeats of 12 opposing transfers at one and four concurrent HTTP workers. Each batch waits for durable receipts and checks final balances, journal reconciliation and transaction counts. Both modes use database clock timestamps introduced in V6; insertion-to-receipt is not commit-to-broker time. Database statistics are approximate cumulative counter deltas (not CPU measurement) and include observation activity. The CDC slot flush lag is sampled after each batch. Per-run percentiles and their ranges are retained rather than pooled. Fixed relay ordering, small samples, local synthetic data and no comparative broker-outage experiment are explicit limitations. Repeat with randomized ordering, larger samples, CPU instrumentation and matched fault schedules before making stronger claims.

CDC is a research-only alternative: the connector uses pgoutput, an insert-only publication, a fresh slot, and the EventRouter transform. The polling scheduler is disabled in CDC mode, and the common consumer validates the same transaction payload. WAL retention is capped at 512 MB; an invalidated slot needs operator recovery rather than silent continuation. The default local database role is privileged; dedicated replication credentials and production-grade TLS are not included.

Connector references: [Debezium PostgreSQL 3.4](https://debezium.io/documentation/reference/3.4/connectors/postgresql.html) and [outbox router](https://debezium.io/documentation/reference/3.4/transformations/outbox-event-router.html).

## Revised release experiment

The release workflow runs polling-first and CDC-first blocks on separate hosted runners, with matched fresh volumes and the same packaged app within each block. Each run uses 24 transfers, with three repeats at each of two concurrency levels. The two blocks yield 576 measured transfers. This reduces fixed-order dependence without eliminating runner variation. A verifier checks run counts, sample uniqueness, raw percentile calculations, financial checks and commit/order provenance, then hashes the evidence. Both blocks completed successfully; the preliminary 144-transfer results remain a separate completed experiment.
