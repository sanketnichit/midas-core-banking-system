# Midas Core Banking System

An event-driven banking backend built with **Spring Boot, PostgreSQL, Apache Kafka, and the Transactional Outbox pattern**.

This project is an **independent implementation inspired by concepts explored in the JPMorgan Chase Midas Core Forage simulation**. The codebase, architecture, business logic, and persistence model were implemented separately as a portfolio project.

[Stable release v1.1.0](https://github.com/sanketnichit/midas-core-banking-system/releases/tag/v1.1.0) · [Verified results](docs/research/release-1.1-results.md) · [Technical report](docs/research/technical-report.md) · [Portfolio brief](docs/portfolio-brief.md)

**Release evidence:** 83 passing automated tests; 24 comparative runs and 576 validated measured transfers. See the linked results for configuration, measurements and limitations.

## Overview

Midas Core Banking System provides a small but realistic banking backend that supports account management, deposits, withdrawals, transfers, transaction history, and asynchronous transfer rewards.

The main design goal is to demonstrate how a transactional REST backend can publish reliable domain events without tightly coupling the banking transaction to downstream processing.

## Architecture

```text
                         ┌─────────────────────┐
                         │     REST Client     │
                         │ Swagger / Postman   │
                         └──────────┬──────────┘
                                    │
                                    ▼
                         ┌─────────────────────┐
                         │   Spring Boot API   │
                         │ Controllers / DTOs  │
                         └──────────┬──────────┘
                                    │
                                    ▼
                         ┌─────────────────────┐
                         │    AccountService   │
                         │ Business Logic      │
                         └───────┬───────┬─────┘
                                 │       │
                      transaction│       │event
                                 ▼       ▼
                      ┌──────────────┐  ┌─────────────────┐
                      │ PostgreSQL   │  │ Transactional   │
                      │ Accounts     │  │ Outbox          │
                      │ Transactions │  │ outbox_event    │
                      │ Rewards      │  └────────┬────────┘
                      └──────────────┘           │
                                                 │
                                                 ▼
                                      ┌─────────────────────┐
                                      │   Outbox Publisher  │
                                      └──────────┬──────────┘
                                                 │
                                                 ▼
                                      ┌─────────────────────┐
                                      │   Apache Kafka      │
                                      │   banking-events    │
                                      └──────────┬──────────┘
                                                 │
                                                 ▼
                                      ┌─────────────────────┐
                                      │  Kafka Consumer     │
                                      │  IncentiveService   │
                                      └──────────┬──────────┘
                                                 │
                                                 ▼
                                      ┌─────────────────────┐
                                      │ Reward Calculation   │
                                      │ 1% transfer reward  │
                                      │ Maximum ₹100        │
                                      └─────────────────────┘
```

## Event Flow

A transfer follows this sequence:

1. The client calls `POST /api/accounts/transfer`.
2. `AccountService` validates the accounts and available balance.
3. Sender and recipient balances are updated in one database transaction.
4. A `BankTransaction` record is created.
5. A corresponding `OutboxEvent` is written in the same database transaction.
6. `OutboxPublisher` publishes pending events to Kafka.
7. `KafkaConsumerService` receives the event.
8. `IncentiveService` calculates and persists the reward.
9. The reward is credited back to the sender's account.

This keeps the core banking transaction independent from the asynchronous incentive workflow.

## Features

### Account Management

- Create an account with an initial balance
- Retrieve one account or all accounts
- Unique email constraint
- Optimistic locking using JPA `@Version`

### Money Operations

- Deposit money
- Withdraw money
- Transfer money between accounts
- Reject insufficient-balance operations
- Reject self-transfers
- Use `BigDecimal` for monetary values

### Transaction History

- Persist completed banking transactions
- Retrieve transaction history for an account
- Track transaction type, amount, status, timestamps, and counterpart account

### Event-Driven Processing

- Apache Kafka event publishing
- Kafka consumer for downstream processing
- `banking-events` topic
- Transactional Outbox pattern
- Pending outbox events are published asynchronously

### Incentive System

Completed transfers receive:

```text
Reward = 1% of transfer amount
Maximum reward = ₹100
```

Rewards are stored separately and protected against duplicate processing using a unique transaction constraint.

### API Error Handling

The application includes centralized exception handling for:

- Validation errors
- Missing accounts
- Insufficient balance
- Self-transfers
- Account conflicts
- Optimistic locking conflicts
- Database constraint violations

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

## Technology Stack

| Technology | Purpose |
|---|---|
| Java 17 | Application language |
| Spring Boot 4.1.1 | Backend framework |
| Spring Data JPA | Persistence layer |
| PostgreSQL 18.6 | Relational database |
| Apache Kafka 4.3.1 | Event streaming |
| Maven | Build and dependency management |
| Docker Compose | Local infrastructure |
| SpringDoc OpenAPI | API documentation |
| JUnit 5 / Mockito | Automated testing |

## Project Structure

```text
midas-core-banking-system/
├── .mvn/
├── src/
│   ├── main/
│   │   ├── java/com/sanket/midas/
│   │   │   ├── config/
│   │   │   ├── controller/
│   │   │   ├── dto/
│   │   │   ├── entity/
│   │   │   ├── exception/
│   │   │   ├── kafka/
│   │   │   ├── repository/
│   │   │   ├── service/
│   │   │   └── transaction/
│   │   └── resources/
│   │       └── application.properties
│   └── test/
│       └── java/com/sanket/midas/
├── docker-compose.yml
├── mvnw
├── mvnw.cmd
└── pom.xml
```

## Running Locally

### Prerequisites

Install:

- Java 17
- Docker Desktop
- Git

### 1. Configure local credentials

The application reads the PostgreSQL password from the `DB_PASSWORD` environment variable.

On Windows PowerShell:

```powershell
$env:DB_PASSWORD="your-password"
$env:MIDAS_API_TOKEN = [guid]::NewGuid().ToString("N") + [guid]::NewGuid().ToString("N")
```

The application requires `MIDAS_API_TOKEN`, an operator token of 32–128 URL-safe characters (letters, digits, `.`, `_`, `~`, `-`). Generate a random token, keep it private, and set it in the shell running the application. On Linux/macOS, `export MIDAS_API_TOKEN=$(openssl rand -hex 32)` generates a suitable token. Do not commit real passwords or tokens to Git.

### 2. Start PostgreSQL and Kafka

From the project root:

```powershell
docker compose up -d
```

Check the containers:

```powershell
docker compose ps
```

PostgreSQL is exposed on host port `55432`.

Kafka is exposed on host port `9092`.

### 3. Start the application

Windows:

```powershell
.\mvnw.cmd spring-boot:run
```

Linux / macOS:

```bash
./mvnw spring-boot:run
```

The API starts on:

```text
http://localhost:8080
```

## Full Docker deployment

Alternatively, start the app and both infrastructure services without installing Java locally. Set DB_PASSWORD and MIDAS_API_TOKEN as above, then run:

```powershell
docker compose -f docker-compose.yml -f compose.app.yml up --build -d
```

Open http://127.0.0.1:8080/dashboard.html. Stop with `docker compose -f docker-compose.yml -f compose.app.yml down` (do not add `-v` unless you deliberately want to delete local data). The app runs as a non-root user, waits for database and broker health checks, and publishes its HTTP port only on loopback. Keep credentials out of Git.

## Database schema and upgrades

Flyway owns schema evolution; Hibernate validates mappings instead of altering tables. Fresh databases migrate automatically. Migration V1 creates the five core tables and adopts supported older Hibernate-created schemas by adding the missing idempotency and delivery fields. V2 adds integrity constraints, indexes and a ledger mutation guard. V3 adds hashed, account-scoped customer credentials.

For a database created by an earlier version of Midas, stop all old application instances, back up PostgreSQL, and review the schema before enabling legacy adoption once:

```powershell
$env:MIDAS_ADOPT_LEGACY_SCHEMA = "true"
.\mvnw.cmd spring-boot:run
```

After successful migration, remove the flag (`Remove-Item Env:MIDAS_ADOPT_LEGACY_SCHEMA`) and restart normally. Never enable this against an unrelated database. The baseline version is zero so all migrations are applied to an existing schema. The migration does not delete data or silently correct invalid records: constraint violations abort the migration and require investigation. Restore a verified backup if rollback is needed. Existing balances retain the lazy legacy ledger-baseline behavior.

The journal rejects UPDATE, DELETE and TRUNCATE at the database level; privileged administrators can still alter or remove the guard. This is not a cryptographic audit trail. The local database role remains privileged, and historical data created before the journal is not reconstructed.

## Swagger / OpenAPI

Interactive API documentation is available at:

```text
http://localhost:8080/swagger-ui/index.html
```

The generated OpenAPI specification is available at:

```text
http://localhost:8080/v3/api-docs
```

## API authentication

Operator endpoints require `Authorization: Bearer <operator-token>`; `/api/customer/**` requires a customer credential. Swagger UI and the OpenAPI document remain available locally; use the Authorize button to enter the token. For a PowerShell request:

```powershell
Invoke-RestMethod http://localhost:8080/api/accounts -Headers @{ Authorization = "Bearer $env:MIDAS_API_TOKEN" }
```

Missing or incorrect credentials return HTTP 401. The API is stateless and accepts bearer headers only, not cookie or HTTP Basic authentication. The application, PostgreSQL and Kafka host ports bind to loopback for local use. The operator token grants access to all operator endpoints, while separately issued customer tokens only grant access to their own customer routes. Do not deploy this demonstration publicly or use real financial data.

## Customer access

The operator provisions a short-lived credential for an existing account with `POST /api/operator/credentials/accounts/{accountId}`. The response contains a random 256-bit bearer token shown only once, its credential ID, account ID and expiry (24 hours). PostgreSQL stores only the SHA-256 hash. Revoke it with `DELETE /api/operator/credentials/{credentialId}`.

| Customer endpoint | Purpose |
|---|---|
| GET /api/customer/account | Own account |
| GET /api/customer/transactions | Own transaction history |
| GET /api/customer/rewards | Own rewards |
| POST /api/customer/transfers | Transfer from own account to a recipient |

A customer cannot access operator routes, list all accounts, issue credentials, deposit or withdraw cash. For customer transfers, the sender is derived from the authenticated credential; the body includes only recipientAccountId and amount. The Idempotency-Key header is required and scoped to the sender. This is an operator-provisioned local demo, not a public customer registration, password, identity-verification or recovery system. Revocation applies to subsequent authentication checks, not requests already in progress.

## Operational monitoring

Operator-authenticated endpoints: `GET /actuator/health`, `GET /actuator/metrics`, `GET /actuator/metrics/http.server.requests` and `GET /api/operator/operations/outbox` (pending and previously failed unpublished event counts). Outbox counts are approximate operational observations, not an atomic accounting report. Health details are hidden; metrics and health are not publicly exposed.

## Example Transfer

Create two accounts and then transfer money:

```json
{
  "senderAccountId": 1,
  "recipientAccountId": 2,
  "amount": 500
}
```

A completed transfer produces a transaction event and, after asynchronous processing, a reward.

For a ₹500 transfer:

```text
Sender before transfer       ₹5000
Transfer                    -₹500
Reward                        +₹5
Sender after processing      ₹4505

Recipient before transfer   ₹5000
Transfer                    +₹500
Recipient after transfer    ₹5500
```

## Kafka delivery and recovery

The outbox publisher processes up to 20 ready records per scheduled run. Each record is locked in its own PostgreSQL transaction using `FOR UPDATE SKIP LOCKED`, allowing separate workers to skip records held by another publisher. It marks a record published only after Kafka acknowledges the send. Failed sends retain the event, record a failure count and exception class, and retry with exponential backoff capped at five minutes. A crash after broker acknowledgement but before database commit can still produce duplicates; delivery is at least once, not exactly once.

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

`GET /api/ledger/accounts/{id}/reconciliation` (operator authentication required) compares the stored balance to journal credits minus debits using a consistent database snapshot. It returns MATCH, MISMATCH or UNINITIALIZED (a legacy account without a baseline). This is a simplified INR customer-liability journal, not a complete bank general ledger or regulatory accounting system. Application code appends records; database-level UPDATE/DELETE/TRUNCATE protection is installed through Flyway, but privileged administrators can bypass it.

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

This is a local learning backend; it supports account-scoped customer credentials and keyed money operations; unkeyed operator calls remain available for compatibility. Do not expose it publicly or use real financial data.

## Testing

The project includes unit and controller tests covering account operations, transfers, validation, exception handling, incentives, and the Outbox service.

The suite includes monetary boundary tests at the API and service layers. See GitHub Actions for the latest test results.

Run the tests with:

Windows:

```powershell
.\mvnw.cmd clean test
```

Linux / macOS:

```bash
./mvnw clean test
```

## Design Highlights

### Transactional Outbox

Banking updates and their corresponding outbox records are written inside the same database transaction. This reduces the risk of updating the account successfully while losing the event that downstream services depend on.

### Optimistic Locking

Accounts use JPA optimistic locking so concurrent modifications can be detected and surfaced as a conflict instead of silently overwriting changes.

### Monetary Precision

Balances and transaction amounts use `BigDecimal` rather than floating-point types to avoid the precision problems associated with binary floating-point arithmetic.

### Idempotent Rewards

Each reward is tied to a unique transaction ID. The incentive processor checks for an existing reward before crediting a new one, while the database also enforces uniqueness.

## Portfolio Notes

This project demonstrates practical backend concepts including:

- REST API design
- Layered Spring Boot architecture
- Relational persistence with JPA
- Transaction management
- Optimistic locking
- Kafka producers and consumers
- Event-driven workflows
- Transactional Outbox pattern
- Idempotent downstream processing
- API validation and centralized exception handling
- Dockerized local infrastructure
- Automated testing
- OpenAPI / Swagger documentation

## License

This project is intended as a portfolio and learning project.

## Repeatable local performance check

With the application running and an existing synthetic account, use Python 3.10+ (standard library only):

```powershell
python scripts/benchmark_reads.py --account-id 1 --requests 200 --workers 8
```

Set MIDAS_API_TOKEN in the shell first. The benchmark uses only loopback HTTP and authenticated GET requests, reports observed success/failure counts, wall-clock throughput and p50/p95/p99 successful-request latency in JSON, and never moves money. It is a local smoke benchmark, not a production load test; numbers depend on your machine and dataset. A measured baseline is recorded in [docs/verification.md](docs/verification.md).

## Local banking dashboard

Open [http://127.0.0.1:8080/dashboard.html](http://127.0.0.1:8080/dashboard.html) after starting Midas. Select operator or customer mode and enter the corresponding bearer token. Tokens are kept only in page memory; signing out or reloading clears them. The dashboard uses live API data, not sample charts. Operator mode supports account lookup and creation, reconciliation, outbox status and credential issuance. Customer mode shows the authenticated account, rewards, paginated history and keyed transfers. The operator token remains privileged; do not expose the local demo publicly.

Bounded transaction-history endpoints (zero-based page, size 1–100):

- Operator: `GET /api/accounts/{id}/transactions/page?page=0&size=20`
- Customer: `GET /api/customer/transactions/page?page=0&size=20`

Responses contain items, page, size and hasNext. Results are sorted by timestamp and ID descending. Offset pagination can shift when new transactions arrive; older unbounded endpoints remain available for compatibility.

A live CI smoke check starts the packaged application, creates synthetic accounts, tests credential isolation, performs a keyed transfer twice and executes the read benchmark. Benchmark output is attached to the workflow when available; it describes the CI environment, not production capacity.

## Engineering documentation

- [Architecture and transaction boundaries](docs/architecture.md)
- [Verified performance baseline and test evidence](docs/verification.md)
- [Security model and known limitations](SECURITY.md)
- [Release notes](CHANGELOG.md)

The CI verification artifact includes browser screenshots captured against synthetic data when the browser checks complete successfully. See the Actions run associated with the release for the measured evidence.

## Concurrency and system reconciliation

The public account service remains a transactional facade over account lifecycle, cash operations, transfer orchestration, idempotency and shared transaction recording. All balance-changing paths acquire PostgreSQL account row locks; transfers take both locks in ascending ID order. Optimistic version checks remain as a secondary safeguard. A keyed operation acquires its advisory key lock before account locks.

Operator-only `GET /api/ledger/reconciliation` returns global journal totals, counts of mismatched and uninitialized accounts, orphan customer codes and reconciliation status. Offsetting account errors cannot cancel each other out in the mismatch count. A balanced journal total is a structural invariant, not by itself proof of complete transaction history.

For a controlled synthetic write-contention check against a local running instance, set MIDAS_API_TOKEN and run `python scripts/benchmark_writes.py --requests 40 --workers 4`. The script creates two accounts, submits opposing ten-paise transfers with unique keys, checks their balances and reconciliation, and emits observed throughput and latency. It changes synthetic data; never run it against real accounts. CI records the result separately from the read benchmark.

## Compensating reversals and resilience

Operator-only `POST /api/operator/transactions/{id}/reversal` performs a full principal reversal of a completed deposit, withdrawal or transfer that has an original journal entry. It appends a linked REVERSAL transaction, flips the original journal sides and publishes an outbox event. The original record remains completed and unchanged. Retrying the same original ID returns the existing reversal. Insufficient funds prevent reversal without overdrawing; older transactions without an original journal posting are rejected. Reversals are not themselves reversible. Transfer rewards remain independent of principal reversals; this is an explicit demo policy, not a chargeback or settlement rule.

Three fixed seeds exercise randomized operations, retries and reversals against a separate integer-cent balance model. The existing concurrency integration tests cover simultaneous writes separately. The Kafka recovery experiment stops the disposable CI broker, commits and retries a keyed synthetic transfer, verifies failed outbox delivery, restarts Kafka, then checks publication, reward and reconciled balances. It records observed recovery time, not a general RPO/RTO guarantee or DORA certification. Never run this experiment against shared or production infrastructure.

## Event correlation and recovery experiments

Each HTTP request receives a server-generated X-Correlation-Id. Newly created outbox records persist the originating request ID, and the publisher sends it in a Kafka header. The consumer logs the ID and records a durable first-success receipt after processing. Retries of an existing transaction do not replace its original correlation ID. Operator-only `GET /api/operator/operations/transactions/{id}/delivery` exposes the originating and received identifiers, publication and receipt timestamps, failed attempts and observed insertion-to-publication latency. Older rows may have missing metadata. This is application-level correlation, not a full OpenTelemetry distributed tracing installation.

`scripts/outbox_latency_experiment.py` verifies correlation and reports a 12-event polling baseline. `scripts/postgres_recovery_experiment.py --confirm-disposable-stack` stops and restarts the disposable database, then verifies a keyed retry and reconciliation. Never run either mutation experiment on real banking data, and never stop shared infrastructure. The research comparison protocol is in [docs/research/outbox-comparison-protocol.md](docs/research/outbox-comparison-protocol.md); the optional CDC research profile is described below.

## CDC relay research profile

Default Midas uses polling. An isolated research stack can instead set MIDAS_OUTBOX_RELAY=cdc to disable the scheduled publisher and use Debezium PostgreSQL change capture. The dedicated [relay research workflow](.github/workflows/relay-research.yml) runs both modes sequentially on fresh disposable databases and preserves raw JSON, application logs and a summary. Never switch a populated deployment to CDC with this script: it deliberately requires an empty outbox, and the connector starts without a data snapshot.

The common metric is the interval between database-assigned outbox insertion and durable consumer receipt timestamps. CDC does not populate the polling publisher's published_at field. The stable release includes two counterbalanced order blocks, three repeats at each of two concurrency levels, 24 transfers per repeat and approximate database counters. Both blocks passed evidence verification; see the released results. See the [protocol](docs/research/outbox-comparison-protocol.md) for scope and limitations.

## European payment research sandbox

The operator-only EUR module adds separate EUR accounts, IT/DE IBAN checks, local name verification, UUID-keyed internal settlement, append-only accounting and a restricted XML message profile. It is not connected to real banks or certified against ISO 20022 or SEPA. See [EUR payment lab](docs/research/euro-payment-lab.md).

## Delegated access and selective privacy erasure

The local Open Banking research module provides customer-issued, short-lived account-read or single-payment consent, scoped third-party bearer credentials, revocation, optional-profile deletion and minimal audit evidence. It does not implement OAuth/FAPI or certified regulatory compliance. See [consent and privacy lab](docs/research/open-banking-privacy-lab.md) and [preliminary relay results](docs/research/preliminary-relay-results.md).

## Stable 1.1 release and research evidence

[Download v1.1.0](https://github.com/sanketnichit/midas-core-banking-system/releases/tag/v1.1.0). The executable JAR, raw comparison evidence and SHA-256 checksums were published after same-commit application and research verification. The [release results](docs/research/release-1.1-results.md), [technical report](docs/research/technical-report.md), and [portfolio brief](docs/portfolio-brief.md) summarize the evidence. The published tag remains the reproducible code baseline; subsequent documentation changes do not change the released binary.
