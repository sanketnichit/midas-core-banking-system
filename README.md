# Midas Core

A Java banking backend built with Spring Boot, PostgreSQL and Kafka. The project is an independent portfolio implementation based on banking concepts from the JPMorgan Chase Midas Core Forage simulation.

Midas handles local account balances, money transfers, rewards and transaction history. It also compares two ways of sending database events to Kafka: scheduled outbox polling and Debezium change data capture (CDC).

[![Preprint DOI](https://zenodo.org/badge/DOI/10.5281/zenodo.24683649.svg)](https://doi.org/10.5281/zenodo.24683649)

[Zenodo preprint](https://zenodo.org/records/24683649) | [Release v1.1.0](https://github.com/sanketnichit/midas-core-banking-system/releases/tag/v1.1.0) | [Test results](docs/research/release-1.1-results.md) | [Technical report](docs/research/technical-report.md)

## What it does

- Create accounts, deposit, withdraw and transfer INR.
- Prevent duplicate money movements when a request is retried with the same key.
- Keep a debit/credit journal, check balances against it and reverse completed transactions without deleting the original records.
- Send events to Kafka, retry failed deliveries and credit transfer rewards once.
- Give customers access to their own accounts and allow limited, revocable third-party consent.
- Simulate separate EUR payments with Italian and German IBAN checks and local payee-name verification.

## How it works

```mermaid
flowchart LR
    A[Browser or API client] --> B[Spring Boot]
    B --> C[(PostgreSQL)]
    C --> D[Accounting journal]
    C --> E[Outbox]
    E --> F[Polling or CDC]
    F --> G[Kafka]
    G --> H[Reward consumer]
    H --> C
```

Balances, transaction records, journal entries and outbox events are saved in one database transaction. The sender and recipient accounts are locked in ID order, so overlapping transfers do not overwrite each other's balances. Kafka delivery can be repeated, but the reward service checks the transaction ID before crediting a reward.

See [architecture](docs/architecture.md) and [banking API](docs/banking-api.md) for details.

## Run locally

You need Java 17, Docker Desktop (or Docker with Compose) and Git. Java is not needed if you run the application in Docker.

```powershell
git clone https://github.com/sanketnichit/midas-core-banking-system.git
cd midas-core-banking-system
$env:DB_PASSWORD = "your-local-password"
$env:MIDAS_API_TOKEN = [guid]::NewGuid().ToString("N") + [guid]::NewGuid().ToString("N")
docker compose -f docker-compose.yml -f compose.app.yml up --build -d
```

On Linux/macOS, use `export DB_PASSWORD='your-local-password'` and `export MIDAS_API_TOKEN=$(openssl rand -hex 32)` instead of the PowerShell assignments.

Open the [dashboard](http://127.0.0.1:8080/dashboard.html) and enter your operator token. You can also try the endpoints in [Swagger](http://127.0.0.1:8080/swagger-ui/index.html).

To run Java from your IDE or terminal instead:

```powershell
docker compose up -d
.\mvnw.cmd spring-boot:run
```

Use `./mvnw spring-boot:run` on Linux/macOS. PostgreSQL uses local port 55432, Kafka uses 9092 and the application uses 8080. All host ports are bound to loopback.

To stop the full stack:

```powershell
docker compose -f docker-compose.yml -f compose.app.yml down
```

Do not add `-v` unless you want to delete the local database and broker data.

## Try a transfer

Create two test accounts in the dashboard first. Replace the example account IDs below with their actual IDs.

```powershell
$key = [guid]::NewGuid().ToString("N")
$headers = @{ Authorization = "Bearer $env:MIDAS_API_TOKEN"; "Idempotency-Key" = $key }
$body = '{"senderAccountId":1,"recipientAccountId":2,"amount":500.00}'
Invoke-RestMethod http://localhost:8080/api/accounts/transfer -Method Post -Headers $headers -ContentType "application/json" -Body $body
```

Run the same request again with the same key. The transfer should not debit the sender twice. A successful ₹500 transfer earns a ₹5 asynchronous reward under the demo's 1% reward rule (maximum ₹100).

The [API guide](docs/banking-api.md) covers customer tokens, deposits, withdrawals, reversals, reconciliation and delivery status.

## Tests

Start PostgreSQL and Kafka first, then run:

```powershell
.\mvnw.cmd clean test
```

On Linux/macOS use `./mvnw clean test`. The suite includes unit tests, real database and Kafka integration tests, concurrent transfers, money validation, reversals, XML and consent checks. CI also starts the packaged application, runs browser checks and tests the full Docker deployment.

## Results from v1.1.0

| Check | Result |
|---|---:|
| Java tests | 83 passed |
| Relay comparison | 24 runs, 576 measured transfers |
| Write benchmark (40 transfers, four workers) | 76.44 requests/s |
| Kafka recovery drill | 5.040 s |
| PostgreSQL read recovery drill | 0.729 s |

These are measured results from local synthetic workloads on GitHub-hosted runners. They are not production guarantees.

The relay experiment compares polling and CDC in both execution orders, with one and four HTTP workers. The metric is the time from outbox insertion to a durable consumer receipt. CDC had lower median run P50 latency in all four configurations, with polling configured to run every two seconds.

Read the [full results](docs/research/release-1.1-results.md), [experiment setup](docs/research/outbox-comparison-protocol.md) or download the [raw measurements](https://github.com/sanketnichit/midas-core-banking-system/releases/download/v1.1.0/relay-research-evidence.zip).

## Repository layout

| Directory | Contents |
|---|---|
| src/main/java | Banking, Kafka, EUR and consent code |
| src/main/resources | Database migrations, dashboard and XML schema |
| src/test/java | Unit and integration tests |
| scripts | Smoke checks, benchmarks and recovery experiments |
| research | CDC settings and example payment message |
| docs | API guide, architecture and research notes |

## More information

- [Banking API and local operations](docs/banking-api.md)
- [Architecture](docs/architecture.md)
- [EUR payment simulation](docs/research/euro-payment-lab.md)
- [Consent and privacy](docs/research/open-banking-privacy-lab.md)
- [Research report](docs/research/technical-report.md)
- [Preprint on Zenodo](https://zenodo.org/records/24683649)
- [Manuscript source draft](docs/research/preprint.md)
- [Reproduction notes](docs/research/reproduction-v1.1.md)
- [Security and limits](SECURITY.md)
- [Changes](CHANGELOG.md)

Midas is a local learning project. Use made-up accounts and amounts only. It is not connected to real banks or certified against SEPA, ISO 20022, FAPI or GDPR. The experimental CDC setup needs a fresh disposable database; do not switch a populated polling deployment to CDC.

## License

Original software: [MIT](LICENSE). Original research text and experimental data: [CC BY 4.0](LICENSES/CC-BY-4.0.txt). The Maven Wrapper retains its Apache license. See [licensing details](LICENSING.md).

## Citation

For software citations, use [CITATION.cff](CITATION.cff) and the [v1.1.0 release](https://github.com/sanketnichit/midas-core-banking-system/releases/tag/v1.1.0). The research evidence is tied to source commit `9211a98422eafdf12cbb68d1bde3e28acd70488e`.

For the research comparison, cite the preprint separately:

Nichit, S. (2026). *Transactional outbox polling and change data capture in a local banking workload* (v1.0, preprint). Zenodo. [10.5281/zenodo.24683649](https://doi.org/10.5281/zenodo.24683649).

The deposit contains research material, not the software source or executable. The DOI refers to the preprint, not the GitHub software release.
