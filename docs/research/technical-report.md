# Midas Core: correctness, resilience and event-relay latency

**Technical report — preliminary evidence, 30 November 2026**

## Abstract

Midas Core is a local banking engineering laboratory combining PostgreSQL-backed accounting, Kafka event delivery, replay-safe operations and controlled failure experiments. We compare a scheduled transactional outbox relay with a Debezium PostgreSQL change-data-capture relay using the same banking workload and consumer. In the preliminary matched experiment, 144 measured synthetic transfers completed across 12 runs. Median run P50 insertion-to-receipt latency was 1573.250 ms versus 806.032 ms at one worker and 1717.657 ms versus 487.763 ms at four workers (polling versus CDC). These observations are conditional on the two-second polling interval, small workload and fixed order. They do not establish production capacity, causal superiority or regulatory compliance.

## 1. Research questions

- Can money operations remain consistent under retries, contention and compensating reversals?
- Can committed events recover from a broker interruption without a repeated financial effect in a controlled experiment?
- How does relay design influence durable consumer-receipt latency under a matched synthetic workload?

## 2. System and verification design

The INR engine commits balances, journal, transaction and outbox together. Ordered row locks serialize overlapping writes; keyed requests use a transaction-scoped advisory lock. Consumer reward processing is deduplicated and a durable receipt records the first successful processing. Full principal reversals append a linked compensating record rather than rewriting the original. The independent seeded balance model checks exact integer-cent expectations. Global reconciliation counts discrepancies rather than relying on net totals alone.

The EUR and delegated-access laboratories explore local payment instructions, payee-name checks, consent and optional-data erasure. They are independent simulation features, not evidence of compliance with external banking standards.

## 3. Observed results and provenance

| Evidence | Observation | Source |
|---|---|---|
| Concurrency build | 66 tests; 40/40 opposing transfers; both balances reconciled; 82.41 requests/s | [CI 46407980602](https://github.com/sanketnichit/midas-core-banking-system/actions/runs/46407980602) |
| Resilience build | 70 tests; 12/12 correlation checks; Kafka restart-to-recovery 4.503 s; PostgreSQL read recovery 0.644 s | [CI 46409185174](https://github.com/sanketnichit/midas-core-banking-system/actions/runs/46409185174) |
| EUR build | 77 tests; Kafka recovery 5.46 s; PostgreSQL read recovery 0.646 s | [CI 46410478279](https://github.com/sanketnichit/midas-core-banking-system/actions/runs/46410478279) |
| Relay comparison | 12 completed runs; 144 measured transfers | [Research 46410478171](https://github.com/sanketnichit/midas-core-banking-system/actions/runs/46410478171) |

All test counts refer to their specific commits and workflow runs, not the latest unverified candidate. The recovery drills each exercise a controlled scenario, not a general recovery-time objective.

See [preliminary relay results](preliminary-relay-results.md) for per-run P50 values and median run P95 values.

## 4. Revised experimental protocol

The release candidate adds two order blocks: polling-first and CDC-first. Each block uses one hosted runner and fresh disposable volumes per mode; two concurrency levels, three repeats and 24 measured transfers per repeat yield 288 observations per block (576 total if all runs complete). Warm-ups are excluded. The same database-clock insertion-to-receipt measure is used in both modes. Raw results, summary and SHA-256 manifest are retained. A verifier recomputes sample percentiles and checks financial/delivery invariants and provenance. This is a planned experiment, not a completed result.

## 5. Threats to validity

A hosted runner is not controlled dedicated hardware; the reverse-order blocks run on separate runners, so order and runner variation are not fully separable. Small sample sizes and nearest-rank tail estimates limit precision. Database counters include observer activity and are not CPU measures. The polling interval is a major configuration variable. Receipt time includes transaction processing and is not exact commit-to-broker latency. Neither comparative broker outages nor production-scale workloads are established. A successful financial reconciliation cannot prove completeness of every business event.

## 6. Reproduction and scope

Use the linked commit and workflow artifacts to reproduce each recorded experiment. The [protocol](outbox-comparison-protocol.md) describes the controls and the repository README describes local deployment. Run fault experiments only on disposable synthetic stacks. Release candidate verification must complete before making claims about new code or the revised experiment.

## Conclusion

The preliminary results support a narrow observation: both implemented relays completed the selected synthetic workload and CDC had lower median run P50 latency under the tested configuration. Stronger comparative conclusions require broader loads, multiple independent order blocks, matched outages, resource instrumentation and sensitivity to polling configuration. The repository is an engineering research demonstration, not a regulated banking system or peer-reviewed publication.
