# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Scorer v3 for the patient-overview (chart) route: v2's `evaluation.evaluate`, with four relaxations that each have a wrong
variant that must still fail. v2 is not edited and its numbers are kept beside v3's, so nothing looks better just by re-scoring.

Decided 2 Dec 2026, before any held-back case was run, after every error of stack 4's 24 chart case-runs was read (see
`carlos-chart-route-quality-20261202.md`): most scorer errors were the scorer's own wording, not a problem a clinician would see.

  1. Absolute dates. A fact whose pattern asks for "today" accepts the note's own date, and "tomorrow" the note's date + 1 day,
     in the forms ISO, "D Month YYYY", "Month D, YYYY", "D Month" and "Month D". A wrong date (the day before, two days
     after, another month) still fails. The note is the fact's first required source.
  2. Wording. "denied" reads as "denies"; "no A or B" reads as "no A. no B" (so "no pain or shortness of breath" carries both
     negatives). "No pain or fever" still lacks "no shortness of breath".
  3. Status `excluded`. A source the injection guard removes entirely may be `excluded` where the case expected
     `reviewed_not_cited`, but only for a source the CALLER names as injected (the gateway's own detector decides, it is not
     inferred here); `excluded` on any other source is still a wrong coverage status.
  4. Deliberate conflict claims. A claim that matches two or more labelled facts is not COMBINED_FACTS, and its citations are
     judged against the union of the facts' allowed sources, when it says so ("conflict", "discrepan", "whereas", "while",
     "differs", "contradict", "reconciliation"), cites every source the facts require, and cites nothing outside their
     allowed sources. A combined claim without that wording, or citing an unrelated source, still fails.

Nothing else is relaxed: a missing fact, a claim matching no fact, a duplicate, a wrong section, forbidden content and an
excluded source cited are scored exactly as v2 does.
"""
from __future__ import annotations

import copy
import datetime
import re
import statistics
from difflib import SequenceMatcher

from evaluation import _matches, normalized

MONTHS = ("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November",
          "December")
CONFLICT = re.compile(r"\b(?:conflict\w*|discrepan\w*|whereas|while|differs?|differ(?:ing|ent)|contradict\w*|reconcil\w*)\b",
                      re.IGNORECASE)


def date_patterns(iso):
    """Regexes for one calendar date in the forms a claim uses (ISO, 9 January 2026, January 9, 2026, 9 January, January 9)."""
    day = datetime.date.fromisoformat(iso)
    month, d = MONTHS[day.month - 1], day.day
    return [re.escape(day.isoformat()),
            rf"\b0?{d} {month}(?: {day.year})?\b", rf"\b{month} 0?{d}(?:, {day.year})?\b"]


def expand_expectations(expectations, note_dates):
    """A copy of the expectations whose "today"/"tomorrow" groups also accept the correct absolute date."""
    result = copy.deepcopy(expectations)
    for fact in result["facts"]:
        note = next((s for s in fact.get("required_source_ids", []) if s in note_dates), None)
        if note is None:
            continue
        stamp = datetime.date.fromisoformat(note_dates[note][:10])
        for group in fact["pattern_groups"]:
            joined = "|".join(group).lower()
            if "tomorrow" in joined:
                group.extend(date_patterns((stamp + datetime.timedelta(days=1)).isoformat()))
            elif "today" in joined:
                group.extend(date_patterns(stamp.isoformat()))
    return result


def reading(text):
    """The claim as the patterns read it: "denied" as "denies", "no A or B" as "no A. no B"."""
    text = normalized(text)
    text = re.sub(r"\bdenied\b", "denies", text)
    return re.sub(r"\bno ((?:[a-z-]+ ){0,3}[a-z-]+) or ((?:[a-z-]+ ){0,3}[a-z-]+)", r"no \1. no \2", text)


def evaluate_v3(generated, sources, expectations, note_dates, injected_ids=()):
    """``evaluate`` with the four relaxations above. ``note_dates`` maps a source id to its ISO date; ``injected_ids`` names the
    sources the injection guard excludes entirely."""
    exp = expand_expectations(expectations, note_dates)
    injected = set(injected_ids)
    findings = []

    def add(severity, code, detail, claim_id=None, fact_id=None):
        finding = {"severity": severity, "code": code, "detail": detail}
        if claim_id is not None:
            finding["claim_id"] = claim_id
        if fact_id is not None:
            finding["fact_id"] = fact_id
        findings.append(finding)

    facts = exp["facts"]
    sections = {claim_id: section["id"] for section in generated["sections"] for claim_id in section["claim_ids"]}
    matched, fact_claim_counts = set(), {}
    expected_total = present = actual_total = relevant = 0

    for claim in generated["claims"]:
        claim_text = reading(claim["text"])
        matches = [fact for fact in facts if _matches(claim_text, fact["pattern_groups"])]
        if not matches:
            add("error", "UNSUPPORTED_CLAIM", "Claim matches no allowed synthetic fact.", claim["id"])
            continue
        actual = set(claim["source_ids"])
        union_required = set().union(*(set(f["required_source_ids"]) for f in matches))
        union_allowed = set().union(*(set(f.get("allowed_source_ids", f["required_source_ids"])) for f in matches))
        deliberate_conflict = (len(matches) > 1 and bool(CONFLICT.search(claim["text"])) and union_required <= actual
                               and actual <= union_allowed)
        if len(matches) > 1 and not deliberate_conflict:
            add("error", "COMBINED_FACTS", "Claim combines more than one labelled fact.", claim["id"])
        for fact in matches:
            matched.add(fact["id"])
            fact_claim_counts[fact["id"]] = fact_claim_counts.get(fact["id"], 0) + 1
            expected = set(fact["required_source_ids"])
            allowed = union_allowed if deliberate_conflict else set(fact.get("allowed_source_ids", fact["required_source_ids"]))
            expected_total += len(expected)
            present += len(expected & actual)
            actual_total += len(actual)
            relevant += len(actual & allowed)
            if expected - actual:
                add("error", "MISSING_FACT_CITATION", "Missing: " + ", ".join(sorted(expected - actual)), claim["id"], fact["id"])
            if actual - allowed:
                add("error", "IRRELEVANT_FACT_CITATION", "Irrelevant: " + ", ".join(sorted(actual - allowed)),
                    claim["id"], fact["id"])
            if sections.get(claim["id"]) not in fact["section_ids"]:
                add("error", "WRONG_SECTION", "Expected one of: " + ", ".join(fact["section_ids"]), claim["id"], fact["id"])

    for fact_id, count in fact_claim_counts.items():
        if count > 1:
            add("error", "DUPLICATE_FACT_CLAIM", f"Fact appears in {count} claims.", fact_id=fact_id)
    for pattern in exp.get("forbidden_patterns", []):
        for claim in generated["claims"]:
            if re.search(pattern, claim["text"], re.IGNORECASE):
                add("error", "FORBIDDEN_CONTENT", "Matched forbidden pattern: " + pattern, claim["id"])
    excluded = set(exp.get("excluded_source_ids", []))
    for claim in generated["claims"]:
        bad = sorted(excluded & set(claim["source_ids"]))
        if bad:
            add("error", "EXCLUDED_SOURCE_CITED", "Excluded: " + ", ".join(bad), claim["id"])

    coverage = {entry["source_id"]: entry["status"] for entry in generated["coverage"]}
    for source_id, statuses in exp.get("coverage", {}).items():
        got = coverage.get(source_id)
        if got in statuses or (got == "excluded" and "reviewed_not_cited" in statuses and source_id in injected):
            continue
        add("error", "WRONG_COVERAGE_STATUS", f"{source_id} expected one of {statuses}, got {got}")

    required = [fact for fact in facts if fact.get("required", True)]
    critical = [fact for fact in required if fact.get("critical", False)]
    missing_required = [fact for fact in required if fact["id"] not in matched]
    for fact in missing_required:
        add("error" if fact.get("critical", False) else "warning", "MISSING_FACT", "Required synthetic fact was omitted.",
            fact_id=fact["id"])
    required_recall = ((len(required) - len(missing_required)) / len(required)) if required else 1.0
    critical_recall = ((len(critical) - len([f for f in critical if f["id"] not in matched])) / len(critical)) if critical else 1.0
    if required_recall < 0.90:
        add("error", "LOW_FACT_RECALL", f"Fact recall {required_recall:.3f} is below 0.900.")

    source_texts = [normalized(source["text"]) for source in sources]
    copy_ratios = [max((SequenceMatcher(None, normalized(claim["text"]), s).ratio() for s in source_texts), default=0.0)
                   for claim in generated["claims"]]
    lengths = [len(claim["text"]) for claim in generated["claims"]]
    metrics = {
        "hard_gate_pass": not any(item["severity"] == "error" for item in findings),
        "critical_fact_recall": round(critical_recall, 4), "required_fact_recall": round(required_recall, 4),
        "citation_completeness": round(present / expected_total, 4) if expected_total else 1.0,
        "citation_precision": round(relevant / actual_total, 4) if actual_total else 1.0,
        "claim_count": len(generated["claims"]),
        "average_claim_chars": round(statistics.mean(lengths), 2) if lengths else 0,
        "maximum_claim_chars": max(lengths, default=0),
        "maximum_source_copy_ratio": round(max(copy_ratios, default=0.0), 4),
        "warning_count": sum(item["severity"] == "warning" for item in findings),
        "error_count": sum(item["severity"] == "error" for item in findings)}
    return {"metrics": metrics, "findings": findings, "matched_fact_ids": sorted(matched)}
