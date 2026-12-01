#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""M5: which CRITICAL key facts are still lost, of what kind, and would a narrower add-back find them with fewer words?

Offline, on RECORDED development answers; no model, no network. The key facts are model-drafted from the source notes and
NOT confirmed by a person (a tuning signal, never a verdict); "critical" is the drafting model's flag. Development
records only: a holdout record is refused.

For each answered record it replays, on the recorded points, several add-backs (code from CARLOS_DRAFT_TOOLS, a worktree's
`tools/ai-clinical-summary-draft` that has `section_sentences.py`, #6451):

  recorded    the points as recorded
  generic     #6451's step: every sentence matching its "clinician acts on" pattern that no single point carries
  specific    only sentences about a medicine or dose, an allergy, or a follow-up / plan / referral / safety-net
  specific-A  the allergy and medicine/dose part alone     specific-F  the follow-up part alone

Every variant chooses from the source note and the model's points only: the facts are used to SCORE, never to choose, and a
test pins that the output is the same without the facts file. Then, for the critical facts a variant still loses, a reading aid
(a heuristic, not a verdict):

  kind     allergy > red flag / safety instruction > medicine or dose > follow-up / plan / referral > diagnosis > other
  cited    whether the model's own points cite the passage the fact's source line is in (or the host copied it whole)
  status   by the best point, over the fact's statement and its source line (the matcher takes either):
           dropped (no point shares 40 % of the content words), compressed (40 to 60 %: a detail was left out), near (60 %
           or more and nothing conflicts: carried in substance, only below the matcher's 75 % rule, so mostly a matcher
           artifact: "managed with" for "is taking") or distorted (60 % or more but a negation one side lacks, or none of
           the fact's numbers in the point; extra numbers beside the fact's are not a conflict)

Usage: CARLOS_DRAFT_TOOLS=<worktree>/tools/ai-clinical-summary-draft critical_residual.py FACTS.jsonl --group NAME RUN... \
       [--group NAME RUN...] [--json OUT.json]
"""
import json
import os
import re
import sys
from collections import Counter, defaultdict
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(Path(os.environ.get("CARLOS_DRAFT_TOOLS") or HERE.parents[2] / "ai-clinical-summary-draft")))
sys.path.insert(0, str(HERE))

NUMBER = re.compile(r"\d+(?:[.,]\d+)?")
ALLERGY = re.compile(r"allerg\w*|\bnkda\b|\bnka\b|anaphyla\w*|intoleran\w*", re.I)
RED_FLAG = re.compile(r"urgent\w*|safety[- ]?net\w*|return if|\bseek\b|emergency|red flag|worsen\w*|deteriorat\w*|"
                      r"call (?:999|911|an ambulance)", re.I)
DOSE = re.compile(r"\b\d+(?:\.\d+)?\s?(?:mg|mcg|µg|g|ml|units?|iu|tablets?|puffs?)\b", re.I)
MEDICINE = re.compile(r"medications?|\bdoses?\b|dosed|prescri\w*|\bdaily\b|twice|\bbd\b|\bbid\b|\btds\b|\bqid\b|\bprn\b|"
                      r"nocte|\bmane\b|start\w*|commence\w*|cease\w*|stop\w*|restart\w*|continue\w*", re.I)
FOLLOW_UP = re.compile(r"follow[- ]?up|review(?:ed)?\b|refer\w*|appointment|return\w*|clinic|surgery|operation|procedure|"
                       r"admit\w*|discharge\w*|plan(?:ned)?\b|anticipat\w*|expect\w*|will be|to be|must|should|needs? to",
                       re.I)
SPECIFIC_ALLERGY_MEDICINE = re.compile(ALLERGY.pattern + "|" + DOSE.pattern + "|" + MEDICINE.pattern, re.I)
SPECIFIC_FOLLOW_UP = re.compile(FOLLOW_UP.pattern + "|" + RED_FLAG.pattern, re.I)
SPECIFIC = re.compile(SPECIFIC_ALLERGY_MEDICINE.pattern + "|" + SPECIFIC_FOLLOW_UP.pattern, re.I)
KINDS = ("allergy", "red flag or safety instruction", "medicine or dose", "follow-up, plan or referral", "diagnosis", "other")


def numbers_of(text):
    return {n.replace(",", ".") for n in NUMBER.findall(text)}


def kind_of(fact):
    """A reading aid: what sort of fact this is."""
    text = fact["statement"] + " " + fact["source_evidence"]
    if fact["category"] == "allergy" or ALLERGY.search(text):
        return KINDS[0]
    if RED_FLAG.search(text):
        return KINDS[1]
    if fact["category"] == "medication" or DOSE.search(text) or MEDICINE.search(text):
        return KINDS[2]
    if fact["category"] == "plan" or FOLLOW_UP.search(text):
        return KINDS[3]
    if fact["category"] == "diagnosis":
        return KINDS[4]
    return KINDS[5]


def status_of(fact, points, stems, negation):
    """near, distorted, compressed or dropped, by the best-overlapping point (see the module text). The overlap is the
    larger of the fact's statement and its source line, as the matcher takes either."""
    source_numbers = numbers_of(fact["source_evidence"]) | numbers_of(fact["statement"])
    best, best_point, best_negated = 0.0, None, False
    for text in (fact["statement"], fact["source_evidence"]):
        need = stems(text)
        if not need:
            continue
        for point in points:
            ratio = len(need & stems(point)) / len(need)
            if ratio > best:
                best, best_point, best_negated = ratio, point, bool(negation.search(text))
    if best_point is None or best < 0.4:
        return "dropped"
    # A point may carry other numbers beside the fact's (a Hb value next to a dose), so extra numbers are NOT a conflict.
    # A conflict is a negation one side lacks, or a point that shares the words but none of the fact's numbers.
    conflict = bool(negation.search(best_point)) != best_negated or (
        bool(source_numbers) and not (source_numbers & numbers_of(best_point)))
    if best >= 0.6:
        return "distorted" if conflict else "near"
    return "compressed"


def cited_refs(record, context):
    by_text = {text: ref for ref, text in context["passages"].items()}
    return {by_text[e] for p in record["output"]["points"] for e in p["evidence"] if e in by_text}


def passage_of(fact, context):
    """The passage ref the fact's source line is in (exact line), else None."""
    line = fact["source_evidence"].strip()
    for ref, text in context["passages"].items():
        if line and line in text:
            return ref
    return None


def run(facts_path, groups, load=None):
    import document_distill as distill  # noqa: PLC0415
    import document_summary as document  # noqa: PLC0415
    import openrouter_agent as agent  # noqa: PLC0415
    import pertinent_negatives as negatives  # noqa: PLC0415
    import section_sentences  # noqa: PLC0415
    from fact_recall import score  # noqa: PLC0415

    facts_by_label = {}
    for line in Path(facts_path).read_text(encoding="utf-8").splitlines():
        if line.strip():
            record = json.loads(line)
            if record.get("ok"):
                facts_by_label[record["label"]] = record["facts"]
    notes, _ = agent.committed_notes()
    variants = {"recorded": None, "generic": section_sentences.CRITICAL, "specific": SPECIFIC,
                "specific-A": SPECIFIC_ALLERGY_MEDICINE, "specific-F": SPECIFIC_FOLLOW_UP}
    report = {}
    for group, paths in groups.items():
        stats = {name: dict(found=0, crit=0, words=0, valid=0, answered=0, added_points=0) for name in variants}
        total = dict(all=0, crit=0)
        lost = {name: [] for name in variants}
        for path in paths:
            for line in Path(path).read_text(encoding="utf-8").splitlines():
                if not line.strip():
                    continue
                record = json.loads(line)
                if record.get("split") == "holdout":
                    sys.exit("development records only")
                if not record["accepted"] or record["label"] not in facts_by_label:
                    continue
                facts = facts_by_label[record["label"]]
                total["all"] += len(facts)
                critical = {f["n"] for f in facts if f["critical"]}
                total["crit"] += len(critical)
                body = [b for f, _, b in notes if f == record["fixture"]][record["note_index"]]
                context = distill.source_context(body)
                protected = distill.protected_ids(context)
                cited = cited_refs(record, context)
                by_text = {text: ref for ref, text in context["passages"].items()}
                draft = {"points": [{"text": p["text"], "evidence_ids": [by_text[e] for e in p["evidence"]]}
                                    for p in record["output"]["points"]]}
                for name, pattern in variants.items():
                    changed = draft if pattern is None else section_sentences.add(
                        draft, context, protected, headings=None, critical=pattern)[0]
                    result = document.resolve_references(
                        {"overview": changed["points"][0]["text"], "points": changed["points"]}, context["passages"])
                    try:
                        document.validate_output(result, body)
                        valid = 1
                    except Exception:  # noqa: BLE001 - counted
                        valid = 0
                    strict, _ = score(facts, {"output": result})
                    row = stats[name]
                    row["answered"] += 1
                    row["valid"] += valid
                    row["found"] += len(strict)
                    row["crit"] += len(critical & set(strict))
                    row["words"] += sum(len(p["text"].split()) for p in changed["points"])
                    row["added_points"] += len(changed["points"]) - len(draft["points"])
                    texts = [p["text"] for p in changed["points"]]
                    for fact in facts:
                        if fact["n"] in critical and fact["n"] not in strict:
                            ref = passage_of(fact, context)
                            lost[name].append({
                                "label": record["label"], "n": fact["n"], "kind": kind_of(fact),
                                "cited": "host-copied" if ref in protected else ("yes" if ref in cited else
                                                                                  ("no" if ref else "unknown")),
                                "status": status_of(fact, texts, negatives.stems, negatives.NEGATION),
                                "category": fact["category"]})
        report[group] = {"total": total, "variants": stats, "lost": lost, "files": [Path(p).name for p in paths]}
    return report


def summarize(report):
    """Plain counts: per group and variant, critical found, all found, words, and the lost facts by kind and status."""
    out = {}
    for group, data in report.items():
        base = data["variants"]["recorded"]
        rows = {}
        for name, row in data["variants"].items():
            gained = row["crit"] - base["crit"]
            added = row["words"] - base["words"]
            rows[name] = {
                "critical_found": round(100 * row["crit"] / max(data["total"]["crit"], 1), 1),
                "all_found": round(100 * row["found"] / max(data["total"]["all"], 1), 1),
                "words_added_pct": round(100 * added / max(base["words"], 1), 1), "words_added": added,
                "added_points": row["added_points"], "critical_gained": gained,
                "critical_gained_per_100_words": round(100 * gained / added, 2) if added else None,
                "valid": f"{row['valid']}/{row['answered']}"}
        residual = {}
        for name, lost in data["lost"].items():
            counts = Counter((f["kind"], f["status"], f["cited"]) for f in lost)
            by_kind = defaultdict(lambda: Counter())
            for (kind, status, cited), count in counts.items():
                by_kind[kind][status] += count
            residual[name] = {"lost": len(lost),
                              "by_kind_and_status": {k: dict(v) for k, v in by_kind.items()},
                              "by_cited": dict(Counter(f["cited"] for f in lost)),
                              "by_status": dict(Counter(f["status"] for f in lost)),
                              "distinct_facts": len({(f["label"], f["n"]) for f in lost})}
        out[group] = {"critical_total": data["total"]["crit"], "all_total": data["total"]["all"], "variants": rows,
                      "residual": residual, "files": data["files"]}
    return out


def main(argv=None):
    args = list(sys.argv[1:] if argv is None else argv)
    out = None
    if "--json" in args:
        i = args.index("--json")
        out = Path(args[i + 1])
        del args[i:i + 2]
    facts = args.pop(0)
    groups, current = {}, None
    while args:
        word = args.pop(0)
        if word == "--group":
            current = args.pop(0)
            groups[current] = []
        else:
            groups[current].append(word)
    report = run(facts, groups)
    summary = summarize(report)
    print(json.dumps(summary, indent=1, sort_keys=True))
    if out:
        out.write_text(json.dumps({"summary": summary, "lost": {g: d["lost"] for g, d in report.items()}},
                                  indent=1, sort_keys=True, ensure_ascii=False) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
