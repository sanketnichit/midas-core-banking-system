# Banking API and local operations

This guide covers the INR backend. The separate EUR and consent APIs are described in their own [research notes](research/euro-payment-lab.md) and [consent guide](research/open-banking-privacy-lab.md).

## REST API

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/api/accounts` | Create an account |
| GET | `/api/accounts` | List all accounts |
| GET | `/api/accounts/{id}` | Get an account |
| POST | `/api/accounts/{id}/deposit` | Deposit money |
| POST | `/api/accounts/{id}/withdraw` | Withdraw money |
| POST | `/api/accounts/transfer` | Transfer money |
| GET | `/api/accounts/{id}/transactions` | Get transaction history |
| GET | `/api/rewards/account/{accountId}` | Get account rewards |
| GET | `/api/rewards/transaction/{transactionId}` | Get reward for a transaction |

## Database schema and upgrades

Flyway owns schema evolution; Hibernate validates mappings instead of altering tables. Fresh databases migrate automatically. V1–V3 create the core tables, constraints and customer credentials. V4–V8 add reversals, event correlation, receipt timestamps, EUR payments, consent and privacy tables.

For a database created by an earlier version of Midas, stop all old application instances, back up PostgreSQL, and review the schema before enabling legacy adoption once:

```powershell
$env:MIDAS_ADOPT_LEGACY_SCHEMA = "true"
.\mvnw.cmd spring-boot:run
```

After successful migration, remove the flag (`Remove-Item Env:MIDAS_ADOPT_LEGACY_SCHEMA`) and restart normally. Never enable this against an unrelated database. The baseline version is zero so all migrations are applied to an existing schema. The migration does not delete data or silently correct invalid records: constraint violations abort the migration and require investigation. Restore a verified backup if rollback is needed. Existing balances retain the lazy legacy ledger-baseline behavior.

The journal rejects UPDATE, DELETE and TRUNCATE at the database level; privileged administrators can still alter or remove the guard. This is not a cryptographic audit trail. The local database role remains privileged, and historical data created before the journal is not reconstructed.

## API authentication

Operator endpoints require `Authorization: Bearer <operator-token>`; `/api/customer/**` requires a customer credential. Swagger UI and the OpenAPI document remain available locally; use the Authorize button to enter the token. For a PowerShell request:

```powershell
Invoke-RestMethod http://localhost:8080/api/accounts -Headers @{ Authorization = "Bearer $env:MIDAS_API_TOKEN" }
```

Missing or incorrect credentials return HTTP 401. The API is stateless and accepts bearer headers only, not cookie or HTTP Basic authentication. The application, PostgreSQL and Kafka listen on local host ports. The operator token grants access to all operator endpoints, while separately issued customer tokens only grant access to their own customer routes. Do not deploy this demonstration publicly or use real financial data.

## Customer access

The operator provisions a short-lived credential for an existing account with `POST /api/operator/credentials/accounts/{accountId}`. The response contains a random 256-bit bearer token shown only once, its credential ID, account ID and expiry (24 hours). PostgreSQL stores only the SHA-256 hash. Revoke it with `DELETE /api/operator/credentials/{credentialId}`.

| Customer endpoint | Purpose |
|---|---|
| GET /api/customer/account | Own account |
| GET /api/customer/transactions | Own transaction history |
| GET /api/customer/rewards | Own rewards |
| POST /api/customer/transfers | Transfer from own account to a recipient |

A customer cannot access operator routes, list all accounts, issue credentials, deposit or withdraw cash. For customer transfers, the sender is derived from the authenticated credential; the body includes only recipientAccountId and amount. The Idempotency-Key header is required and scoped to the sender. The operator creates customer credentials. There is no public registration or password recovery. Revocation applies to subsequent authentication checks, not requests already in progress.

## Operational monitoring

Operator-authenticated endpoints: `GET /actuator/health`, `GET /actuator/metrics`, `GET /actuator/metrics/http.server.requests` and `GET /api/operator/operations/outbox` (pending and previously failed unpublished event counts). Outbox counts are approximate operational observations, not an atomic accounting report. Health details are hidden; metrics and health are not publicly exposed.

## Kafka delivery and recovery

The polling publisher checks for up to 20 ready records every two seconds. Each record is locked in its own PostgreSQL transaction using `FOR UPDATE SKIP LOCKED`, allowing separate workers to skip records held by another publisher. It marks a record published only after Kafka acknowledges the send. Failed sends retain the event, record a failure count and exception class, and retry with exponential backoff capped at five minutes. A crash after broker acknowledgement but before database commit can still produce duplicates; delivery is at least once, not exactly once.

The consumer validates event structure and checks it against the persisted transaction before processing rewards. Invalid events go directly to `banking-events.DLT`; other failures receive three retries with one-second backoff before dead-letter publishing. Failed dead-letter sends propagate rather than silently acknowledging the original event. Inspect and correct dead-letter records before manually republishing; automated replay is not implemented. Local Kafka topics use one partition and one replica, so this is not a high-availability configuration.

To inspect dead-letter messages in local development:

```powershell
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka:19092 --topic banking-events.DLT --from-beginning --property print.key=true --property print.headers=true
```

The DLT contains original event payloads and failure metadata. Use synthetic data only. Outbox retries may deliver later records before earlier failed records; strict aggregate ordering is not guaranteed.

## Double-entry journal and reconciliation

Each new monetary operation writes a balanced debit/credit journal record in the same database transaction as the account update. The journal stores a single amount shared by both sides, so each record balances by construction.

| Operation | Debit | Credit |
|---|---|---|
| New account opening balance | CASH | Customer liability |
| Deposit | CASH | Customer liability |
| Withdrawal | Customer liability | CASH |
| Transfer | Sender liability | Recipient liability |
| Reward | REWARD_EXPENSE | Customer liability |

Existing accounts are initialized on their first subsequent balance-changing operation using their then-current balance as a clearly labelled `LEGACY_BASELINE` against `OPENING_EQUITY`. Historical transactions are not backfilled. A zero opening balance is recorded as a baseline marker; zero rewards do not create journal entries.

`GET /api/ledger/accounts/{id}/reconciliation` (operator authentication required) compares the stored balance to journal credits minus debits using a consistent database snapshot. It returns MATCH, MISMATCH or UNINITIALIZED (a legacy account without a baseline). The journal tracks INR customer liabilities. It is not a complete bank general ledger. Application code appends records; database-level UPDATE/DELETE/TRUNCATE protection is installed through Flyway, but privileged administrators can bypass it.

## Safe money-operation retries

Send an `Idempotency-Key` header with a unique value for every intended deposit, withdrawal or transfer. Reuse the exact key, operation, account IDs and amount after a timeout. Keys are shared across operator money operations; customer transfer keys are scoped to the authenticated sender.

- A successful retry returns the original transfer record (or the current account representation for cash operations) without moving money or publishing a second event.
- Reusing a key for different operation details returns HTTP 409.
- Invalid keys return HTTP 400. Keys accept 1–128 URL-safe characters.
- PostgreSQL transaction-scoped advisory locks serialize requests with the same key, and a unique database constraint protects the stored key.
- Failed transactions roll back and do not consume the key.
- The key is optional on legacy operator routes for backward compatibility; unkeyed requests are not deduplicated. It is required for customer transfers. Deposit and withdrawal replays return the current account representation rather than a historical balance snapshot.

Example PowerShell request (reuse the generated key for retries):

```powershell
$key = [guid]::NewGuid().ToString("N")
$headers = @{ Authorization = "Bearer $env:MIDAS_API_TOKEN"; "Idempotency-Key" = $key }
$body = '{"senderAccountId":1,"recipientAccountId":2,"amount":500.00}'
Invoke-RestMethod http://localhost:8080/api/accounts/transfer -Method Post -Headers $headers -ContentType "application/json" -Body $body
```

## Monetary Input Rules

Opening balances must be non-negative. Deposits, withdrawals and transfers must be strictly positive. All input amounts accept up to 16 integer digits and two decimal places; excess precision is rejected rather than rounded. The service validates these rules independently of HTTP request validation.

Operator requests without a key remain available for compatibility. Use synthetic data only.

## Repeatable local performance check

With the application running and an existing synthetic account, use Python 3.10+ (standard library only):

```powershell
python scripts/benchmark_reads.py --account-id 1 --requests 200 --workers 8
```

Set MIDAS_API_TOKEN in the shell first. The benchmark uses only loopback HTTP and authenticated GET requests, reports observed success/failure counts, wall-clock throughput and p50/p95/p99 successful-request latency in JSON, and never moves money. It is a local smoke benchmark, not a production load test; numbers depend on your machine and dataset. A measured baseline is recorded in [verification.md](verification.md).

## Local banking dashboard

Open [http://127.0.0.1:8080/dashboard.html](http://127.0.0.1:8080/dashboard.html) after starting Midas. Select operator or customer mode and enter the corresponding bearer token. Tokens are kept only in page memory; signing out or reloading clears them. The dashboard uses live API data, not sample charts. Operator mode supports account lookup and creation, deposits, withdrawals, reconciliation, outbox status and credential issuance. Customer mode shows the authenticated account, rewards, paginated history and keyed transfers. The operator token remains privileged; do not expose the local demo publicly.

Bounded transaction-history endpoints (zero-based page, size 1–100):

- Operator: `GET /api/accounts/{id}/transactions/page?page=0&size=20`
- Customer: `GET /api/customer/transactions/page?page=0&size=20`

Responses contain items, page, size and hasNext. Results are sorted by timestamp and ID descending. Offset pagination can shift when new transactions arrive; older unbounded endpoints remain available for compatibility.

A live CI smoke check starts the packaged application, creates synthetic accounts, tests credential isolation, performs a keyed transfer twice and executes the read benchmark. Benchmark output is attached to the workflow when available; it describes the CI environment, not production capacity.

## Concurrency and system reconciliation

AccountService calls separate services for accounts, cash operations, transfers, duplicate checks and transaction records. All balance-changing paths acquire PostgreSQL account row locks; transfers take both locks in ascending ID order. Optimistic version checks remain as a secondary safeguard. A keyed operation acquires its advisory key lock before account locks.

Operator-only `GET /api/ledger/reconciliation` returns global journal totals, counts of mismatched and uninitialized accounts, orphan customer codes and reconciliation status. Offsetting account errors cannot cancel each other out in the mismatch count. A balanced journal alone does not prove that every transaction was recorded.

For a controlled synthetic write-contention check against a local running instance, set MIDAS_API_TOKEN and run `python scripts/benchmark_writes.py --requests 40 --workers 4`. The script creates two accounts, submits opposing ten-paise transfers with unique keys, checks their balances and reconciliation, and emits observed throughput and latency. It changes synthetic data; never run it against real accounts. CI records the result separately from the read benchmark.

## Compensating reversals and resilience

Operator-only `POST /api/operator/transactions/{id}/reversal` performs a full principal reversal of a completed deposit, withdrawal or transfer that has an original journal entry. It appends a linked REVERSAL transaction, flips the original journal sides and publishes an outbox event. The original record remains completed and unchanged. Retrying the same original ID returns the existing reversal. Insufficient funds prevent reversal without overdrawing; older transactions without an original journal posting are rejected. Reversals are not themselves reversible. Transfer rewards remain independent of principal reversals; this is an explicit demo policy, not a chargeback or settlement rule.

Three fixed seeds exercise randomized operations, retries and reversals against a separate integer-cent balance model. The existing concurrency integration tests cover simultaneous writes separately. The Kafka recovery experiment stops the disposable CI broker, commits and retries a keyed synthetic transfer, verifies failed outbox delivery, restarts Kafka, then checks publication, reward and reconciled balances. It records observed recovery time, not a general RPO/RTO guarantee or DORA certification. Never run this experiment against shared or production infrastructure.

## Event correlation and recovery experiments

Each HTTP request receives a server-generated X-Correlation-Id. Newly created outbox records persist the originating request ID, and the publisher sends it in a Kafka header. The consumer logs the ID and records a durable first-success receipt after processing. Retries of an existing transaction do not replace its original correlation ID. Operator-only `GET /api/operator/operations/transactions/{id}/delivery` exposes the originating and received identifiers, publication and receipt timestamps, failed attempts and observed insertion-to-publication latency. Older rows may have missing metadata. These IDs link events across the application; they are not full OpenTelemetry traces.

`scripts/outbox_latency_experiment.py` verifies correlation and reports a 12-event polling baseline. `scripts/postgres_recovery_experiment.py --confirm-disposable-stack` stops and restarts the disposable database, then verifies a keyed retry and reconciliation. Never run either mutation experiment on real banking data, and never stop shared infrastructure. The research comparison protocol is in [research/outbox-comparison-protocol.md](research/outbox-comparison-protocol.md); the optional CDC research profile is described below.

## CDC relay research profile

Default Midas uses polling. An isolated research stack can instead set MIDAS_OUTBOX_RELAY=cdc to disable the scheduled publisher and use Debezium PostgreSQL change capture. The dedicated [relay research workflow](../.github/workflows/relay-research.yml) runs both modes sequentially on fresh disposable databases and preserves raw JSON, application logs and a summary. Never switch a populated deployment to CDC with this script: it deliberately requires an empty outbox, and the connector starts without a data snapshot.

The common metric is the interval between database-assigned outbox insertion and durable consumer receipt timestamps. CDC does not populate the polling publisher's published_at field. The stable release compares both relay orders. See the [protocol](research/outbox-comparison-protocol.md) for the setup and [results](research/release-1.1-results.md) for the measurements.
