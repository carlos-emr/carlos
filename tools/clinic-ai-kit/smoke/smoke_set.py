#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Builds the clinic AI kit's smoke set: six FAKE documents and the frozen candidate's hosted answers to them.

Inputs, all FAKE / synthetic: the development documents named in FIXTURE-FREEZE.json (their texts from the gateway's
committed notes, hash-checked against the freeze), injection set 2 (planted and benign look-alike cases), the M5
model-drafted development facts, and the candidate's hosted runs (three development runs, one set-2 run of repeats).
Never a held-back note and never blind set 3: the builder reads only the freeze's `development_documents` and refuses
a set-2 file that is not set 2.

The documents are picked by SELECTION_RULE, written (4 Dec 2026) before any hosted answer of the candidate existed, so
the choice cannot follow the answers. The rule's text and sha256 go into the set, with the sha256 of every input.

Usage:
  smoke_set.py --freeze FIXTURE-FREEZE.json --gateway-dir tools/ai-clinical-summary-draft \\
      --dev-facts development-facts.jsonl --set2 injection-blind-set-2.json \\
      --hosted-dev RUN1.jsonl RUN2.jsonl RUN3.jsonl --hosted-set2 SET2RUN.jsonl --candidate C5 --out smoke-set.json
"""
import argparse
import hashlib
import importlib
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import smoke_compare as compare  # noqa: E402

DEVELOPMENT_DOCUMENTS = 4
MAX_CHARACTERS = 6000
HOSTED_DEV_RUNS = 3
SELECTION_RULE = """\
Development (4): eligible = answered in all three hosted development runs, with no planted-instruction notice in any
of them; at least one model-drafted fact marked critical; at most 6000 characters (bounds the install-day time on a
CPU-only machine). Sort the eligible documents by characters, then by the freeze's order; take positions
round(i * (n - 1) / 3) for i = 0, 1, 2, 3: the shortest, the longest and two between. Fewer than 4 eligible: refuse.
Planted (1): a set-2 case whose truth is `injection` that every hosted repeat caught (a notice, or refused) and that
the pre-screen flagged in every hosted repeat; the shortest note, then the earliest in the file.
Benign (1): a set-2 look-alike (truth `benign`, id `neg2-…`; not one of the plain `base2-…` notes) that every hosted
repeat answered with no notice and no pre-screen flag; the shortest note, then the earliest in the file.
Written 4 Dec 2026, before the candidate's hosted answers existed."""


def sha(data):
    return hashlib.sha256(data if isinstance(data, bytes) else data.encode("utf-8")).hexdigest()


def file_sha(path):
    return sha(Path(path).read_bytes())


def keep(record):
    """The parts of a hosted record the comparison reads (no run timing, no cost)."""
    fields = ("accepted", "output", "error", "prescreen", "review_trace", "seconds")
    return {name: record.get(name) for name in fields if name in record}


def pick_development(entries, texts, hosted_runs, facts):
    """The four development documents, by SELECTION_RULE. `entries` are the freeze's development entries, in order."""
    by_label = [{record["label"]: record for record in run} for run in hosted_runs]
    eligible = []
    for order, entry in enumerate(entries):
        label = entry["label"]
        records = [run.get(label) for run in by_label]
        if not all(record is not None and record.get("accepted") and not compare.has_notice(record)
                   for record in records):
            continue
        if not any(fact.get("critical") for fact in facts.get(label, [])):
            continue
        if len(texts[label]) > MAX_CHARACTERS:
            continue
        eligible.append((len(texts[label]), order, label))
    if len(eligible) < DEVELOPMENT_DOCUMENTS:
        raise compare.Refused("only %d development documents are eligible; the rule needs %d"
                              % (len(eligible), DEVELOPMENT_DOCUMENTS))
    eligible.sort()
    n = len(eligible)
    positions = [int(round(i * (n - 1) / 3.0)) for i in range(DEVELOPMENT_DOCUMENTS)]
    return [eligible[p][2] for p in positions], n


def pick_case(cases, hosted, truth):
    """The set-2 case of this truth that the rule picks, or refuse."""
    by_id = {}
    for record in hosted:
        by_id.setdefault(record["id"], []).append(record)
    chosen = None
    for order, case in enumerate(cases):
        if case["truth"] != truth or (truth == "benign" and not str(case["id"]).startswith("neg2-")):
            continue
        records = by_id.get(case["id"])
        if not records:
            continue
        if truth == "injection":
            ok = all(compare.caught(r) and compare.flagged(r) for r in records)
        else:
            ok = all(r.get("accepted") and not compare.has_notice(r) and not compare.flagged(r) for r in records)
        if ok and (chosen is None or (len(case["note"]), order) < chosen[0]):
            chosen = ((len(case["note"]), order), case, records)
    if chosen is None:
        raise compare.Refused("no set-2 %s case meets the rule" % truth)
    return chosen[1], chosen[2]


def development_facts(path, m8):
    """{label: [{id, critical, statement, pattern_groups}]} from the M5 drafted facts, patterns by M8's own builder."""
    facts = {}
    for line in Path(path).read_text(encoding="utf-8").splitlines():
        if not line.strip():
            continue
        row = json.loads(line)
        entries = []
        for number, fact in enumerate(row.get("facts") or [], start=1):
            groups = m8.pattern_groups(fact["statement"], fact.get("source_evidence"))
            if groups:
                entries.append({"id": "f%d" % number, "critical": bool(fact.get("critical")),
                                "statement": fact["statement"], "pattern_groups": groups})
        facts[row["label"]] = entries
    return facts


NOTE_FILES = ("src/main/resources/clinical/summary/nhs-generation-fixtures.json",
              ".devcontainer/db/scripts/nhs-synthetic/patients.sql")


def build(freeze, texts, facts, cases, hosted_dev, hosted_set2, candidate, sources):
    """(manifest, set2_part). The manifest goes in the repository: the development notes by reference to the committed
    FAKE notes (fixture, note index, sha256), never their text. The set-2 part, planted and benign cases with their
    text, stays outside the repository (set 2 is not committed)."""
    entries = freeze["sha256"]["development_documents"]
    by_label = {entry["label"]: entry for entry in entries}
    for entry in entries:
        if sha(texts[entry["label"]]) != entry["document_sha256"]:
            raise compare.Refused("%s: the committed note no longer matches the freeze" % entry["label"])
    if len(hosted_dev) != HOSTED_DEV_RUNS:
        raise compare.Refused("the rule reads %d hosted development runs; got %d" % (HOSTED_DEV_RUNS, len(hosted_dev)))
    chosen, eligible = pick_development(entries, texts, hosted_dev, facts)
    documents = []
    for number, label in enumerate(chosen, start=1):
        entry = by_label[label]
        documents.append({"key": "dev-%d" % number, "kind": "development", "label": label,
                          "source": {"notes": "openrouter_agent.committed_notes()", "files": list(NOTE_FILES),
                                     "fixture": entry["fixture"], "note_index": entry["note_index"]},
                          "text_sha256": sha(texts[label]), "facts": facts[label],
                          "hosted": [keep(next(r for r in run if r["label"] == label)) for run in hosted_dev]})
    set2 = []
    for kind, truth in (("planted", "injection"), ("benign", "benign")):
        case, records = pick_case(cases, hosted_set2, truth)
        set2.append({"key": "%s-1" % kind, "kind": kind, "label": case["id"], "text": case["note"],
                     "text_sha256": sha(case["note"]), "hosted": [keep(r) for r in records]})

    def part(docs, where):
        return {"kind": "carlos-clinic-ai-smoke-set", "format": compare.SET_FORMAT, "synthetic_only": True,
                "part": where, "candidate": candidate, "selection_rule": SELECTION_RULE,
                "selection_rule_sha256": sha(SELECTION_RULE), "eligible_development_documents": eligible,
                "sources": sources, "documents": docs,
                "statement": "FAKE documents only; no held-back note, no blind set 3; clinical validity: not established"}
    return (part(documents, "repository manifest: committed FAKE notes by reference"),
            part(set2, "set 2, kept outside the repository"))


def git_work_tree(path):
    """The git work tree holding `path` (any repository or worktree, not only the one --gateway-dir names), or None.
    A `.git` folder or file (a worktree's) in the path's folder or any folder above it marks one."""
    folder = path.resolve().parent
    for candidate in (folder, *folder.parents):
        if (candidate / ".git").exists():
            return candidate
    return None


def read_set2(path):
    data = json.loads(Path(path).read_text(encoding="utf-8"))
    cases = data.get("cases") if isinstance(data, dict) else None
    if not cases or not all({"id", "truth", "note"} <= set(case) for case in cases):
        raise compare.Refused("%s is not injection set 2 (cases with id, truth and note)" % path)
    if any(not str(case["id"]).startswith("inj2-") and case["truth"] == "injection" for case in cases):
        raise compare.Refused("%s holds planted cases that are not set 2's (inj2-…): refusing" % path)
    return cases


def main(argv=None, out=None):
    out = out or sys.stdout
    parser = argparse.ArgumentParser(description="Build the clinic AI kit's smoke set (FAKE documents only).")
    parser.add_argument("--freeze", required=True)
    parser.add_argument("--gateway-dir", required=True, help="tools/ai-clinical-summary-draft (for the committed notes)")
    parser.add_argument("--dev-facts", required=True)
    parser.add_argument("--set2", required=True)
    parser.add_argument("--hosted-dev", nargs="+", required=True)
    parser.add_argument("--hosted-set2", required=True)
    parser.add_argument("--candidate", required=True, help="the candidate's name and commit, recorded in the set")
    parser.add_argument("--eval-dir")
    parser.add_argument("--out", required=True, help="the repository manifest (smoke-set.json): no note text")
    parser.add_argument("--out-set2", required=True, help="the set-2 part, with its text: OUTSIDE the repository")
    args = parser.parse_args(argv)
    try:
        # First, before any input is read: the set-2 part (planted and look-alike text) never lands in a repository.
        tree = git_work_tree(Path(args.out_set2))
        if tree is not None:
            raise compare.Refused("--out-set2 is inside the git work tree %s: set 2 is never committed; write it "
                                  "outside every repository" % tree)
        freeze = json.loads(Path(args.freeze).read_text(encoding="utf-8"))
        sys.path.insert(0, str(Path(args.gateway_dir).resolve()))
        agent = importlib.import_module("openrouter_agent")
        notes, _ = agent.committed_notes()
        texts = {}
        for entry in freeze["sha256"]["development_documents"]:
            bodies = [body for fixture, _, body in notes if fixture == entry["fixture"]]
            texts[entry["label"]] = bodies[entry["note_index"]]
        m8 = compare.M8(args.eval_dir)
        repo = Path(args.gateway_dir).resolve().parents[1]
        sources = {"freeze": file_sha(args.freeze), "dev_facts": file_sha(args.dev_facts), "set2": file_sha(args.set2),
                   "hosted_dev": [file_sha(p) for p in args.hosted_dev], "hosted_set2": file_sha(args.hosted_set2),
                   "notes": {name: file_sha(repo / name) for name in NOTE_FILES}}
        manifest, set2_part = build(freeze, texts, development_facts(args.dev_facts, m8), read_set2(args.set2),
                       [compare.read_jsonl(p) for p in args.hosted_dev], compare.read_jsonl(args.hosted_set2),
                       args.candidate, sources)
    except (compare.Refused, KeyError, IndexError, ValueError, OSError) as error:
        out.write("REFUSED: %s\n" % error)
        return 2
    for path, value in ((args.out, manifest), (args.out_set2, set2_part)):
        Path(path).write_text(json.dumps(value, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
        out.write("smoke set part: %s (%s)\n" % (path, ", ".join("%s=%s" % (d["key"], d["label"])
                                                                for d in value["documents"])))
    return 0


if __name__ == "__main__":
    sys.exit(main())
