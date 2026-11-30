"""Measure the polling relay using fresh synthetic events and persisted consumer receipts."""
import json
import math
from pathlib import Path
import time
import urllib.request
import uuid

from smoke_test import BASE, TOKEN, call, open_account


def percentile(values, fraction):
    return round(sorted(values)[max(0, math.ceil(len(values) * fraction) - 1)], 3)


def main():
    sender, recipient = open_account(), open_account()
    samples = {}
    for _ in range(12):
        request = urllib.request.Request(BASE + "/api/accounts/transfer", method="POST",
            headers={"Authorization": "Bearer " + TOKEN, "Content-Type": "application/json",
                     "Idempotency-Key": str(uuid.uuid4())},
            data=json.dumps({"senderAccountId": sender, "recipientAccountId": recipient,
                             "amount": "0.10"}).encode())
        start = time.monotonic()
        with urllib.request.urlopen(request, timeout=10) as response:
            transaction = json.load(response)
            correlation = response.headers["X-Correlation-Id"]
        assert correlation and str(uuid.UUID(correlation)) == correlation
        samples[transaction["id"]] = {"correlation": correlation, "started": start}

    pending = set(samples)
    observations = []
    deadline = time.monotonic() + 120
    while pending and time.monotonic() < deadline:
        for tx in list(pending):
            delivery = call(f"/api/operator/operations/transactions/{tx}/delivery")
            assert delivery["correlationId"] == samples[tx]["correlation"]
            if delivery["publishedAt"] and delivery["processedAt"]:
                assert delivery["receivedCorrelationId"] == delivery["correlationId"]
                relay_ms = float(delivery["relayMs"])
                assert relay_ms >= 0
                observations.append({"transaction_id": tx, "relay_ms": relay_ms,
                    "client_observed_completion_ms": round((time.monotonic() - samples[tx]["started"]) * 1000, 3),
                    "failed_attempts": delivery["failedAttempts"]})
                pending.remove(tx)
        if pending:
            time.sleep(0.25)

    report = {"relay": "postgresql polling", "requested_events": len(samples),
              "completed_events": len(observations), "unobserved_events": len(pending),
              "correlation_verified": len(observations), "observations": observations,
              "passed": not pending}
    if observations:
        for field in ("relay_ms", "client_observed_completion_ms"):
            values = [row[field] for row in observations]
            report[field + "_percentiles"] = {
                name: percentile(values, q) for name, q in (("p50", .5), ("p95", .95), ("p99", .99))}
    Path("target").mkdir(exist_ok=True)
    Path("target/outbox-latency.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(json.dumps(report, indent=2))
    assert not pending, "Some events did not reach the consumer within the observation window"
    for account in (sender, recipient):
        assert call(f"/api/ledger/accounts/{account}/reconciliation")["status"] == "MATCH"


if __name__ == "__main__":
    main()
