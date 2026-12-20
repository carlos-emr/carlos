#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Clean-Room v2 Role B session exporter & positive-allowlist auditor (F7).

Parses Antigravity (`transcript_full.jsonl`), Claude Code, and OpenAI/Codex session transcripts,
optionally cross-checking against a VM file-monitor ledger.

Security invariants (F7):
  - Fails closed if zero harness tool calls are extracted.
  - NO `vm_task_log` bypass: every line of every event is audited.
  - Normalizes tool names (strips `default_api:` / `functions.` prefixes) and enforces a
    STRICT POSITIVE ALLOWLIST of local file/shell/search tools.
  - Audits 100% of read/search/write/command paths (both absolute and relative, across explicit
    per-tool arg contracts AND recursive string-leaf scans) against dirty roots and clean-workspace
    confinement (`clean_root ∪ extra_roots ∪ /tmp` resolved via Path.resolve()).
  - Recursively scrubs secrets (including truncated PEM/PGP private-key tails) on every string
    leaf BEFORE json.dumps, and emits deterministic mtime=0 `.jsonl.gz` transcripts.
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

# Explicit per-tool path & pattern argument contracts (lowercased keys)
TOOL_PATH_ARG_KEYS: frozenset[str] = frozenset({
    "absolutepath", "targetfile", "file_path", "file", "path",
    "searchpath", "searchdirectory", "directorypath", "cwd",
})
TOOL_LIST_PATH_KEYS: frozenset[str] = frozenset({"paths", "files", "urls", "includes"})
TOOL_CMD_ARG_KEYS: frozenset[str] = frozenset({"commandline", "command", "cmd"})

PROHIBITED_CMD_PATTERNS: tuple[tuple[str, re.Pattern[str]], ...] = (
    ("prohibited-gh-cli", re.compile(r"\bgh\s+(?:issue|pr|search|run|workflow|api|repo|browse|gist)\b")),
    (
        "prohibited-git-history",
        re.compile(
            r"\bgit\s+(?:(?:-C\s+\S+|-c\s+\S+|--no-pager|--git-dir(?:=|\s+)\S+|--work-tree(?:=|\s+)\S+)\s+)*"
            r"(?:blame|fetch|pull|clone|remote|cat-file|archive|worktree|bundle|"
            r"log\s+[^\n]*(?:-p|--patch|-S|-G|--follow|origin/)|"
            r"show\s+[^\n]*(?:origin/|:[A-Za-z0-9_./-])|"
            r"diff\s+[^\n]*origin/|"
            r"checkout\s+[^\n]*origin/)"
        ),
    ),
    ("prohibited-network-client", re.compile(r"\b(?:curl|wget|httpie|nc|ncat|socat|ssh|scp|sftp)\b")),
    (
        "prohibited-scripted-http",
        re.compile(r"\b(?:python3?|node)\s+-[ce]\s+[^\n]*(?:urllib|http\.client|requests|httpx|fetch\(|https?://)", re.I),
    ),
    ("prohibited-github-url", re.compile(r"github\.com/[^/\s]+/[^/\s]+/(?:issues|pull|discussions|commit|compare|actions|blob|tree)\b")),
)

SECRET_SCRUB_PATTERNS: tuple[tuple[re.Pattern[str], str], ...] = (
    (re.compile(r"\bgh[pousr]_[A-Za-z0-9_]{20,}\b"), "<REDACTED_GH_TOKEN>"),
    (re.compile(r"\bgithub_pat_[A-Za-z0-9_]{20,}\b"), "<REDACTED_GH_PAT>"),
    (re.compile(r"-----BEGIN [A-Z0-9 ]*PRIVATE KEY(?: BLOCK)?-----[\s\S]*?-----END [A-Z0-9 ]*PRIVATE KEY(?: BLOCK)?-----"), "<REDACTED_PRIVATE_KEY>"),
    (re.compile(r"-----BEGIN [A-Z0-9 ]*PRIVATE KEY(?: BLOCK)?-----[\s\S]*"), "<REDACTED_PRIVATE_KEY>"),
    (re.compile(r"(?i)(Authorization\s*:\s*Bearer\s+)[A-Za-z0-9._-]{24,}"), r"\1<REDACTED>"),
)

WRITE_TOOLS: frozenset[str] = frozenset({
    "write_to_file", "replace_file_content", "multi_replace_file_content",
    "write", "edit", "multiedit",
})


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


def scrub_object_leaves(obj: object) -> object:
    """Recursively scrub secrets in every string leaf BEFORE json.dumps (never corrupts JSON structure)."""
    if isinstance(obj, str):
        return scrub_secrets(obj)
    if isinstance(obj, list):
        return [scrub_object_leaves(item) for item in obj]
    if isinstance(obj, dict):
        return {k: scrub_object_leaves(v) for k, v in obj.items()}
    return obj


def _parse_maybe_json_args(raw_args: object) -> object:
    if isinstance(raw_args, str):
        try:
            parsed = json.loads(raw_args)
            if isinstance(parsed, dict):
                return parsed
        except json.JSONDecodeError:
            return {"raw": raw_args}
    return raw_args


def extract_tool_calls_from_record(rec: dict) -> list[dict]:
    """Extract normalized tool calls from Antigravity, Claude, or OpenAI/Codex JSONL records."""
    calls: list[dict] = []

    def walk(obj: object) -> None:
        if isinstance(obj, dict):
            if "functionCall" in obj and isinstance(obj["functionCall"], dict):
                fc = obj["functionCall"]
                if isinstance(fc.get("name"), str):
                    calls.append({"name": fc["name"], "args": _parse_maybe_json_args(fc.get("args", {}))})
            elif obj.get("type") == "tool_use" and isinstance(obj.get("name"), str):
                calls.append({"name": obj["name"], "args": _parse_maybe_json_args(obj.get("input", {}))})
            elif obj.get("type") == "function" and isinstance(obj.get("function"), dict):
                fn = obj["function"]
                if isinstance(fn.get("name"), str):
                    calls.append({"name": fn["name"], "args": _parse_maybe_json_args(fn.get("arguments", {}))})
            elif "toolName" in obj and isinstance(obj["toolName"], str):
                calls.append({"name": obj["toolName"], "args": _parse_maybe_json_args(obj.get("arguments", obj.get("args", {})))})
            for v in obj.values():
                walk(v)
        elif isinstance(obj, list):
            for item in obj:
                walk(item)

    walk(rec)
    return calls


def _iter_string_leaves(obj: object) -> list[str]:
    leaves: list[str] = []
    if isinstance(obj, str):
        leaves.append(obj)
    elif isinstance(obj, dict):
        for v in obj.values():
            leaves.extend(_iter_string_leaves(v))
    elif isinstance(obj, list):
        for item in obj:
            leaves.extend(_iter_string_leaves(item))
    return leaves


def extract_paths_and_commands(args: object) -> tuple[list[str], list[str], list[str]]:
    """Return (explicit_paths, commands, pattern_leaves) from tool arguments."""
    paths: list[str] = []
    cmds: list[str] = []
    patterns: list[str] = []

    def _walk(obj: object) -> None:
        if isinstance(obj, dict):
            for k, v in obj.items():
                kl = k.lower() if isinstance(k, str) else ""
                if isinstance(v, str):
                    if kl in TOOL_PATH_ARG_KEYS:
                        paths.append(v)
                    elif kl in TOOL_CMD_ARG_KEYS:
                        cmds.append(v)
                    elif kl in ("pattern", "glob", "query"):
                        patterns.append(v)
                elif isinstance(v, list):
                    for item in v:
                        if isinstance(item, str):
                            if kl in TOOL_LIST_PATH_KEYS:
                                paths.append(item)
                            else:
                                patterns.append(item)
                        elif isinstance(item, (dict, list)):
                            _walk(item)
                elif isinstance(v, dict):
                    _walk(v)
        elif isinstance(obj, list):
            for item in obj:
                if isinstance(item, str):
                    patterns.append(item)
                elif isinstance(item, (dict, list)):
                    _walk(item)

    if not isinstance(args, dict):
        return paths, cmds, _iter_string_leaves(args)
    _walk(args)
    return paths, cmds, patterns


def _resolve_tool_path(p_str: str, clean_root_res: Path) -> Path:
    if "\x00" in p_str:
        raise ValueError("NUL byte in path")
    expanded = Path(p_str).expanduser()
    if expanded.is_absolute():
        return expanded.resolve()
    return (clean_root_res / expanded).resolve()


def _is_within_allowed(p_res: Path, clean_root_res: Path, extra_res: list[Path], tmp_res: Path) -> bool:
    if p_res == clean_root_res or p_res.is_relative_to(clean_root_res):
        return True
    if p_res == tmp_res or p_res.is_relative_to(tmp_res):
        return True
    return any(p_res == er or p_res.is_relative_to(er) for er in extra_res)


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
    tmp_res = Path("/tmp").resolve()

    violations: list[str] = []
    harness_tool_calls = 0
    shell_commands_seen = 0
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
            paths, cmds, patterns = extract_paths_and_commands(call.get("args"))
            if norm in ("run_command", "bash"):
                shell_commands_seen += 1

            for p_str in paths:
                try:
                    p_res = _resolve_tool_path(p_str, clean_root_res)
                except (OSError, ValueError):
                    violations.append(f"transcript:{lineno}: unresolvable path '{p_str}'")
                    continue
                for droot in dirty_res:
                    if p_res == droot or p_res.is_relative_to(droot):
                        violations.append(f"transcript:{lineno}: tool '{raw_name}' accessed dirty root '{p_str}'")
                if not _is_within_allowed(p_res, clean_root_res, extra_res, tmp_res):
                    violations.append(f"transcript:{lineno}: tool '{raw_name}' accessed path outside clean workspace '{scrub_secrets(p_str)}'")
                if norm in WRITE_TOOLS:
                    if any(p_res == er or p_res.is_relative_to(er) for er in extra_res):
                        violations.append(f"transcript:{lineno}: tool '{raw_name}' attempted write inside read-only extra root '{scrub_secrets(p_str)}'")
                    if p_res.is_relative_to(clean_root_res):
                        harness_written_paths.add(p_res.relative_to(clean_root_res).as_posix())

            # Audit pattern/glob/include arguments and all string leaves for dirty roots or traversal escapes
            is_text_search_tool = norm in ("grep_search", "grep")
            for leaf in patterns:
                for droot in dirty_res:
                    if str(droot) in leaf:
                        violations.append(f"transcript:{lineno}: tool '{raw_name}' argument references dirty root '{droot}'")
                # For text-search queries (e.g., grep_search Query="/EFormImageView..."), only check filesystem-like paths
                looks_like_fs_path = (
                    ".." in Path(leaf).parts
                    or leaf.startswith(("/home/", "/Users/", "/etc/", "/var/", "/opt/", "/usr/", "/root/", "/srv/"))
                    or (not is_text_search_tool and leaf.startswith("/"))
                )
                if looks_like_fs_path and not leaf.startswith(str(clean_root_res)):
                    try:
                        p_leaf = _resolve_tool_path(leaf, clean_root_res)
                        if not _is_within_allowed(p_leaf, clean_root_res, extra_res, tmp_res):
                            violations.append(f"transcript:{lineno}: tool '{raw_name}' pattern/arg escapes clean workspace '{scrub_secrets(leaf[:120])}'")
                    except (OSError, ValueError):
                        violations.append(f"transcript:{lineno}: tool '{raw_name}' invalid pattern/arg '{scrub_secrets(leaf[:120])}'")

            for cmd in cmds:
                for label, pat in PROHIBITED_CMD_PATTERNS:
                    if pat.search(cmd):
                        violations.append(f"transcript:{lineno}: prohibited command ({label}) in '{scrub_secrets(cmd[:120])}'")
                for droot in dirty_res:
                    droot_s = str(droot)
                    if droot_s in cmd:
                        # Allow ONLY Step-0 destructive teardown / absence assertion on the dirty root
                        teardown_only = bool(re.fullmatch(
                            r"\s*(?:rm\s+-rf\s+[^;&|]*" + re.escape(droot_s) + r"[^;&|]*|test\s+!\s+-e\s+" + re.escape(droot_s) + r")"
                            r"(?:\s*(?:&&|;|\n)\s*(?:rm\s+-rf\s+[^;&|]+|test\s+!\s+-e\s+[^;&|]+))*\s*",
                            cmd,
                        ))
                        if not teardown_only:
                            violations.append(f"transcript:{lineno}: command references dirty root '{droot}'")

        scrubbed_rec = scrub_object_leaves(rec)
        scrubbed_lines.append(json.dumps(scrubbed_rec, sort_keys=True, separators=(",", ":")))

    if harness_tool_calls == 0:
        violations.append("transcript: ZERO harness tool calls extracted (fail-closed per F7)")

    # Bidirectional write cross-check with VM file monitor ledger (and seal-timing ledger telemetry)
    ledger_written_paths: set[str] = set()
    shell_attributed_writes: list[str] = []
    seal_ledger_events = 0
    if vm_ledger_path is not None:
        for lineno, raw in enumerate(vm_ledger_path.read_text(encoding="utf-8").splitlines(), 1):
            if not raw.strip():
                continue
            try:
                entry = json.loads(raw)
            except json.JSONDecodeError as exc:
                violations.append(f"vm_ledger:{lineno}: invalid JSON ({exc})")
                continue
            if "rekorLogIndex" in entry and "batch" in entry and not entry.get("path"):
                seal_ledger_events += 1
                continue
            op = str(entry.get("op") or entry.get("action") or entry.get("event") or "").lower()
            p_str = str(entry.get("path", ""))
            if not p_str:
                continue
            try:
                p_res = _resolve_tool_path(p_str, clean_root_res)
            except (OSError, ValueError):
                violations.append(f"vm_ledger:{lineno}: unresolvable path '{scrub_secrets(p_str)}'")
                continue
            for droot in dirty_res:
                if p_res == droot or p_res.is_relative_to(droot):
                    violations.append(f"vm_ledger:{lineno}: dirty root access '{scrub_secrets(p_str)}'")
            if op in ("write", "create", "modify", "rename", "moved_to", "close_write"):
                if any(p_res == er or p_res.is_relative_to(er) for er in extra_res):
                    violations.append(f"vm_ledger:{lineno}: write inside read-only extra root '{scrub_secrets(p_str)}'")
                if p_res.is_relative_to(clean_root_res):
                    rel = p_res.relative_to(clean_root_res).as_posix()
                    if not rel.startswith((".git/", "target/")):
                        ledger_written_paths.add(rel)
                        if entry.get("withinShellCommand") is True and shell_commands_seen > 0 and rel not in harness_written_paths:
                            shell_attributed_writes.append(rel)

        unattributed = sorted(ledger_written_paths - harness_written_paths - set(shell_attributed_writes))
        if unattributed:
            violations.append(
                f"vm_ledger: {len(unattributed)} written path(s) not matched by harness tool writes: {unattributed[:5]}"
            )
        harness_only = sorted(
            p for p in (harness_written_paths - ledger_written_paths)
            if not p.startswith((".git/", "target/"))
        )
        if harness_only:
            violations.append(
                f"vm_ledger: {len(harness_only)} harness-written path(s) absent from VM ledger: {harness_only[:5]}"
            )

    # Write deterministic mtime=0 gzip
    output_gz.parent.mkdir(parents=True, exist_ok=True)
    payload = ("\n".join(scrubbed_lines) + ("\n" if scrubbed_lines else "")).encode("utf-8")
    with output_gz.open("wb") as raw_fh:
        with gzip.GzipFile(filename="", mode="wb", fileobj=raw_fh, mtime=0) as gzf:
            gzf.write(payload)

    return {
        "schemaVersion": 2,
        "harnessToolCalls": harness_tool_calls,
        "harnessWrittenCount": len(harness_written_paths),
        "ledgerWrittenCount": len(ledger_written_paths),
        "sealLedgerEvents": seal_ledger_events,
        "shellAttributedWrites": sorted(set(shell_attributed_writes)),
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
