"""Repeatable synthetic comparison of one active relay at a time."""
import argparse
from concurrent.futures import ThreadPoolExecutor
from decimal import Decimal
import json
import math
import os
from pathlib import Path
import subprocess
import time
import urllib.request
import uuid

from smoke_test import BASE, TOKEN, call, open_account


def percentile(values, fraction):
    return round(sorted(values)[math.ceil(len(values) * fraction) - 1], 3)


def sql(statement, relay):
    command = ["docker", "compose", "-f", "docker-compose.yml"]
    if relay == "cdc":
        command += ["-f", "compose.cdc.yml"]
    return subprocess.run(command + ["exec", "-T", "postgres", "psql", "-U", "postgres",
        "-d", "midasdb", "-v", "ON_ERROR_STOP=1", "-At", "-c", statement],
        check=True, capture_output=True, text=True, timeout=30).stdout.strip()


def database_stats(relay):
    values = sql("select xact_commit, xact_rollback, blks_read, blks_hit, tup_inserted, "
                 "tup_updated, tup_fetched from pg_stat_database where datname=current_database()", relay)
    fields = ("commits", "rollbacks", "blocks_read", "blocks_hit", "tuples_inserted", "tuples_updated", "tuples_fetched")
    return dict(zip(fields, map(int, values.split("|"))))


def run_batch(relay, size, workers):
    a, b = open_account(), open_account()

    def submit(index):
        source, target = (a, b) if index % 2 == 0 else (b, a)
        request = urllib.request.Request(BASE + "/api/accounts/transfer", method="POST",
            headers={"Authorization": "Bearer " + TOKEN, "Content-Type": "application/json",
                     "Idempotency-Key": str(uuid.uuid4())},
            data=json.dumps({"senderAccountId": source, "recipientAccountId": target,
                             "amount": "0.10"}).encode())
        start = time.monotonic()
        with urllib.request.urlopen(request, timeout=15) as response:
            tx = json.load(response)["id"]
            correlation = response.headers["X-Correlation-Id"]
        assert str(uuid.UUID(correlation)) == correlation
        return tx, correlation, (time.monotonic() - start) * 1000

    before = database_stats(relay)
    started = time.monotonic()
    with ThreadPoolExecutor(max_workers=workers) as pool:
        submitted = list(pool.map(submit, range(size)))
    submitted_at = time.monotonic()
    pending = {tx: (corr, http) for tx, corr, http in submitted}
    assert len(pending) == size
    samples = []
    deadline = time.monotonic() + 120
    while pending and time.monotonic() < deadline:
        for tx, (corr, http) in list(pending.items()):
            delivery = call(f"/api/operator/operations/transactions/{tx}/delivery")
            assert delivery["correlationId"] == corr
            if delivery["processedAt"] and (relay == "cdc" or delivery["publishedAt"]):
                assert delivery["receivedCorrelationId"] == corr
                # CDC does not claim a polling publisher acknowledgement.
                if relay == "cdc":
                    assert delivery["publishedAt"] is None
                delay = float(delivery["receiptMs"])
                assert delay >= 0
                samples.append({"transaction_id": tx, "http_ms": round(http, 3),
                                "receipt_ms": delay, "failed_polling_attempts": delivery["failedAttempts"]})
                del pending[tx]
        if pending:
            time.sleep(0.1)
    observed_at = time.monotonic()
    after = database_stats(relay)
    assert not pending, f"{len(pending)} missing receipts"
    assert len(samples) == size
    for account in (a, b):
        assert Decimal(str(call(f"/api/accounts/{account}")["balance"])) == Decimal("100")
        assert len(call(f"/api/accounts/{account}/transactions")) == size
        assert call(f"/api/ledger/accounts/{account}/reconciliation")["status"] == "MATCH"
    report = {"requests": size, "workers": workers, "unique_receipts": len(samples),
              "missing_receipts": len(pending), "balances_match": True,
              "http_submission_seconds": round(submitted_at - started, 4),
              "batch_observed_seconds": round(observed_at - started, 4),
              "database_stats_delta_approximate": {k: after[k] - before[k] for k in before},
              "samples": samples}
    for field in ("receipt_ms", "http_ms"):
        report[field + "_percentiles"] = {
            name: percentile([s[field] for s in samples], q)
            for name, q in (("p50", .5), ("p95", .95), ("p99", .99))}
    if relay == "cdc":
        lag = sql("select coalesce(pg_wal_lsn_diff(pg_current_wal_lsn(), confirmed_flush_lsn),0) "
                  "from pg_replication_slots where slot_name='midas_cdc'", relay)
        report["slot_confirmed_flush_lag_bytes"] = int(Decimal(lag))
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--relay", choices=("polling", "cdc"), required=True)
    parser.add_argument("--repetitions", type=int, default=3)
    parser.add_argument("--requests", type=int, default=12)
    args = parser.parse_args()
    if not 1 <= args.repetitions <= 10 or not 2 <= args.requests <= 100 or args.requests % 2:
        parser.error("Use 1–10 repetitions and an even request count of 2–100")
    assert call("/api/operator/operations/outbox")["relayMode"] == args.relay
    output = Path("target/relay-comparison")
    output.mkdir(parents=True, exist_ok=True)
    report = {"relay": args.relay, "commit": os.environ.get("GITHUB_SHA"),
              "order": os.environ.get("RELAY_ORDER", "manual"), "measurement": "database insertion to durable consumer receipt, same clock",
              "warmup": run_batch(args.relay, 2, 1), "runs": [], "passed": False}
    try:
        for workers in (1, 4):
            for repetition in range(1, args.repetitions + 1):
                batch = run_batch(args.relay, args.requests, workers)
                batch["repetition"] = repetition
                report["runs"].append(batch)
                print(f"{args.relay} workers={workers} repetition={repetition} "
                      f"receipt p50={batch['receipt_ms_percentiles']['p50']} ms", flush=True)
        report["passed"] = True
    finally:
        (output / f"{args.relay}.json").write_text(json.dumps(report, indent=2), encoding="utf-8")


if __name__ == "__main__":
    main()
