"""Controlled PostgreSQL stop/restart; only use a disposable local Compose stack."""
import argparse
from decimal import Decimal
import json
from pathlib import Path
import time
import uuid

from kafka_recovery_experiment import compose, wait_until
from smoke_test import call, open_account


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--confirm-disposable-stack", action="store_true", required=True)
    parser.parse_args()
    sender, recipient = open_account(), open_account()
    key = str(uuid.uuid4())
    body = {"senderAccountId": sender, "recipientAccountId": recipient, "amount": "0.10"}
    stopped = False
    report = {"passed": False}
    try:
        compose("stop", "postgres")
        stopped = True
        start = time.monotonic()
        try:
            call("/api/accounts/transfer", method="POST", body=body, key=key)
        except (OSError, AssertionError) as exc:
            report["outage_request_failure"] = type(exc).__name__
        else:
            raise AssertionError("Request unexpectedly succeeded with PostgreSQL stopped")
        report["observed_failed_request_seconds"] = round(time.monotonic() - start, 3)
        recovery = time.monotonic()
        compose("start", "postgres")
        stopped = False

        def ready():
            try:
                return call(f"/api/accounts/{sender}")["id"] == sender
            except (OSError, AssertionError):
                return False

        wait_until(ready, 90)
        report["database_read_recovery_seconds"] = round(time.monotonic() - recovery, 3)
        first = call("/api/accounts/transfer", method="POST", body=body, key=key)
        replay = call("/api/accounts/transfer", method="POST", body=body, key=key)
        assert first["id"] == replay["id"]
        assert Decimal(str(call(f"/api/accounts/{sender}")["balance"])) == Decimal("99.90")
        assert Decimal(str(call(f"/api/accounts/{recipient}")["balance"])) == Decimal("100.10")
        for account in (sender, recipient):
            assert len(call(f"/api/accounts/{account}/transactions")) == 1
            assert call(f"/api/ledger/accounts/{account}/reconciliation")["status"] == "MATCH"
        report.update({"first_successful_retry_seconds": round(time.monotonic() - recovery, 3),
                       "committed_transfer_count": 1, "duplicate_effects": 0,
                       "reconciliation": "MATCH", "passed": True})
    finally:
        if stopped:
            compose("start", "postgres")
        Path("target").mkdir(exist_ok=True)
        Path("target/postgres-recovery.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
