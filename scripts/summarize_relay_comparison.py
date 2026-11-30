"""Summarize matched runs without pooling incompatible latency measurements."""
import json
from pathlib import Path
import statistics

ROOT = Path("target/relay-comparison")


def main():
    reports = {mode: json.loads((ROOT / f"{mode}.json").read_text())
               for mode in ("polling", "cdc")}
    assert all(report["passed"] for report in reports.values())
    assert reports["polling"]["order"] == reports["cdc"]["order"]
    assert reports["polling"]["commit"] == reports["cdc"]["commit"]
    rows = []
    for workers in (1, 4):
        groups = {mode: [run for run in report["runs"] if run["workers"] == workers]
                  for mode, report in reports.items()}
        assert [(r["requests"], r["repetition"]) for r in groups["polling"]] == [
            (r["requests"], r["repetition"]) for r in groups["cdc"]]
        for mode, runs in groups.items():
            for metric in ("p50", "p95", "p99"):
                values = [run["receipt_ms_percentiles"][metric] for run in runs]
                rows.append({"relay": mode, "workers": workers, "metric": metric,
                             "median_of_run_percentiles_ms": statistics.median(values),
                             "minimum_ms": min(values), "maximum_ms": max(values),
                             "runs": len(values)})
    result = {"order": reports["polling"]["order"], "commit": reports["polling"]["commit"],
              "summary": rows, "limitations": [
        "Local synthetic workload; this block uses one runner and one relay order. Compare the reverse-order block separately.",
        "Receipt latency includes transaction and consumer processing; not broker acknowledgement latency.",
        "Database counters are approximate and include observation queries.",
        "Three repetitions are a preliminary comparison, not a production capacity claim."
    ]}
    (ROOT / "summary.json").write_text(json.dumps(result, indent=2), encoding="utf-8")
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    main()
