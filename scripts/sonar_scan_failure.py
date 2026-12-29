# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Summarize a failed scanner without retaining its raw output or trusting URLs in its task file."""

import base64
from http.client import HTTPException
import json
import os
from pathlib import Path
import re
import sys
from urllib.error import HTTPError

from sonar_reliability_report import PROJECT, fetch_sonar, write_report


# Only these fixed descriptions are retained from the credentialed process.
SIGNALS = {
    "Quality gate failed": r"quality gate status:\s*(?:failed|error)",
    "Quality gate wait timed out": r"quality gate.{0,100}(?:timeout|timed out)|timeout.{0,100}quality gate",
    "Maven dependency or plugin resolution failed": r"could not (?:transfer|resolve|find) artifact|PluginResolutionException|DependencyResolutionException",
    "HTTP 429 rate limit": r"too many requests|(?:status(?: code)?|HTTP)\s*[:=]?\s*429\b",
    "Remote service returned a server error": r"(?:status(?: code)?|HTTP)\s*[:=]?\s*5\d\d\b",
    "Authentication or authorization failed": r"not authorized|unauthorized|(?:status(?: code)?|HTTP)\s*[:=]?\s*(?:401|403)\b",
    "Connection failed or timed out": r"(?:connect|read|request) timed out|HttpTimeoutException|connection (?:reset|refused)|UnknownHostException",
    "Scanner exhausted memory": r"OutOfMemoryError|Java heap space|GC overhead limit exceeded",
    "Sonar project or base branch could not be found": r"could not find (?:the |a )?(?:default branch|project)|project.{0,40}not found",
}
IDENTIFIER = re.compile(r"[A-Za-z0-9_-]{1,128}")
VALUE = re.compile(r"(?:-?\d{1,18}(?:\.\d{1,12})?|[A-E]|true|false)")


def signals(lines):
    patterns = {key: re.compile(pattern, re.I) for key, pattern in SIGNALS.items()}
    found = set()
    for line in lines:
        found.update(key for key, pattern in patterns.items() if key not in found and pattern.search(line))
    return [key for key in SIGNALS if key in found]


def task_identifier(path):
    if not path.is_file():
        return None
    with path.open("rb") as source:
        metadata = source.read(8193)
    if len(metadata) > 8192:
        raise ValueError("Oversized scanner metadata")
    fields = {}
    for entry in metadata.decode("utf-8").splitlines():
        key, _, value = entry.partition("=")
        if key in {"ceTaskId", "projectKey"}:
            if key in fields:
                raise ValueError("Duplicate scanner metadata")
            fields[key] = value
    task_id = fields.get("ceTaskId", "")
    if fields.get("projectKey") != PROJECT or not IDENTIFIER.fullmatch(task_id):
        raise ValueError("Invalid scanner metadata")
    return task_id


def failed_conditions(gate):
    failures = []
    for condition in gate["conditions"]:
        if condition["status"] == "OK":
            continue
        metric = condition["metricKey"]
        if condition["status"] not in {"ERROR", "WARN", "NONE", "NO_VALUE"} or not re.fullmatch(r"[a-z][a-z0-9_]{0,95}", metric):
            raise ValueError("Invalid quality-gate condition")
        row = {"metric": metric, "status": condition["status"]}
        if condition.get("comparator") in {"LT", "GT", "EQ", "NE"}:
            row["comparator"] = condition["comparator"]
        for field in ("actualValue", "errorThreshold"):
            value = condition.get(field)
            if isinstance(value, str) and VALUE.fullmatch(value):
                row[field] = value
        failures.append(row)
    return failures


def collect(report, metadata, fetch):
    task_id = task_identifier(metadata)
    if task_id is None:
        report["taskLookup"] = "Scanner did not produce task metadata"
        return
    task = fetch("/api/ce/task", {"id": task_id})["task"]
    if (task["id"] != task_id or task["componentKey"] != PROJECT or
            task["status"] not in {"PENDING", "IN_PROGRESS", "SUCCESS", "FAILED", "CANCELED"}):
        raise ValueError("Unexpected compute-engine task")
    report["task"] = {"id": task_id, "status": task["status"]}
    if task["status"] != "SUCCESS":
        report["task"]["signals"] = signals([str(task.get("errorMessage", ""))])
        return
    analysis = task["analysisId"]
    if not isinstance(analysis, str) or not IDENTIFIER.fullmatch(analysis):
        raise ValueError("Invalid analysis identifier")
    report["task"]["analysisId"] = analysis
    gate = fetch("/api/qualitygates/project_status", {"analysisId": analysis})["projectStatus"]
    if gate["status"] not in {"OK", "WARN", "ERROR", "NONE"}:
        raise ValueError("Invalid quality gate")
    report["qualityGate"] = {"status": gate["status"]}
    if isinstance(gate.get("conditions"), list):
        report["qualityGate"]["failedConditions"] = failed_conditions(gate)


def main():
    folder = Path(os.environ["RUNNER_TEMP"])
    signal_file = folder / "sonar-scanner-signals.json"
    if sys.argv[1:] == ["--capture"]:
        # Bound individual reads even if a tool emits a very long line.
        lines = iter(lambda: sys.stdin.readline(16384), "")
        write_report(signal_file, signals(lines))
        return
    saved = json.loads(signal_file.read_text()) if signal_file.is_file() else []
    report = {"scannerExitCode": int(os.environ["SCANNER_EXIT_CODE"]),
              "scannerSignals": [name for name in SIGNALS if name in saved]}
    if not report["scannerSignals"]:
        report["scannerLog"] = "No recognized failure in scanner output" if signal_file.is_file() else "Capture unavailable"
    token = os.environ["SONAR_TOKEN"]
    auth = base64.b64encode((token + ":").encode()).decode()
    try:
        collect(report, folder / "sonar-scan-task.properties", lambda path, params: fetch_sonar(path, params, auth))
    except HTTPError as error:
        report["taskLookup"] = f"SonarCloud returned HTTP {error.code}"
    except (OSError, HTTPException, ValueError, KeyError, TypeError) as error:
        report["taskLookup"] = f"Task or gate unavailable ({type(error).__name__})"
    # Only identifiers, metric names and numeric values can contain server-supplied text.
    task = report.get("task", {})
    conditions = report.get("qualityGate", {}).get("failedConditions", [])
    for row in (task, *conditions):
        for key, value in row.items():
            if isinstance(value, str) and any(secret and secret in value for secret in (token, auth)):
                row[key] = "[REDACTED]"
    write_report(folder / "sonar-scan-failure.json", report)
    print("Sonar scanner failure", json.dumps(report))
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with Path(os.environ["GITHUB_STEP_SUMMARY"]).open("a", encoding="utf-8") as summary:
            summary.write("## Sonar scanner failure\n\n```json\n" + json.dumps(report, indent=2) + "\n```\n")


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        # Diagnostics must never echo arbitrary response data or credentials through a traceback.
        print(f"Sonar scanner diagnostics unavailable ({type(error).__name__})", file=sys.stderr)
        sys.exit(1)
