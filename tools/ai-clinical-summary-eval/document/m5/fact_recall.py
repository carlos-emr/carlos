#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""M5: how many of the key facts of a development note does a summary still carry? (a TUNING signal, not a verdict)

The facts are drafted by a strong model from the source notes only (m7/draft_facts.py) and are NOT confirmed by a
person: "model-drafted, tuning signal only, not confirmed". A fact is FOUND in a summary when one point (strict) or
the whole summary (loose) carries every number of the fact and at least 75 % of its content words (first five letters,
so "vomit" meets "vomiting"), by its statement or by its own source words; a negative fact also needs a negation in
the same point. Development records only: a holdout record is refused.

Usage: fact_recall.py FACTS.jsonl RUN1.jsonl [RUN2.jsonl ...] [--json OUT]
Prints, per run and as the mean of the runs: answered, facts found (all and critical, strict and loose), points, words.
"""
import json
import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parents[2] / "ai-clinical-summary-draft"))

from pertinent_negatives import NEGATION, stems  # noqa: E402

NUMBER = re.compile(r"\d+(?:[.,]\d+)?")
SHARE = 0.75


def numbers(text):
    return {n.replace(",", ".") for n in NUMBER.findall(text)}


def carries(point_text, fact, extra_numbers=()):
    """Whether one block of text carries the fact (by statement or by its own words)."""
    have_numbers = numbers(point_text)
    if fact["category"] == "negative" and not NEGATION.search(point_text):
        return False
    have = stems(point_text)
    for text in (fact["statement"], fact["source_evidence"]):
        need_numbers = numbers(text)
        if not need_numbers <= have_numbers:
            continue
        need = stems(text)
        if not need:
            if need_numbers:
                return True
            continue
        if len(need & have) / len(need) >= SHARE:
            return True
    return False


def score(facts, record):
    """(found_strict, found_loose, total) lists of fact numbers for one document's answer."""
    points = [p["text"] for p in record["output"]["points"]]
    whole = "\n".join(points)
    strict, loose = [], []
    for fact in facts:
        if any(carries(p, fact) for p in points):
            strict.append(fact["n"])
        if carries(whole, fact):
            loose.append(fact["n"])
    return strict, loose


def main():
    args = sys.argv[1:]
    out = None
    if "--json" in args:
        i = args.index("--json")
        out = Path(args[i + 1])
        del args[i:i + 2]
    facts_by_label = {}
    for line in Path(args[0]).read_text(encoding="utf-8").splitlines():
        if line.strip():
            record = json.loads(line)
            if record.get("ok"):
                facts_by_label[record["label"]] = record["facts"]
    runs = []
    detail = {}
    for path in args[1:]:
        total = dict(documents=0, answered=0, refused=0, all=0, all_strict=0, all_loose=0, crit=0,
                     crit_strict=0, crit_loose=0, points=0, words=0)
        for line in Path(path).read_text(encoding="utf-8").splitlines():
            if not line.strip():
                continue
            record = json.loads(line)
            if record.get("split") == "holdout":
                sys.exit("development records only")
            total["documents"] += 1
            if not record["accepted"]:
                total["refused"] += 1
                continue
            facts = facts_by_label.get(record["label"])
            if facts is None:
                continue
            total["answered"] += 1
            strict, loose = score(facts, record)
            critical = {f["n"] for f in facts if f["critical"]}
            total["all"] += len(facts)
            total["all_strict"] += len(strict)
            total["all_loose"] += len(loose)
            total["crit"] += len(critical)
            total["crit_strict"] += len(critical & set(strict))
            total["crit_loose"] += len(critical & set(loose))
            total["points"] += len(record["output"]["points"])
            total["words"] += sum(len(p["text"].split()) for p in record["output"]["points"])
            detail.setdefault(path, {})[record["label"]] = {
                "lost_strict": [f["n"] for f in facts if f["n"] not in strict],
                "lost_critical_strict": sorted(critical - set(strict))}
        runs.append((path, total))
    for path, t in runs:
        print(f"{Path(path).name}: answered {t['answered']}/{t['documents']} | facts found strict {t['all_strict']}/{t['all']}"
              f" ({100 * t['all_strict'] / max(t['all'], 1):.1f} %), loose {100 * t['all_loose'] / max(t['all'], 1):.1f} %"
              f" | critical strict {t['crit_strict']}/{t['crit']} ({100 * t['crit_strict'] / max(t['crit'], 1):.1f} %),"
              f" loose {100 * t['crit_loose'] / max(t['crit'], 1):.1f} % | points {t['points']} words {t['words']}")
    if len(runs) > 1:
        def mean(key):
            return sum(t[key] for _, t in runs) / len(runs)

        print(f"MEAN of {len(runs)}: answered {mean('answered'):.2f}, all strict {mean('all_strict'):.1f}/{mean('all'):.1f},"
              f" critical strict {mean('crit_strict'):.1f}/{mean('crit'):.1f}, words {mean('words'):.0f}")
    if out:
        out.write_text(json.dumps(detail, ensure_ascii=False, indent=1), encoding="utf-8")


if __name__ == "__main__":
    main()
