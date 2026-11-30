# Preliminary polling versus CDC results

Source: successful [research workflow 46410478171](https://github.com/sanketnichit/midas-core-banking-system/actions/runs/46410478171), commit 4062c66ee007b288f5185c59a0cfd68a6bc8e2fe. Raw artifacts remain associated with that workflow.

The common measure is database-assigned outbox insertion to durable consumer receipt, not commit-to-broker latency. Each configuration has three repetitions of 12 measured transfers; warm-ups excluded.

| Workers | Relay | Run P50 values (ms) | Median run P50 (ms) | Median run P95 (ms) |
|---:|---|---|---:|---:|
| 1 | Polling | 1529.566, 1664.044, 1573.250 | 1573.250 | 1750.774 |
| 1 | CDC | 820.867, 806.032, 804.816 | 806.032 | 842.198 |
| 4 | Polling | 1717.657, 1691.556, 1764.756 | 1717.657 | 1774.575 |
| 4 | CDC | 487.763, 381.922, 514.762 | 487.763 | 504.575 |

The 12 runs completed successfully (144 measured transfers). Under this configuration, CDC's median run P50 was lower at both concurrency levels. Polling uses a two-second scheduling delay. The fixed ordering, small workloads, a single shared hosted runner, approximate database counters and absence of equivalent outage trials limit interpretation. These are preliminary observations, not proof that CDC always performs better.

Companion [application CI 46410478279](https://github.com/sanketnichit/midas-core-banking-system/actions/runs/46410478279) completed 77 tests without failure. In that run the Kafka stop/restart drill measured 5.46 s recovery from restart command and the PostgreSQL drill measured 0.646 s read recovery. These are separate single-run local observations, not production guarantees.
