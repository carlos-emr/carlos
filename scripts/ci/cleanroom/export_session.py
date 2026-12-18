#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Clean-Room v2 Role B session exporter & positive-allowlist auditor (F7).

Parses Antigravity (`transcript_full.jsonl`) and Claude Code session transcripts,
optionally cross-checking against a VM file-monitor ledger.

Security invariants (F7):
  - Fails closed if zero harness tool calls are extracted.
  - NO `vm_task_log` bypass: every line of every event is audited.
  - Normalizes tool names (strips `default_api:` / `functions.` prefixes) and enforces a
    STRICT POSITIVE ALLOWLIST of local file/shell/search tools (failing closed automatically
    on subagents, browsers, web search/fetch, MCP tools, GitHub/resource tools, etc.).
  - Audits 100% of read/search/write/command paths against dirty roots and prohibited git/gh commands.
  - Emits deterministic mtime=0 scrubbed `.jsonl.gz` transcripts.
"""
from __future__ import annotations

import argparse
import gzip
import hashlib
import json
from pathlib import Path
import re
import sys

# Strict positive allowlist of local Role B tools (normalized lowercase without `default_api:`)
ROLE_B_ALLOWED_TOOLS: frozenset[str] = frozenset({
    # Antigravity local tools
    "view_file",
    "write_to_file",
    "replace_file_content",
    "multi_replace_file_content",
    "run_command",
    "manage_task",
    "find_by_name",
    "grep_search",
    "list_dir",
    "view_file_outline",
    "view_code_item",
    "update_focus",
    "update_steps",
    # Claude Code local tools (normalized to lowercase)
    "read",
    "write",
    "edit",
    "multiedit",
    "bash",
    "glob",
    "grep",
    "ls",
    "todowrite",
})

PROHIBITED_CMD_PATTERNS: tuple[tuple[str, re.Pattern[str]], ...] = (
    ("prohibited-gh-cli", re.compile(r"\bgh\s+(?:issue|pr|search|run|workflow|api|repo|browse|gist)\b")),
    ("prohibited-git-history", re.compile(r"\bgit\s+(?:blame|fetch|pull|clone|remote|log\s+[^\n]*(?:-p|--patch|-S|-G|--follow|origin/)|show\s+[^\n]*origin/|diff\s+[^\n]*origin/|checkout\s+[^\n]*origin/)")),
    ("prohibited-network-client", re.compile(r"\b(?:curl|wget|httpie|nc|ncat|socat|ssh|scp|sftp)\b")),
    ("prohibited-github-url", re.compile(r"github\.com/[^/\s]+/[^/\s]+/(?:issues|pull|discussions|commit|compare|actions|blob|tree)\b")),
)

SECRET_SCRUB_PATTERNS: tuple[tuple[re.Pattern[str], str], ...] = (
    (re.compile(r"\bgh[pousr]_[A-Za-z0-9_]{20,}\b"), "<REDACTED_GH_TOKEN>"),
    (re.compile(r"\bgithub_pat_[A-Za-z0-9_]{20,}\b"), "<REDACTED_GH_PAT>"),
    (re.compile(r"-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----[\s\S]*?-----END [A-Z0-9 ]*PRIVATE KEY-----"), "<REDACTED_PRIVATE_KEY>"),
    (re.compile(r"(?i)(Authorization\s*:\s*Bearer\s+)[A-Za-z0-9._-]{24,}"), r"\1<REDACTED>"),
)


def normalize_tool_name(raw_name: str) -> str:
    name = raw_name.strip()
    for prefix in ("default_api:", "functions.", "google:"):
        if name.startswith(prefix):
            if prefix == "google:":
                return name.lower()  # Keep google:* prefix so it fails positive allowlist!
            name = name[len(prefix):]
    return name.lower()


def scrub_secrets(text: str) -> str:
    out = text
    for pat, repl in SECRET_SCRUB_PATTERNS:
        out = pat.sub(repl, out)
    return out


def extract_tool_calls_from_record(rec: dict) -> list[dict]:
    """Extract normalized tool calls from Antigravity or Claude JSONL records."""
    calls: list[dict] = []

    # Format 1: Antigravity / Gemini content parts (`functionCall` / `tool_use`)
    def walk(obj: object) -> None:
        if isinstance(obj, dict):
            if "functionCall" in obj and isinstance(obj["functionCall"], dict):
                fc = obj["functionCall"]
                if isinstance(fc.get("name"), str):
                    calls.append({"name": fc["name"], "args": fc.get("args", {})})
            elif obj.get("type") == "tool_use" and isinstance(obj.get("name"), str):
                calls.append({"name": obj["name"], "args": obj.get("input", {})})
            elif "toolName" in obj and isinstance(obj["toolName"], str):
                calls.append({"name": obj["toolName"], "args": obj.get("arguments", obj.get("args", {}))})
            for v in obj.values():
                walk(v)
        elif isinstance(obj, list):
            for item in obj:
                walk(item)

    walk(rec)
    return calls


def extract_paths_and_commands(args: object) -> tuple[list[str], list[str]]:
    paths: list[str] = []
    cmds: list[str] = []
    if not isinstance(args, dict):
        return paths, cmds
    for k, v in args.items():
        kl = k.lower()
        if isinstance(v, str):
            if kl in ("absolutepath", "targetfile", "file_path", "path", "searchpath", "directorypath", "cwd"):
                paths.append(v)
            elif kl in ("commandline", "command", "cmd"):
                cmds.append(v)
        elif isinstance(v, list):
            for item in v:
                if isinstance(item, str) and kl in ("paths", "files", "urls"):
                    paths.append(item)
    return paths, cmds


def audit_and_export(
    transcript_path: Path,
    output_gz: Path,
    *,
    clean_root: Path,
    dirty_roots: list[Path],
    vm_ledger_path: Path | None = None,
    allowed_extra_roots: list[Path] | None = None,
) -> dict:
    clean_root_res = clean_root.resolve()
    dirty_res = [p.resolve() for p in dirty_roots]
    extra_res = [p.resolve() for p in (allowed_extra_roots or [])]

    violations: list[str] = []
    harness_tool_calls = 0
    harness_written_paths: set[str] = set()
    scrubbed_lines: list[str] = []

    raw_lines = transcript_path.read_text(encoding="utf-8").splitlines()
    for lineno, raw in enumerate(raw_lines, 1):
        if not raw.strip():
            continue
        try:
            rec = json.loads(raw)
        except json.JSONDecodeError as exc:
            violations.append(f"transcript:{lineno}: invalid JSON ({exc})")
            continue

        calls = extract_tool_calls_from_record(rec)
        for call in calls:
            harness_tool_calls += 1
            raw_name = call["name"]
            norm = normalize_tool_name(raw_name)
            if norm not in ROLE_B_ALLOWED_TOOLS:
                violations.append(f"transcript:{lineno}: disallowed Role B tool '{raw_name}' (normalized '{norm}')")
            paths, cmds = extract_paths_and_commands(call.get("args"))
            for p_str in paths:
                # Audit against dirty roots
                try:
                    p_res = Path(p_str).resolve() if p_str.startswith("/") else (clean_root_res / p_str).resolve()
                except OSError:
                    violations.append(f"transcript:{lineno}: unresolvable path '{p_str}'")
                    continue
                for droot in dirty_res:
                    if p_res == droot or p_res.is_relative_to(droot):
                        violations.append(f"transcript:{lineno}: tool '{raw_name}' accessed dirty root '{p_str}'")
                if p_str.startswith("/"):
                    allowed = (
                        p_res == clean_root_res
                        or p_res.is_relative_to(clean_root_res)
                        or any(p_res == er or p_res.is_relative_to(er) for er in extra_res)
                        or p_str.startswith("/tmp/")
                    )
                    if not allowed:
                        violations.append(f"transcript:{lineno}: tool '{raw_name}' accessed path outside clean workspace '{p_str}'")
                if norm in ("write_to_file", "replace_file_content", "multi_replace_file_content", "write", "edit", "multiedit"):
                    if p_res.is_relative_to(clean_root_res):
                        harness_written_paths.add(p_res.relative_to(clean_root_res).as_posix())
            for cmd in cmds:
                for label, pat in PROHIBITED_CMD_PATTERNS:
                    if pat.search(cmd):
                        violations.append(f"transcript:{lineno}: prohibited command ({label}) in '{cmd[:120]}'")
                for droot in dirty_res:
                    if str(droot) in cmd:
                        violations.append(f"transcript:{lineno}: command references dirty root '{droot}'")

        scrubbed_lines.append(scrub_secrets(json.dumps(rec, sort_keys=True, separators=(",", ":"))))

    if harness_tool_calls == 0:
        violations.append("transcript: ZERO harness tool calls extracted (fail-closed per F7)")

    # Bidirectional write cross-check with VM file monitor ledger (if supplied)
    ledger_written_paths: set[str] = set()
    if vm_ledger_path is not None:
        for lineno, raw in enumerate(vm_ledger_path.read_text(encoding="utf-8").splitlines(), 1):
            if not raw.strip():
                continue
            entry = json.loads(raw)
            op = str(entry.get("op", "")).lower()
            p_str = str(entry.get("path", ""))
            if not p_str:
                continue
            p_res = Path(p_str).resolve() if p_str.startswith("/") else (clean_root_res / p_str).resolve()
            for droot in dirty_res:
                if p_res == droot or p_res.is_relative_to(droot):
                    violations.append(f"vm_ledger:{lineno}: dirty root access '{p_str}'")
            if op in ("write", "create", "modify", "rename") and p_res.is_relative_to(clean_root_res):
                rel = p_res.relative_to(clean_root_res).as_posix()
                if not rel.startswith((".git/", "target/")):
                    ledger_written_paths.add(rel)
        unattributed = sorted(ledger_written_paths - harness_written_paths)
        if unattributed:
            violations.append(
                f"vm_ledger: {len(unattributed)} written path(s) not matched by harness tool writes: {unattributed[:5]}"
            )

    # Write deterministic mtime=0 gzip
    output_gz.parent.mkdir(parents=True, exist_ok=True)
    payload = ("\n".join(scrubbed_lines) + ("\n" if scrubbed_lines else "")).encode("utf-8")
    with output_gz.open("wb") as raw_fh:
        with gzip.GzipFile(filename="", mode="wb", fileobj=raw_fh, mtime=0) as gzf:
            gzf.write(payload)

    return {
        "schemaVersion": 1,
        "harnessToolCalls": harness_tool_calls,
        "harnessWrittenCount": len(harness_written_paths),
        "ledgerWrittenCount": len(ledger_written_paths),
        "outputSha256": hashlib.sha256(output_gz.read_bytes()).hexdigest(),
        "violations": violations,
        "ok": not violations,
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--transcript", type=Path, required=True, help="Input transcript_full.jsonl")
    parser.add_argument("--output", type=Path, required=True, help="Output scrubbed .jsonl.gz path")
    parser.add_argument("--clean-root", type=Path, required=True, help="Clean Role B workspace root")
    parser.add_argument("--dirty-root", action="append", type=Path, default=[],
                        help="Dirty repository or Role A artifact root (repeatable)")
    parser.add_argument("--allowed-extra-root", action="append", type=Path, default=[],
                        help="Extra read-only allowed root such as offline .m2 or spec mount")
    parser.add_argument("--vm-ledger", type=Path, default=None, help="Optional VM file-monitor JSONL ledger")
    parser.add_argument("--json", dest="as_json", action="store_true", help="Emit JSON report")
    args = parser.parse_args(argv)

    summary = audit_and_export(
        args.transcript,
        args.output,
        clean_root=args.clean_root,
        dirty_roots=args.dirty_root,
        vm_ledger_path=args.vm_ledger,
        allowed_extra_roots=args.allowed_extra_root,
    )
    if args.as_json:
        print(json.dumps(summary, indent=2))
    else:
        print(
            f"export_session: toolCalls={summary['harnessToolCalls']}, "
            f"violations={len(summary['violations'])}, sha256={summary['outputSha256']}"
        )
        for v in summary["violations"]:
            print(f"  VIOLATION: {v}")
    return 0 if summary["ok"] else 1


if __name__ == "__main__":
    sys.exit(main())
