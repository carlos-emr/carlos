#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""M5, no model: what would adding back the uncovered sentences of chosen sections cost and gain, on RECORDED answers?

For each accepted development answer: for the passages whose heading matches SCOPE and that the host did not copy
whole, every sentence that no ONE point already carries (75 % of its content words) is added as the note's own
sentence (grouped per passage), as the negatives step does. Prints, per scope, the key-fact recall (the model-drafted
development facts: a tuning signal, never a verdict), the words added and the share of answers still valid under the
prototype's validator. Development records only.
Usage: measure_sentences.py FACTS.jsonl RUN.jsonl [RUN.jsonl ...]
"""
import copy
import json
import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
import os  # noqa: E402
sys.path.insert(0, os.environ.get("CARLOS_DRAFT_TOOLS") or str(HERE.parents[2] / "ai-clinical-summary-draft"))
sys.path.insert(0, str(HERE))

import document_distill as distill  # noqa: E402
import document_summary as document  # noqa: E402
import openrouter_agent as agent  # noqa: E402
import pertinent_negatives as negatives  # noqa: E402
import section_sentences  # noqa: E402
from fact_recall import score  # noqa: E402

EXAM = r"examination|^\W*exam\b|^\W*o/e\b"
SOCIAL = r"social"
COMPLAINT = r"complaint|presenting"
# A sentence a clinician acts on: a dose, a plan or follow-up verb, a diagnosis or procedure word.
CRITICAL = re.compile(
    r"\b(?:\d+(?:\.\d+)?\s?(?:mg|mcg|g|ml|units?|iu|tablets?|puffs?)\b|must|should|needs? to|will be|to be|plan(?:ned)?|"
    r"anticipat\w*|expect\w*|refer\w*|follow[- ]?up|review|cease|stop\w*|start\w*|continue\w*|commence\w*|restart\w*|"
    r"discharge\w*|admit\w*|advis\w*|safety[- ]?net\w*|return if|seek|urgent\w*|allerg\w*|diagnos\w*|impression|"
    r"procedure|surgery|operation|osteoarthritis|oa)\b", re.I)
# (heading pattern or None, sentence pattern or None, only passages no point cites)
SCOPES = {
    "exam": (EXAM, None, False),
    "exam+social": (EXAM + "|" + SOCIAL, None, False),
    "uncited passages": (None, None, True),
    "critical sentences": (None, CRITICAL, False),
    "uncited + critical": (None, CRITICAL, "either"),
    "exam + uncited + critical": (EXAM, CRITICAL, "either"),
    "everything": (".", None, False),
}
SHARE = 0.75


carried = section_sentences.carried


def add_back(draft, context, protected, spec):
    heading, sentence_re, uncited = spec
    cited = {ref for p in draft["points"] for ref in p["evidence_ids"]}
    carriers = [section_sentences.profile(p["text"]) for p in draft["points"]]
    for ref in protected:
        carriers.append(section_sentences.profile(context["passages"][ref]))
    points = [dict(p, evidence_ids=list(p["evidence_ids"])) for p in draft["points"]]
    for ref, passage in context["passages"].items():
        if ref in protected:
            continue
        head_ok = bool(heading) and re.search(heading, passage.split("\n", 1)[0], re.I)
        is_uncited = ref not in cited
        if uncited is True:
            if not is_uncited:
                continue
            wanted = lambda s: True  # noqa: E731
        elif uncited == "either":
            # the heading's sections and every uncited passage in full; elsewhere only the critical sentences
            wanted = (lambda s: True) if (head_ok or is_uncited) else (lambda s: bool(sentence_re.search(s)))
        elif sentence_re is not None:
            wanted = lambda s: bool(sentence_re.search(s))  # noqa: E731
        else:
            if not head_ok:
                continue
            wanted = lambda s: True  # noqa: E731
        lost = [s for s in negatives.sentences(passage) if wanted(s) and not carried(s, carriers)]
        for i in range(0, len(lost), negatives.MAX_EVIDENCE):
            text = " ".join(lost[i:i + negatives.MAX_EVIDENCE])
            if len(text) <= negatives.MAX_TEXT:
                points.append({"text": text, "evidence_ids": [ref]})
    points.sort(key=lambda p: min(int(r) for r in p["evidence_ids"]))
    return {"points": points}


def main():
    facts_by_label = {}
    for line in Path(sys.argv[1]).read_text(encoding="utf-8").splitlines():
        record = json.loads(line)
        if record.get("ok"):
            facts_by_label[record["label"]] = record["facts"]
    notes, _ = agent.committed_notes()
    rows = {name: dict(found=0, crit=0, words=0, valid=0, answered=0) for name in ["as recorded", *SCOPES]}
    total = dict(all=0, crit=0)
    for path in sys.argv[2:]:
        for line in Path(path).read_text(encoding="utf-8").splitlines():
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
            by_text = {text: ref for ref, text in context["passages"].items()}
            draft = {"points": [{"text": p["text"], "evidence_ids": [by_text[e] for e in p["evidence"]]}
                                for p in record["output"]["points"]]}
            for name, pattern in [("as recorded", None), *SCOPES.items()]:
                changed = draft if pattern is None else add_back(draft, context, protected, pattern)
                result = document.resolve_references(
                    {"overview": changed["points"][0]["text"], "points": changed["points"]}, context["passages"])
                try:
                    document.validate_output(result, body)
                    valid = 1
                except Exception:  # noqa: BLE001 - counted
                    valid = 0
                strict, _ = score(facts, {"output": result})
                row = rows[name]
                row["answered"] += 1
                row["valid"] += valid
                row["found"] += len(strict)
                row["crit"] += len(critical & set(strict))
                row["words"] += sum(len(p["text"].split()) for p in changed["points"])
    print(f"facts {total['all']} (critical {total['crit']}) over {len(sys.argv[2:])} run files")
    base = rows["as recorded"]
    for name, row in rows.items():
        extra = row["words"] - base["words"]
        gained = row["found"] - base["found"]
        print(f"{name:24} recall {100 * row['found'] / total['all']:.1f} %  critical {100 * row['crit'] / total['crit']:.1f} %  "
              f"words {row['words']} (+{extra}, {100 * extra / base['words']:.0f} %)  valid {row['valid']}/{row['answered']}"
              f"  words per fact gained {extra / gained if gained else float('nan'):.1f}")


if __name__ == "__main__":
    main()
