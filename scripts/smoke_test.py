"""Local end-to-end check against a running Midas instance; synthetic accounts only."""
import json
import os
from pathlib import Path
import subprocess
import sys
import time
import urllib.error
import urllib.request
import uuid

BASE = "http://127.0.0.1:8080"
TOKEN = os.environ["MIDAS_API_TOKEN"]


def call(path, expected=200, token=TOKEN, method="GET", body=None, key=None):
    headers = {}
    if token:
        headers["Authorization"] = "Bearer " + token
    if body is not None:
        headers["Content-Type"] = "application/json"
    if key:
        headers["Idempotency-Key"] = key
    req = urllib.request.Request(BASE + path, method=method, headers=headers,
                                 data=None if body is None else json.dumps(body).encode())
    try:
        with urllib.request.urlopen(req, timeout=5) as response:
            status, raw = response.status, response.read()
    except urllib.error.HTTPError as exc:
        status, raw = exc.code, exc.read()
        exc.close()
    if status != expected:
        raise AssertionError(f"{method} {path}: expected {expected}, got {status}")
    if not raw:
        return None
    try:
        return json.loads(raw)
    except ValueError:
        return raw.decode()


def open_account():
    return call("/api/accounts", expected=201, method="POST", body={
        "name": "Smoke Test", "email": f"{uuid.uuid4()}@example.com", "balance": 100
    })["id"]


def main():
    deadline = time.monotonic() + 90
    while True:
        try:
            call("/actuator/health")
            break
        except (OSError, AssertionError):
            if time.monotonic() >= deadline:
                raise RuntimeError("Application did not become ready")
            time.sleep(2)

    assert "Banking console" in call("/dashboard.html", token=None)
    assert "crypto.randomUUID" in call("/dashboard.js", token=None)
    call("/api/accounts", expected=401, token=None)
    sender, recipient = open_account(), open_account()
    cash_account = open_account()
    cash_key = str(uuid.uuid4())
    for _ in range(2):
        call(f"/api/accounts/{cash_account}/deposit", method="POST", body={"amount": 20}, key=cash_key)
    call(f"/api/accounts/{cash_account}/withdraw", expected=409, method="POST", body={"amount": 20}, key=cash_key)
    withdrawal_key = str(uuid.uuid4())
    for _ in range(2):
        call(f"/api/accounts/{cash_account}/withdraw", method="POST", body={"amount": 5}, key=withdrawal_key)
    assert call(f"/api/accounts/{cash_account}")["balance"] == 115
    assert call(f"/api/ledger/accounts/{cash_account}/reconciliation")["status"] == "MATCH"
    credential = call(f"/api/operator/credentials/accounts/{sender}", expected=201, method="POST")
    customer = credential["token"]
    try:
        assert call("/api/customer/account", token=customer)["id"] == sender
        call(f"/api/accounts/{recipient}", expected=403, token=customer)
        call("/actuator/metrics", expected=403, token=customer)
        body = {"recipientAccountId": recipient, "amount": 10}
        key = str(uuid.uuid4())
        first = call("/api/customer/transfers", token=customer, method="POST", body=body, key=key)
        replay = call("/api/customer/transfers", token=customer, method="POST", body=body, key=key)
        assert first["id"] == replay["id"]
        assert call(f"/api/accounts/{recipient}")["balance"] == 110
        page = call("/api/customer/transactions/page?page=0&size=1", token=customer)
        assert len(page["items"]) == 1 and page["items"][0]["id"] == first["id"]
        assert call(f"/api/ledger/accounts/{recipient}/reconciliation")["status"] == "MATCH"
        call(f"/api/operator/transactions/{first['id']}/reversal", expected=403, token=customer, method="POST")
        reversal = call(f"/api/operator/transactions/{first['id']}/reversal", method="POST")
        assert reversal["reversalOfId"] == first["id"]
        assert call(f"/api/operator/transactions/{first['id']}/reversal", method="POST")["id"] == reversal["id"]
        assert call(f"/api/accounts/{recipient}")["balance"] == 100
        assert call(f"/api/ledger/accounts/{recipient}/reconciliation")["status"] == "MATCH"
        call("/api/operator/operations/outbox")
        call("/actuator/metrics")
        result = subprocess.run([sys.executable, "scripts/benchmark_reads.py",
                                 "--account-id", str(sender), "--requests", "100",
                                 "--workers", "4"], text=True, capture_output=True)
        Path("target").mkdir(exist_ok=True)
        Path("target/benchmark.json").write_text(result.stdout, encoding="utf-8")
        if result.returncode:
            raise RuntimeError("Read benchmark failed: " + result.stderr)
        print(result.stdout)
    finally:
        call("/api/operator/credentials/" + credential["id"], expected=204, method="DELETE")
    call("/api/customer/account", expected=401, token=customer)
    print("Midas end-to-end smoke check passed.")


if __name__ == "__main__":
    main()
