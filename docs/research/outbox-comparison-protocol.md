# Outbox relay comparison — experiment protocol

Status: polling baseline instrumented; CDC implementation and comparison are not yet complete.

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

This is a local distributed-systems research design, not a regulatory compliance assessment. No CDC results, speedup, or production recovery guarantees have been established.
