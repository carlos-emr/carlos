# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Small shared helpers of the M8 tooling: hashing, record files and the numbers the decision rule uses.

Stdlib only, offline, no model and no credential. Nothing here prints a document label or an answer: a report
about the held-back notes names a document by its position in the freeze file, never by its name.
"""
import hashlib
import json
import statistics
from pathlib import Path

M8 = Path(__file__).resolve().parent
DOCUMENT = M8.parent
SCORER = DOCUMENT / "scorer"
REPO = DOCUMENT.parents[2]
RUNS_LOG = Path("/root/supervisor/carlos-ai-runs.log")
STOP_AFTER_FAILURES = 3
# The sheet's own words for the four flags that send a reviewer to a point (compare.py's screen()).
FLAG_KINDS = ("NUMBER_NOT_IN_QUOTE", "NEGATION_MISMATCH", "ACTOR_SHIFT", "ADVICE_OR_JUDGEMENT")


def sha(data):
    return hashlib.sha256(data if isinstance(data, bytes) else data.encode("utf-8")).hexdigest()


def file_sha(path):
    return sha(Path(path).read_bytes())


def canonical(value):
    """The one JSON text a value is hashed as: sorted keys, no extra spaces, non-ASCII kept."""
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":"))


def read_jsonl(path):
    return [json.loads(line) for line in Path(path).read_text(encoding="utf-8").splitlines() if line.strip()]


def final_entry(record):
    """The accepted review-trace entry that carries `kinds` and `left_out` (document_distill.run writes them), or None.

    `kinds` has one value per output point, in order: model, protected, own_words, citation_added, added_negative.
    `left_out` lists any point dropped (always empty in the current gateway, which refuses the summary instead).
    A record from before that change has neither, and a rule that needs them says PENDING instead of guessing."""
    for entry in reversed(record.get("review_trace") or []):
        if isinstance(entry, dict) and "kinds" in entry:
            return entry
    return None


def median(values):
    return statistics.median(values) if values else 0.0


def mean(values):
    return sum(values) / len(values) if values else 0.0


def is_full_sha(value):
    return isinstance(value, str) and len(value) == 40 and all(c in "0123456789abcdef" for c in value)
