#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-2.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""Export deterministic machine-captured clean-room session ledgers and scrubbed transcripts.

Supports two capture modes configured in cleanroom-manifest.json:
  - LOCAL_HARNESS_TRANSCRIPT: ingests the agent harness uncompacted transcript_full.jsonl
    (and recursively all invoked child subagent transcript_full.jsonl streams).
  - REMOTE_VM_SANDBOX_CAPTURE: ingests the Phase 2 unshare --net sandbox exec log,
    PATH wrapper log, GIT_TRACE2_EVENT stream, continuous workspace file-mutation monitor
    log, and recursively any VM .system_generated/tasks/task-*.log files.

Fails closed if required machine-captured logs are absent, if any referenced child
subagent transcript is missing, or if any non-provenance staged path change in the slice
is missing from the captured file-mutation ledger. Never synthesizes fabricated entries.
"""
from __future__ import annotations

import argparse
import datetime
import gzip
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import urllib.parse

PROVENANCE_PREFIX = "docs/security/cleanroom/oneid-6440/"

# Patterns scrubbed from raw transcript and command arguments prior to committing.
SECRET_PATTERNS = [
    (re.compile(r"(Authorization\s*:\s*(?:Bearer|Basic|Token)\s+)[^\s\"',;]+", re.IGNORECASE), r"\1<REDACTED>"),
    (re.compile(r"(X-Gtwy-Client-Secret\s*:\s*)[^\s\"',;]+", re.IGNORECASE), r"\1<REDACTED>"),
    (re.compile(r"\b(gh[pousr]_[A-Za-z0-9_]{20,})\b"), "<REDACTED_GH_TOKEN>"),
    (re.compile(r"\b(github_pat_[A-Za-z0-9_]{20,})\b"), "<REDACTED_GH_PAT>"),
    (re.compile(r"(?i)((?:GH_TOKEN|GITHUB_TOKEN|MYSQL_PWD|FLYWAY_PASSWORD|MARIADB_ROOT_PASSWORD|X_GTWY_CLIENT_SECRET)\s*=\s*)[^\s\"']+"), r"\1<REDACTED>"),
    (re.compile(r"-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----[\s\S]*?-----END [A-Z0-9 ]*PRIVATE KEY-----"), "<REDACTED_PRIVATE_KEY>"),
]

URL_RE = re.compile(r"https?://[^\s\"'<>)\]\\]+")


def scrub_text(text: str) -> str:
    """Remove ephemeral VM credentials, auth headers, and private keys, and strip URL queries/fragments."""
    out = text
    for pattern, repl in SECRET_PATTERNS:
        out = pattern.sub(repl, out)

    def _strip_url(match: re.Match[str]) -> str:
        raw = match.group(0)
        try:
            parsed = urllib.parse.urlsplit(raw)
        except ValueError:
            return raw.split("?", 1)[0].split("#", 1)[0]
        if not parsed.scheme or not parsed.netloc:
            return raw
        return urllib.parse.urlunsplit((parsed.scheme, parsed.netloc, parsed.path, "", ""))

    return URL_RE.sub(_strip_url, out)


XML_NAMESPACE_PREFIXES = (
    "http://www.springframework.org/schema/",
    "http://www.w3.org/2001/XMLSchema",
    "http://maven.apache.org/POM/",
    "http://java.sun.com/xml/ns/",
    "https://jakarta.ee/xml/ns/",
)


def extract_urls(text: str) -> list[str]:
    """Return deduplicated sorted query- and fragment-stripped URLs found in text."""
    found = set()
    for match in URL_RE.finditer(text):
        try:
            parsed = urllib.parse.urlsplit(match.group(0))
        except ValueError:
            continue
        host = (parsed.hostname or "").lower()
        if parsed.scheme in ("http", "https") and parsed.netloc and ("." in host or host == "localhost"):
            normalized = urllib.parse.urlunsplit((parsed.scheme, parsed.netloc, parsed.path, "", ""))
            if any(normalized.startswith(prefix) for prefix in XML_NAMESPACE_PREFIXES):
                continue
            found.add(normalized)
    return sorted(found)


def staged_non_provenance_changes(repo_root: Path, slice_base_sha: str) -> dict[str, str]:
    """Compute status map {path: status} for staged tree outside docs/security/cleanroom/oneid-6440/."""
    tree_oid = subprocess.check_output(
        ["git", "-C", str(repo_root), "write-tree"], text=True
    ).strip()
    raw = subprocess.check_output(
        ["git", "-C", str(repo_root), "diff-tree", "-r", "--name-status", "--no-renames", "-z", slice_base_sha, tree_oid]
    )
    parts = [p.decode("utf-8") for p in raw.split(b"\x00") if p]
    changes: dict[str, str] = {}
    i = 0
    while i + 1 < len(parts):
        status = parts[i]
        rel_path = parts[i + 1]
        i += 2
        if not rel_path.startswith(PROVENANCE_PREFIX):
            changes[rel_path] = status
    return changes


def load_jsonl(path: Path) -> list[dict]:
    records: list[dict] = []
    if not path.is_file():
        return records
    for line in path.read_text(encoding="utf-8", errors="replace").splitlines():
        line = line.strip()
        if not line:
            continue
        try:
            obj = json.loads(line)
            if isinstance(obj, dict):
                records.append(obj)
        except json.JSONDecodeError:
            records.append({"raw": scrub_text(line)})
    return records


def ingest_remote_vm_capture(
    slice_id: str,
    slice_base_sha: str,
    logs_dir: Path,
    tasks_dir: Path | None,
    since_epoch: float | None,
) -> tuple[list[dict], list[dict], set[str], set[str]]:
    """Ingest REMOTE_VM_SANDBOX_CAPTURE streams into ledger entries and scrubbed raw records."""
    file_events_path = logs_dir / f"slice-{slice_id}-file-events.jsonl"
    sandbox_exec_path = logs_dir / f"slice-{slice_id}-sandbox-exec.jsonl"
    wrapper_path = logs_dir / f"slice-{slice_id}-wrapper.jsonl"
    git_trace_path = logs_dir / f"slice-{slice_id}-git-trace2.jsonl"

    if not file_events_path.is_file():
        raise SystemExit(f"FAIL-CLOSED: missing workspace file-mutation monitor log: {file_events_path}")

    ledger: list[dict] = []
    raw_records: list[dict] = []
    written_paths: set[str] = set()
    deleted_paths: set[str] = set()

    # 1. Workspace file-mutation monitor events
    for rec in load_jsonl(file_events_path):
        raw_records.append({"stream": "file_monitor", "record": rec})
        event = rec.get("event", "")
        rel_path = rec.get("path", "")
        if event in ("created", "modified") and rel_path:
            written_paths.add(rel_path)
            ledger.append({
                "ts": rec.get("ts", ""),
                "slice": slice_id,
                "slice_base_sha": slice_base_sha,
                "session_id": f"vm-slice-{slice_id}",
                "tool": "workspace_file_monitor",
                "action": event,
                "path": rel_path,
                "sha256": rec.get("sha256"),
                "urls": [],
            })
        elif event == "deleted" and rel_path:
            deleted_paths.add(rel_path)
            ledger.append({
                "ts": rec.get("ts", ""),
                "slice": slice_id,
                "slice_base_sha": slice_base_sha,
                "session_id": f"vm-slice-{slice_id}",
                "tool": "workspace_file_monitor",
                "action": "deleted",
                "path": rel_path,
                "urls": [],
            })

    # 2. Phase 2 unshare --net sandbox exec events
    for rec in load_jsonl(sandbox_exec_path):
        argv = [scrub_text(str(a)) for a in rec.get("argv", [])]
        cmd_str = " ".join(argv)
        scrubbed = dict(rec)
        scrubbed["argv"] = argv
        raw_records.append({"stream": "sandbox_exec", "record": scrubbed})
        ledger.append({
            "ts": rec.get("ts", ""),
            "slice": slice_id,
            "slice_base_sha": slice_base_sha,
            "session_id": f"vm-slice-{slice_id}",
            "tool": "phase2_unshare_net_exec",
            "network_isolated": bool(rec.get("network_isolated", False)),
            "cwd": scrub_text(str(rec.get("cwd", ""))),
            "command": cmd_str,
            "exit_code": rec.get("exit_code"),
            "urls": extract_urls(cmd_str),
        })

    # 3. PATH gh/git wrapper logs
    for rec in load_jsonl(wrapper_path):
        argv = [scrub_text(str(a)) for a in rec.get("argv", [])]
        cmd_str = " ".join(argv)
        scrubbed = dict(rec)
        scrubbed["argv"] = argv
        raw_records.append({"stream": "wrapper", "record": scrubbed})
        ledger.append({
            "ts": rec.get("ts", ""),
            "slice": slice_id,
            "slice_base_sha": slice_base_sha,
            "session_id": f"vm-slice-{slice_id}",
            "tool": str(rec.get("tool", "wrapper")),
            "decision": str(rec.get("decision", "")),
            "phase2_lock": bool(rec.get("phase2_lock", False)),
            "cwd": scrub_text(str(rec.get("cwd", ""))),
            "command": cmd_str,
            "exit_code": rec.get("exit_code"),
            "urls": extract_urls(cmd_str),
        })

    # 4. GIT_TRACE2_EVENT stream
    for rec in load_jsonl(git_trace_path):
        ev = rec.get("event", "")
        if ev in ("start", "exit", "error", "child_start"):
            argv = [scrub_text(str(a)) for a in rec.get("argv", [])]
            scrubbed = {"event": ev, "time": rec.get("time", ""), "argv": argv, "code": rec.get("code")}
            raw_records.append({"stream": "git_trace2", "record": scrubbed})
            if ev == "start":
                cmd_str = " ".join(argv)
                ledger.append({
                    "ts": rec.get("time", ""),
                    "slice": slice_id,
                    "slice_base_sha": slice_base_sha,
                    "session_id": f"vm-slice-{slice_id}",
                    "tool": "git_trace2",
                    "command": cmd_str,
                    "urls": extract_urls(cmd_str),
                })

    # 5. Recursively ingest VM background task logs produced during this slice window
    if tasks_dir is not None and tasks_dir.is_dir():
        for task_log in sorted(tasks_dir.rglob("task-*.log")):
            try:
                st = task_log.stat()
            except OSError:
                continue
            if since_epoch is not None and st.st_mtime < since_epoch:
                continue
            content = task_log.read_text(encoding="utf-8", errors="replace")
            # Bound individual task log excerpt stored in raw transcript while hashing full scrubbed content
            scrubbed_full = scrub_text(content)
            digest = hashlib.sha256(scrubbed_full.encode("utf-8")).hexdigest()
            excerpt = scrubbed_full[:4096]
            raw_records.append({
                "stream": "vm_task_log",
                "task_file": task_log.name,
                "size_bytes": len(scrubbed_full.encode("utf-8")),
                "sha256": digest,
                "excerpt": excerpt,
            })

    return ledger, raw_records, written_paths, deleted_paths


def ingest_local_harness_transcript(
    slice_id: str,
    slice_base_sha: str,
    transcript_path: Path,
) -> tuple[list[dict], list[dict], set[str], set[str]]:
    """Ingest LOCAL_HARNESS_TRANSCRIPT and recursively any referenced child subagent logs."""
    if not transcript_path.is_file():
        raise SystemExit(f"FAIL-CLOSED: missing local harness transcript: {transcript_path}")

    visited: set[Path] = set()
    queue: list[tuple[str, Path]] = [("root", transcript_path.resolve())]
    ledger: list[dict] = []
    raw_records: list[dict] = []
    written_paths: set[str] = set()
    deleted_paths: set[str] = set()

    while queue:
        session_id, current = queue.pop(0)
        if current in visited:
            continue
        if not current.is_file():
            raise SystemExit(f"FAIL-CLOSED: referenced child subagent transcript missing: {current}")
        visited.add(current)
        for line in current.read_text(encoding="utf-8", errors="replace").splitlines():
            line = line.strip()
            if not line:
                continue
            scrubbed_line = scrub_text(line)
            try:
                obj = json.loads(scrubbed_line)
            except json.JSONDecodeError:
                raw_records.append({"stream": "harness", "session_id": session_id, "raw": scrubbed_line})
                continue
            raw_records.append({"stream": "harness", "session_id": session_id, "record": obj})
            child_path = obj.get("subagent_transcript") or obj.get("transcript_path")
            if isinstance(child_path, str) and child_path.strip():
                queue.append((str(obj.get("subagent_id", "child")), Path(child_path).resolve()))
            tool_name = str(obj.get("tool", obj.get("name", "")))
            if tool_name:
                path_val = str(obj.get("path", obj.get("target_file", "")))
                action = str(obj.get("action", ""))
                if path_val:
                    if action == "deleted":
                        deleted_paths.add(path_val)
                    elif tool_name in ("write_to_file", "replace_file_content", "multi_replace_file_content") or action in ("created", "modified"):
                        written_paths.add(path_val)
                cmd_val = scrub_text(str(obj.get("command", "")))
                ledger.append({
                    "ts": str(obj.get("ts", "")),
                    "slice": slice_id,
                    "slice_base_sha": slice_base_sha,
                    "session_id": session_id,
                    "tool": tool_name,
                    "action": action,
                    "path": path_val,
                    "command": cmd_val,
                    "exit_code": obj.get("exit_code"),
                    "urls": extract_urls(cmd_val + " " + str(obj.get("url", ""))),
                })

    return ledger, raw_records, written_paths, deleted_paths


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo-root", type=Path, default=Path.cwd())
    parser.add_argument("--slice", required=True, choices=["a", "b", "c", "d", "e", "f"])
    parser.add_argument("--slice-base-sha", required=True)
    parser.add_argument("--mode", choices=["LOCAL_HARNESS_TRANSCRIPT", "REMOTE_VM_SANDBOX_CAPTURE"], required=True)
    parser.add_argument("--logs-dir", type=Path, help="Directory holding slice-<x>-*.jsonl logs (REMOTE_VM_SANDBOX_CAPTURE)")
    parser.add_argument("--tasks-dir", type=Path, help="Optional VM .system_generated/tasks directory")
    parser.add_argument("--since-epoch", type=float, default=None, help="Only include task logs modified at/after this epoch")
    parser.add_argument("--transcript", type=Path, help="Root transcript_full.jsonl path (LOCAL_HARNESS_TRANSCRIPT)")
    parser.add_argument("--out-dir", type=Path, required=True)
    args = parser.parse_args()

    repo_root = args.repo_root.resolve()
    if args.mode == "REMOTE_VM_SANDBOX_CAPTURE":
        if not args.logs_dir:
            raise SystemExit("--logs-dir is required for REMOTE_VM_SANDBOX_CAPTURE")
        ledger, raw_records, written_paths, deleted_paths = ingest_remote_vm_capture(
            args.slice, args.slice_base_sha, args.logs_dir.resolve(),
            args.tasks_dir.resolve() if args.tasks_dir else None,
            args.since_epoch,
        )
    else:
        if not args.transcript:
            raise SystemExit("--transcript is required for LOCAL_HARNESS_TRANSCRIPT")
        ledger, raw_records, written_paths, deleted_paths = ingest_local_harness_transcript(
            args.slice, args.slice_base_sha, args.transcript.resolve()
        )

    # Fail-closed coverage check against staged non-provenance diff-tree
    staged_changes = staged_non_provenance_changes(repo_root, args.slice_base_sha)
    missing_writes: list[str] = []
    missing_deletes: list[str] = []
    for rel_path, status in sorted(staged_changes.items()):
        if status.startswith("D"):
            if rel_path not in deleted_paths:
                missing_deletes.append(rel_path)
        else:
            if rel_path not in written_paths:
                missing_writes.append(rel_path)

    if missing_writes or missing_deletes:
        raise SystemExit(
            "FAIL-CLOSED: staged non-provenance changes missing from machine-captured ledger: "
            f"missing_writes={missing_writes}, missing_deletes={missing_deletes}"
        )

    args.out_dir.mkdir(parents=True, exist_ok=True)
    ledger_path = args.out_dir / f"slice-{args.slice}-tool-ledger.jsonl"
    transcript_gz_path = args.out_dir / f"slice-{args.slice}-transcript.jsonl.gz"
    transcript_sha_path = args.out_dir / f"slice-{args.slice}-transcript.sha256"

    # Sort deterministically by timestamp then canonical JSON
    ledger.sort(key=lambda r: (str(r.get("ts", "")), json.dumps(r, sort_keys=True)))
    with ledger_path.open("w", encoding="utf-8") as fh:
        for entry in ledger:
            fh.write(json.dumps(entry, sort_keys=True) + "\n")

    # Write deterministic gzip (mtime=0) so transcript.jsonl.gz and .sha256 are reproducible
    raw_payload = "".join(json.dumps(r, sort_keys=True) + "\n" for r in raw_records).encode("utf-8")
    with transcript_gz_path.open("wb") as raw_fh:
        with gzip.GzipFile(filename=f"slice-{args.slice}-transcript.jsonl", mode="wb", fileobj=raw_fh, mtime=0) as gz:
            gz.write(raw_payload)

    gz_sha = hashlib.sha256(transcript_gz_path.read_bytes()).hexdigest()
    transcript_sha_path.write_text(
        f"{gz_sha}  slice-{args.slice}-transcript.jsonl.gz\n", encoding="utf-8"
    )

    summary = {
        "slice": args.slice,
        "mode": args.mode,
        "exported_at_utc": datetime.datetime.now(datetime.timezone.utc).isoformat(),
        "ledger_entries": len(ledger),
        "raw_records": len(raw_records),
        "staged_non_provenance_files": len(staged_changes),
        "transcript_gz_sha256": gz_sha,
    }
    print(json.dumps(summary, indent=2, sort_keys=True))
    return 0


if __name__ == "__main__":
    sys.exit(main())
