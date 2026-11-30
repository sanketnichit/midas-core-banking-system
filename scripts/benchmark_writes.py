"""Controlled local write-contention check: two synthetic accounts, opposing transfers."""
import argparse
from concurrent.futures import ThreadPoolExecutor
from decimal import Decimal
import json
import math
import time
import uuid

from smoke_test import call, open_account


def percentile(samples, fraction):
    ordered = sorted(samples)
    return round(ordered[math.ceil(len(ordered) * fraction) - 1], 2) if ordered else None


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--requests", type=int, default=40)
    parser.add_argument("--workers", type=int, default=4)
    args = parser.parse_args()
    if not 2 <= args.requests <= 1000 or args.requests % 2 or not 1 <= args.workers <= 16:
        parser.error("Use an even request count from 2 to 1000 and 1 to 16 workers")
    a, b = open_account(), open_account()

    def transfer(index):
        sender, recipient = (a, b) if index % 2 == 0 else (b, a)
        start = time.perf_counter()
        try:
            result = call("/api/accounts/transfer", method="POST",
                          body={"senderAccountId": sender, "recipientAccountId": recipient, "amount": "0.10"},
                          key=str(uuid.uuid4()))
            return result["id"], (time.perf_counter() - start) * 1000, None
        except (AssertionError, OSError, ValueError) as exc:
            return None, (time.perf_counter() - start) * 1000, str(exc)

    start = time.perf_counter()
    with ThreadPoolExecutor(max_workers=args.workers) as pool:
        results = list(pool.map(transfer, range(args.requests)))
    elapsed = time.perf_counter() - start
    ids = [result[0] for result in results if result[0] is not None]
    successes = [result[1] for result in results if result[0] is not None]
    failures = [result[2] for result in results if result[2] is not None]
    balances = [Decimal(str(call(f"/api/accounts/{id}")["balance"])) for id in (a, b)]
    reconciled = [call(f"/api/ledger/accounts/{id}/reconciliation")["status"] for id in (a, b)]
    history = [len(call(f"/api/accounts/{id}/transactions")) for id in (a, b)]
    passed = (not failures and len(set(ids)) == args.requests and balances == [Decimal("100"), Decimal("100")]
              and reconciled == ["MATCH", "MATCH"] and history == [args.requests, args.requests])
    print(json.dumps({
        "requests": args.requests, "workers": args.workers, "successes": len(ids),
        "failures": len(failures), "failure_examples": failures[:5],
        "wall_seconds": round(elapsed, 4),
        "successful_requests_per_second": round(len(ids) / elapsed, 2),
        "successful_latency_ms": {name: percentile(successes, fraction)
                                  for name, fraction in (("p50", .5), ("p95", .95), ("p99", .99))},
        "final_balances": [str(value) for value in balances], "reconciliation": reconciled,
        "history_counts": history, "passed": passed,
        "scope": "synthetic local opposing transfers; reward rounds to zero"
    }, indent=2))
    return 0 if passed else 1


if __name__ == "__main__":
    raise SystemExit(main())
