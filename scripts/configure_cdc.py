"""Configure the connector only on a disposable, empty outbox in CDC mode."""
import json
import os
from pathlib import Path
import subprocess
import time
import urllib.request
import urllib.error

from smoke_test import call

CONNECT = "http://127.0.0.1:18083"
COMPOSE = ["docker", "compose", "-f", "docker-compose.yml", "-f", "compose.cdc.yml"]


def sql(statement):
    return subprocess.run(COMPOSE + ["exec", "-T", "postgres", "psql", "-U", "postgres",
                          "-d", "midasdb", "-v", "ON_ERROR_STOP=1", "-At", "-c", statement],
                          check=True, capture_output=True, text=True, timeout=30).stdout.strip()


def request(path, method="GET", data=None):
    req = urllib.request.Request(CONNECT + path, method=method,
        headers={"Content-Type": "application/json"},
        data=None if data is None else json.dumps(data).encode())
    with urllib.request.urlopen(req, timeout=10) as response:
        return json.load(response)


def main():
    assert call("/api/operator/operations/outbox")["relayMode"] == "cdc"
    assert sql("select count(*) from outbox_event") == "0", "Use a fresh disposable database"
    assert sql("select count(*) from pg_replication_slots where slot_name='midas_cdc'") == "0"
    sql("CREATE PUBLICATION midas_outbox_insert FOR TABLE public.outbox_event WITH (publish='insert')")
    config = json.loads(Path("research/cdc/connector.json").read_text())
    config["database.password"] = os.environ["DB_PASSWORD"]
    deadline = time.monotonic() + 120
    while True:
        try:
            request("/connector-plugins")
            break
        except (OSError, ValueError):
            if time.monotonic() >= deadline:
                raise RuntimeError("Connect not ready") from None
            time.sleep(2)
    request("/connectors/midas-outbox/config", "PUT", config)
    # Never print the response to connector creation: it may contain credentials.
    deadline = time.monotonic() + 120
    while time.monotonic() < deadline:
        try:
            state = request("/connectors/midas-outbox/status")
        except urllib.error.HTTPError as exc:
            if exc.code not in (404, 409, 503):
                raise
            exc.close()
            time.sleep(2)
            continue
        except OSError:
            time.sleep(2)
            continue
        tasks = state.get("tasks", [])
        if any(t["state"] == "FAILED" for t in tasks):
            raise RuntimeError("Connector task failed; inspect local Connect logs")
        if (state["connector"]["state"] == "RUNNING" and tasks and
                all(t["state"] == "RUNNING" for t in tasks) and
                sql("select count(*) from pg_replication_slots where slot_name='midas_cdc' and active") == "1"):
            print("CDC connector and replication slot ready")
            return
        time.sleep(2)
    raise RuntimeError("CDC readiness timeout")


if __name__ == "__main__":
    main()
