"""Fail closed on incomplete or inconsistent matched relay evidence."""
import hashlib
import json
import math
import os
from pathlib import Path
import statistics

ROOT = Path("target/relay-comparison")


def require(condition, message):
    if not condition:
        raise ValueError(message)


def quantile(values, q):
    return round(sorted(values)[math.ceil(q * len(values)) - 1], 3)


def main():
    reports = {mode: json.loads((ROOT / f"{mode}.json").read_text())
               for mode in ("polling", "cdc")}
    order = os.environ.get("RELAY_ORDER")
    sha = os.environ.get("GITHUB_SHA")
    expected = {(workers, repetition) for workers in (1, 4) for repetition in range(1, 4)}
    checked = 0
    for mode, report in reports.items():
        require(report["relay"] == mode and report["passed"], f"{mode}: failed report")
        require(report["order"] == order and report["commit"] == sha, f"{mode}: provenance mismatch")
        require(len(report["runs"]) == 6, f"{mode}: incomplete runs")
        require({(r["workers"], r["repetition"]) for r in report["runs"]} == expected, "run grid mismatch")
        seen = set()
        for run in report["runs"]:
            require(run["requests"] == 24 and run["unique_receipts"] == 24 and run["missing_receipts"] == 0
                    and run["balances_match"], "financial or delivery invariant failed")
            require(len(run["samples"]) == 24, "sample count mismatch")
            for s in run["samples"]:
                require(s["transaction_id"] not in seen, "duplicate transaction ID within relay")
                seen.add(s["transaction_id"])
                for field in ("receipt_ms", "http_ms"):
                    require(math.isfinite(s[field]) and s[field] >= 0, "invalid latency")
            for field in ("receipt_ms", "http_ms"):
                values = [s[field] for s in run["samples"]]
                for key, q in (("p50", .5), ("p95", .95), ("p99", .99)):
                    require(abs(run[field + "_percentiles"][key] - quantile(values, q)) < .0011,
                            "percentile inconsistent with raw samples")
            checked += len(run["samples"])
    summary = json.loads((ROOT / "summary.json").read_text())
    require(summary["order"] == order and summary["commit"] == sha, "summary provenance mismatch")
    require(len(summary["summary"]) == 12, "summary grid incomplete")
    for row in summary["summary"]:
        runs = [r for r in reports[row["relay"]]["runs"] if r["workers"] == row["workers"]]
        values = [r["receipt_ms_percentiles"][row["metric"]] for r in runs]
        require(row["runs"] == len(values) and row["median_of_run_percentiles_ms"] == statistics.median(values)
                and row["minimum_ms"] == min(values) and row["maximum_ms"] == max(values), "incorrect summary")
    files = ("polling.json", "cdc.json", "summary.json")
    manifest = {"commit": sha, "relay_order": order, "validated_measured_samples": checked,
                "sha256": {name: hashlib.sha256((ROOT / name).read_bytes()).hexdigest() for name in files}}
    (ROOT / "evidence-manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    print(json.dumps(manifest, indent=2))


if __name__ == "__main__":
    main()
