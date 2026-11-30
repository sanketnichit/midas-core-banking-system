# Midas Core: project brief

[Repository](https://github.com/sanketnichit/midas-core-banking-system) | [v1.1.0](https://github.com/sanketnichit/midas-core-banking-system/releases/tag/v1.1.0) | [Report](research/technical-report.md) | [Results](research/release-1.1-results.md)

Midas is an independent banking backend inspired by the JPMorgan Chase Forage exercise. It uses Java 17, Spring Boot, PostgreSQL, Kafka, Flyway and Docker Compose.

The main problem is keeping account balances correct while events are sent to Kafka separately from the banking transaction.

## Main work

- Store balances, transactions, debit/credit entries and outbox events together.
- Use ordered account locks and idempotency keys to handle retries and concurrent transfers.
- Keep original records when reversing a transaction.
- Test Kafka and PostgreSQL failures using a disposable local stack.
- Compare scheduled polling with Debezium CDC using the same transaction workload.
- Simulate EUR payments, third-party consent and optional-profile deletion.

## Results

The v1.1.0 build passed 83 tests. The relay comparison covered 576 measured transfers across 24 runs. CDC had lower median run P50 receipt latency in all four configurations tested. The polling interval was two seconds.

Kafka recovery took 5.040 seconds in the release drill. PostgreSQL read recovery took 0.729 seconds. These numbers describe the test environment, not a production service.

## Demo

1. Start the local stack and open the dashboard.
2. Create two test accounts and send a keyed transfer twice.
3. Check the account history, journal reconciliation and event receipt.
4. Reverse the transfer and inspect the original and reversal records.
5. Open the released research results to compare the two Kafka delivery methods.

This is a learning project, not a regulated bank or certified payment service. The experiments use small synthetic workloads on hosted runners and do not compare matched infrastructure outages across both relay modes.
