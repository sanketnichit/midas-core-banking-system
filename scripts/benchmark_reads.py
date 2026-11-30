"""Repeatable, read-only local HTTP benchmark for synthetic Midas data."""
import argparse
import concurrent.futures
import json
import math
import os
import statistics
import time
import urllib.error
import urllib.request


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def run_request(url, token):
    started = time.perf_counter()
    request = urllib.request.Request(url, headers={"Authorization": "Bearer " + token})
    try:
        # Prevent proxy use or redirects from forwarding the local credential.
        opener = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect())
        with opener.open(request, timeout=10) as response:
            response.read()
            status = response.status
    except urllib.error.HTTPError as exc:
        status = exc.code
        exc.close()
    except (OSError, urllib.error.URLError):
        status = 0
    return status, (time.perf_counter() - started) * 1000


def percentile(values, fraction):
    ordered = sorted(values)
    return ordered[max(0, math.ceil(len(ordered) * fraction) - 1)]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--account-id", required=True, type=int)
    parser.add_argument("--requests", type=int, default=200)
    parser.add_argument("--workers", type=int, default=8)
    parser.add_argument("--port", type=int, default=8080)
    args = parser.parse_args()
    if not (args.account_id > 0 and 1 <= args.requests <= 10000
            and 1 <= args.workers <= 64 and 1 <= args.port <= 65535):
        parser.error("Use a positive account ID, 1–10000 requests, 1–64 workers and a valid port")
    token = os.environ.get("MIDAS_API_TOKEN")
    if not token:
        parser.error("Set MIDAS_API_TOKEN before running")
    url = f"http://127.0.0.1:{args.port}/api/accounts/{args.account_id}"
    status, _ = run_request(url, token)
    if status != 200:
        parser.error(f"Preflight request failed (HTTP {status}); check token, account and server")
    started = time.perf_counter()
    with concurrent.futures.ThreadPoolExecutor(max_workers=args.workers) as pool:
        results = list(pool.map(lambda _: run_request(url, token), range(args.requests)))
    elapsed = time.perf_counter() - started
    successes = [latency for status, latency in results if status == 200]
    counts = {}
    for status, _ in results:
        counts[str(status)] = counts.get(str(status), 0) + 1
    report = {
        "requests": args.requests, "workers": args.workers,
        "successes": len(successes), "failures": args.requests - len(successes),
        "status_counts": counts, "wall_seconds": round(elapsed, 4),
        "successful_requests_per_second": round(len(successes) / elapsed, 2),
        "successful_latency_ms": {
            "mean": round(statistics.mean(successes), 2),
            "p50": round(percentile(successes, .50), 2),
            "p95": round(percentile(successes, .95), 2),
            "p99": round(percentile(successes, .99), 2),
        } if successes else None,
    }
    print(json.dumps(report, indent=2))
    return 0 if len(successes) == args.requests else 1


if __name__ == "__main__":
    raise SystemExit(main())
