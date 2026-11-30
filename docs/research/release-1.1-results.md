# Verified Midas 1.1.0 results

Release: [v1.1.0](https://github.com/sanketnichit/midas-core-banking-system/releases/tag/v1.1.0), 30 November 2026.
Source commit: `9211a98422eafdf12cbb68d1bde3e28acd70488e`.
[Application CI](https://github.com/sanketnichit/midas-core-banking-system/actions/runs/46412978328) · [Research CI](https://github.com/sanketnichit/midas-core-banking-system/actions/runs/46412978279) · [Publication workflow](https://github.com/sanketnichit/midas-core-banking-system/actions/runs/46413550182).

## Application verification

| Check | Observed outcome |
|---|---|
| Java tests | 83 passed; zero failures, errors or skipped tests |
| Browser verification | Passed; synthetic screenshots saved in CI |
| Packaged application and Docker smoke checks | Passed |
| Write benchmark | 76.44 successful requests/s (40 transfers, four workers) |
| Event correlation | 12/12 verified |
| Kafka restart-to-recovery | 5.040 s |
| Observed lost transfers / duplicate effects in Kafka drill | 0 / 0 |
| PostgreSQL restart-to-read recovery | 0.729 s |
| PostgreSQL restart-to-first successful keyed retry | 0.775 s |

These are observations on a disposable local stack on hosted CI, not capacity guarantees or general recovery-time objectives.

## Counterbalanced relay experiment

24 measured runs, 576 measured synthetic transfers, excluding warmups. Both order blocks passed the raw evidence verifier. Each number is the median of three runs' P50 latency, measured from outbox insertion to the saved consumer receipt.

| Order block | Workers | Polling median run P50 (ms) | CDC median run P50 (ms) |
|---|---:|---:|---:|
| Polling first | 1 | 1729.893 | 817.600 |
| Polling first | 4 | 1807.077 | 521.281 |
| CDC first | 1 | 1588.887 | 734.271 |
| CDC first | 4 | 1673.678 | 347.751 |

CDC had lower median run P50 latency in all four tested configurations. Polling uses a two-second scheduling delay and batches up to 20 events. The experimental blocks run on separate hosted runners, so runner differences may affect the comparison. These results do not show that CDC is always faster, or how either relay performs in production or during matched outages.

## Reproduce and inspect

Download [raw research evidence](https://github.com/sanketnichit/midas-core-banking-system/releases/download/v1.1.0/relay-research-evidence.zip) and [SHA256SUMS](https://github.com/sanketnichit/midas-core-banking-system/releases/download/v1.1.0/SHA256SUMS) from the release. The ZIP includes both order blocks, individual samples, summaries and evidence manifests. The publication gate validated the manifests before creating the release. See [experiment protocol](outbox-comparison-protocol.md) for settings and [technical report](technical-report.md) for interpretation.

This document records the released version, not results from a later documentation commit.
