"""Destructive-to-availability experiment: only run against a disposable local Compose stack."""
import argparse
from decimal import Decimal
import json
import subprocess
import time
import uuid
from pathlib import Path

from smoke_test import call, open_account


def compose(*args):
    return subprocess.run(["docker", "compose", *args], check=True, text=True,
                          capture_output=True, timeout=90).stdout.strip()


def event_state(transaction_id):
    tx = int(transaction_id)
    value = compose("exec", "-T", "postgres", "psql", "-U", "postgres", "-d", "midasdb",
                    "-At", "-c", f"select coalesce(publish_attempts,0), "
                    f"case when published_at is null then 0 else 1 end "
                    f"from outbox_event where transaction_id={tx}")
    attempts, published = value.split("|")
    return int(attempts), bool(int(published))


def wait_until(check, seconds):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if check():
            return
        time.sleep(0.5)
    raise AssertionError("Recovery condition not reached within time budget")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--confirm-disposable-stack", action="store_true", required=True)
    parser.parse_args()
    sender, recipient = open_account(), open_account()
    key = str(uuid.uuid4())
    body = {"senderAccountId": sender, "recipientAccountId": recipient, "amount": "10.00"}
    # Isolate this outage from prior benchmark traffic. A sequential publisher
    # can spend many retry timeouts on older events if the backlog is not drained.
    wait_until(lambda: call("/api/operator/operations/outbox")["pending"] == 0, 120)
    stopped = False
    report = {"precondition_pending_events": 0, "passed": False}
    try:
        compose("stop", "kafka")
        stopped = True
        start = time.monotonic()
        first = call("/api/accounts/transfer", method="POST", body=body, key=key)
        tx = first["id"]
        replay = call("/api/accounts/transfer", method="POST", body=body, key=key)
        assert replay["id"] == tx
        assert Decimal(str(call(f"/api/accounts/{recipient}")["balance"])) == Decimal("110.00")
        wait_until(lambda: event_state(tx)[0] > 0, 90)
        attempts, published = event_state(tx)
        assert not published
        report["outage_seconds_observed"] = round(time.monotonic() - start, 3)
        report["failed_publish_attempts_before_restart"] = attempts
        recovery_start = time.monotonic()
        compose("start", "kafka")
        stopped = False

        def recovered():
            if not event_state(tx)[1]:
                return False
            try:
                reward = call(f"/api/rewards/transaction/{tx}")
                return Decimal(str(reward["rewardAmount"])) == Decimal("0.10")
            except AssertionError:
                return False

        wait_until(recovered, 120)
        report["recovery_seconds_from_restart_command"] = round(time.monotonic() - recovery_start, 3)
        assert Decimal(str(call(f"/api/accounts/{sender}")["balance"])) == Decimal("90.10")
        assert Decimal(str(call(f"/api/accounts/{recipient}")["balance"])) == Decimal("110.00")
        for id in (sender, recipient):
            assert call(f"/api/ledger/accounts/{id}/reconciliation")["status"] == "MATCH"
            assert len(call(f"/api/accounts/{id}/transactions")) == 1
        report.update({"committed_transfers": 1, "observed_lost_transfers": 0,
                       "duplicate_transfer_effects": 0, "reward_amount": "0.10",
                       "reconciliation": "MATCH", "passed": True})
    finally:
        if stopped:
            compose("start", "kafka")
        Path("target").mkdir(exist_ok=True)
        Path("target/kafka-recovery.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
