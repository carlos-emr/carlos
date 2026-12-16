#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""The one-shot ledger of the held-back split: an append-only file beside the freeze that says which runs were started.

The held-back notes are run ONCE per (freeze, code, run number): three candidate runs and three baseline runs, each started
exactly once. A name on a record file is not a record of that: `run1.jsonl`, `run1-again.jsonl` and `run1-third-try.jsonl`
are three names. The ledger is keyed by what a run IS (the freeze's sha256, the split, the code and the run number) and is
written BEFORE the first note is sent, so a run that crashed halfway still counts as started: a "second try" of a held-back
run needs the ledger to say so, and only Ben says so (a `reset` line, which this module never writes on its own).

  ledgers/<freeze sha256>.ledger.jsonl   (beside this module; named by the freeze's CONTENT, so a copy of the freeze at another
  path has the same ledger)   one JSON object per line, append only:
      {"event": "start", "freeze_sha256", "split", "code", "run", "out", "started_utc"}
      {"event": "reset", "freeze_sha256", "split", "code", "run", "by", "reason", "reset_utc"}   (Ben's decision)

`start` lines for the development split are written too, but only the held-back split is refused a second start.
Stdlib only, offline.
"""
import argparse
import json
import os
import sys
from datetime import datetime, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import common  # noqa: E402

KEY = ("freeze_sha256", "split", "code", "run")


# One fixed directory, one file per FREEZE CONTENT: a copy of the freeze under another name or path has the same sha256 and so the
# same ledger (a ledger beside the freeze's path was a new, empty ledger for every copy).
LEDGER_DIR = Path(__file__).resolve().parent / "ledgers"


def path_for_sha(freeze_sha256):
    if not (isinstance(freeze_sha256, str) and len(freeze_sha256) == 64 and all(c in "0123456789abcdef" for c in freeze_sha256)):
        raise ValueError("the ledger is named by the freeze's full sha256")
    return LEDGER_DIR / f"{freeze_sha256}.ledger.jsonl"


def path_for(freeze_path):
    return path_for_sha(common.file_sha(freeze_path))


def entries(ledger):
    return common.read_jsonl(ledger) if Path(ledger).exists() else []


def same_run(entry, key):
    return all(entry.get(name) == key[name] for name in KEY)


def starts_left(ledger, key):
    """How many more starts of this run the ledger allows: one, plus one for each reset after the last start."""
    allowed = 1
    for entry in entries(ledger):
        if not same_run(entry, key):
            continue
        if entry.get("event") == "start":
            allowed -= 1
        elif entry.get("event") == "reset" and entry.get("by"):
            allowed += 1
    return allowed


def refusal(ledger, key):
    """Why this run may not start, or None."""
    if starts_left(ledger, key) <= 0:
        return (f"the ledger already holds a start of {key['split']} {key['code']} run {key['run']} for this freeze: a held-back "
                "run is started once; only Ben can reset it")
    return None


def _append(ledger, entry):
    """One line, appended and flushed to disk before the caller goes on (O_APPEND: two writers cannot overwrite each other)."""
    line = (json.dumps(entry, sort_keys=True) + "\n").encode("utf-8")
    Path(ledger).parent.mkdir(parents=True, exist_ok=True)
    descriptor = os.open(str(ledger), os.O_WRONLY | os.O_APPEND | os.O_CREAT, 0o644)
    try:
        os.write(descriptor, line)
        os.fsync(descriptor)
    finally:
        os.close(descriptor)


def start(ledger, key, out_name, now=None):
    """Write the start BEFORE the first note is sent. Refuses (ValueError) a second start of the same run."""
    reason = refusal(ledger, key)
    if reason:
        raise ValueError(reason)
    _append(ledger, {"event": "start", **key, "out": out_name,
                     "started_utc": (now or datetime.now(timezone.utc)).strftime("%Y-%m-%dT%H:%M:%SZ")})


def reset(ledger, key, by, reason, now=None):
    """Ben's decision to allow one more start of a held-back run. Needs a name and a reason; written, never inferred."""
    if not by or not reason:
        raise ValueError("a reset needs the name of who decided it and why")
    _append(ledger, {"event": "reset", **key, "by": by, "reason": reason,
                     "reset_utc": (now or datetime.now(timezone.utc)).strftime("%Y-%m-%dT%H:%M:%SZ")})


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)
    show = sub.add_parser("show", help="print the ledger's lines (no document text is ever in it)")
    show.add_argument("--freeze", type=Path, required=True)
    undo = sub.add_parser("reset", help="BEN ONLY: allow one more start of one held-back run")
    undo.add_argument("--freeze", type=Path, required=True)
    undo.add_argument("--split", choices=("development", "holdout"), default="holdout")
    undo.add_argument("--code", choices=("candidate", "baseline"), required=True)
    undo.add_argument("--run", type=int, choices=(1, 2, 3), required=True)
    undo.add_argument("--by", required=True, help="the name of the person who decided this (Ben)")
    undo.add_argument("--reason", required=True)
    args = parser.parse_args(argv)
    ledger = path_for(args.freeze)
    if args.command == "show":
        for entry in entries(ledger):
            print(json.dumps(entry, sort_keys=True))
        return 0
    key = {"freeze_sha256": common.file_sha(args.freeze), "split": args.split, "code": args.code, "run": args.run}
    reset(ledger, key, args.by, args.reason)
    print("reset recorded: one more start of this run is allowed")
    return 0


if __name__ == "__main__":
    sys.exit(main())
