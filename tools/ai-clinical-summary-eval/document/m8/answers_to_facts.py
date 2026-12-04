#!/usr/bin/env python3
"""M7: the facts page's answers -> the key-facts file the M8 sheet and scorer read (agent 4, 2 Dec 2026). MODEL-FREE.

The page (a claude.ai artifact) lists the drafted key facts of the 11 held-back notes: per fact an id `<note>-<n>`, the statement,
a star when critical, and the note's own quote. The clinician answers each with Keep, Fix (and writes the new statement) or Drop, and
may add facts the draft missed per note. The answers are the page database's collections `verdicts` (doc id = fact id: {verdict,
fix, at}) and `added` (doc id = `<note>-add`: {note, text}), saved as one JSON file per document by `ArtifactData ... out_dir`.

  answers_to_facts.py --page-html PAGE.html --answers DIR --freeze FREEZE-v2.json --out FACTS.json [--allow-pending]

Output FACTS.json: {label: [{id, critical, statement, source, quote?, pattern_groups}]}: exactly the shape `review_sheet.py --facts`
reads (`id` and `pattern_groups`; the sheet only NAMES a fact as a candidate from its patterns, a person confirms it). Next to it
FACTS.summary.json (counts and the sha256 of the answers and of the output, never any text). `pattern_groups` are derived
mechanically: each number of the final statement is a group by itself, then up to three of the longest content words (from the note's
own quote for a kept fact, else from the statement), each as a group holding its first six letters (a substring match, so
"administered" and "administration" meet). No model.

Keep: the drafted statement and its quote. Fix: the clinician's text replaces the statement (the old quote is dropped: it described
the old wording). Drop: not a required fact. No answer: PENDING; the run refuses unless --allow-pending (a pending fact is never
treated as kept). Added: one fact per non-empty line (a leading "★", or "*" against the text, makes it critical; a list bullet "* ", "- " or
"• " does not, and is removed).

NOTHING here prints a fact, a statement, a quote or a document label: stdout has counts only, per note by position."""
import argparse
import hashlib
import json
import re
import sys
from pathlib import Path

STOP = frozenset("""about above after again also another because before being between could during every first following from have
having into later other since still such than that their them then there these they this those through under until upon were what when
where which while with without would your patient patients noted note stated states given history reported report recorded""".split())
WORD = re.compile(r"[A-Za-z][A-Za-z'\-]+")
NUMBER = re.compile(r"\d+(?:\.\d+)?")
BULLET = re.compile(r"^[*\-•]\s+")
MAX_WORDS, MAX_NUMBERS = 3, 3


def sha(data):
    return hashlib.sha256(data if isinstance(data, bytes) else data.encode("utf-8")).hexdigest()


def fact_id(note, n):
    """The page's own id for a fact (its `factId`)."""
    return re.sub(r"[^A-Za-z0-9_-]", "_", f"{note}-{n}")


def pattern_groups(statement, quote=None):
    """Numbers come from the statement; the words come from the note's own quote when there is one (a summary copies the note's
    words more often than a drafter's), else from the statement."""
    numbers = []
    for found in NUMBER.findall(statement):
        if found not in numbers:
            numbers.append(found)
    words = []
    for word in WORD.findall((quote or statement).lower()):
        word = word.strip("'-")
        if len(word) >= 5 and word not in STOP and word not in words:
            words.append(word)
    best = sorted(words, key=lambda w: (-len(w), words.index(w)))[:MAX_WORDS]
    best.sort(key=words.index)
    return [[n] for n in numbers[:MAX_NUMBERS]] + [[w[:6]] for w in best]


def page_facts(html_path):
    text = Path(html_path).read_text(encoding="utf-8", errors="replace")
    found = re.search(r'<script id="facts" type="application/json">(.*?)</script>', text, re.S)
    if not found:
        raise ValueError("the page has no facts block")
    facts = json.loads(found.group(1))
    if not isinstance(facts, list) or not all("note" in n and "facts" in n for n in facts):
        raise ValueError("the facts block is not the page's {note, facts} list")
    return facts


def read_docs(folder):
    docs = {}
    root = Path(folder)
    if root.is_dir():
        for path in sorted(root.glob("*.json")):
            docs[path.stem] = json.loads(path.read_text(encoding="utf-8"))
    return docs


def labels_of(freeze):
    return [entry["label"] for entry in freeze["documents"]["holdout"]]


def label_for(note, labels):
    digits = re.sub(r"\D", "", str(note))
    hits = [label for label in labels if re.sub(r"\D", "", label) == digits and digits]
    if len(hits) != 1:
        raise ValueError(f"a page note does not name exactly one held-back document ({len(hits)})")
    return hits[0]


def convert(notes, verdicts, added, labels, allow_pending=False):
    """``(facts, summary)``. ValueError for anything that would make the file wrong."""
    out, summary, pending_total = {}, [], 0
    known_ids = {fact_id(n["note"], f["n"]) for n in notes for f in n["facts"]}
    stray = sorted(set(verdicts) - known_ids)
    if stray:
        raise ValueError(f"{len(stray)} answer(s) name no fact of the page")
    for position, note in enumerate(notes, 1):
        label = label_for(note["note"], labels)
        if label in out:
            raise ValueError("two page notes name the same document")
        entries, count = [], {"keep": 0, "fix": 0, "drop": 0, "pending": 0, "added": 0}
        for fact in note["facts"]:
            answer = verdicts.get(fact_id(note["note"], fact["n"])) or {}
            verdict = (answer.get("verdict") or "").strip()
            if verdict not in ("keep", "fix", "drop", ""):
                raise ValueError(f"an answer is not keep, fix or drop (note {position})")
            if not verdict:
                count["pending"] += 1
                continue
            if verdict == "drop":
                count["drop"] += 1
                continue
            if verdict == "fix":
                statement = " ".join((answer.get("fix") or "").split())
                if not statement:
                    raise ValueError(f"a Fix answer has no new statement (note {position}, fact {fact['n']})")
                entry = {"id": f"f{fact['n']}", "critical": bool(fact.get("star")), "statement": statement, "source": "fixed"}
            else:
                entry = {"id": f"f{fact['n']}", "critical": bool(fact.get("star")), "statement": fact["fact"], "source": "page"}
                if fact.get("quote"):
                    entry["quote"] = fact["quote"]
            entry["pattern_groups"] = pattern_groups(entry["statement"], entry.get("quote"))
            entries.append(entry)
            count[verdict] += 1
        extra = added.get(fact_id(note["note"], "add")) or {}
        number = 0
        for line in (extra.get("text") or "").splitlines():
            line = line.strip()
            # A list bullet ("* ", "- ", "• ", as a clinician types a list) is not a star: only "★", or "*" written against the
            # text ("*Penicillin allergy"), makes the fact critical (#6450 review F3).
            line = BULLET.sub("", line)
            critical = (line[:1] == "★" or (line[:1] == "*" and line[1:2].strip() != "")) and len(line) > 1
            line = " ".join(line.lstrip("★* ").split())
            if not line:
                continue
            number += 1
            entries.append({"id": f"a{number}", "critical": critical, "statement": line, "source": "added",
                            "pattern_groups": pattern_groups(line)})
            count["added"] += 1
        ids = [e["id"] for e in entries]
        if len(ids) != len(set(ids)):
            raise ValueError("duplicate fact ids")
        out[label] = entries
        pending_total += count["pending"]
        count["no_patterns"] = sum(1 for e in entries if not e["pattern_groups"])
        count["critical_kept"] = sum(1 for e in entries if e["critical"])
        summary.append(dict(count, note_position=position, facts_on_page=len(note["facts"])))
    unknown_added = sorted(set(added) - {fact_id(n["note"], "add") for n in notes})
    if unknown_added:
        raise ValueError(f"{len(unknown_added)} added entr(ies) name no note of the page")
    if pending_total and not allow_pending:
        raise ValueError(f"{pending_total} fact(s) have no answer yet (pass --allow-pending to write a partial file)")
    return out, summary


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--page-html", type=Path, required=True)
    parser.add_argument("--answers", type=Path, required=True, help="a folder with verdicts/*.json and added/*.json")
    parser.add_argument("--freeze", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--allow-pending", action="store_true")
    args = parser.parse_args(argv)
    if args.out.exists():
        sys.exit("the facts file exists: it is never overwritten (move it aside)")
    try:
        freeze = json.loads(args.freeze.read_text(encoding="utf-8"))
        notes = page_facts(args.page_html)
        verdicts, added = read_docs(args.answers / "verdicts"), read_docs(args.answers / "added")
        facts, summary = convert(notes, verdicts, added, labels_of(freeze), args.allow_pending)
    except (ValueError, KeyError, json.JSONDecodeError) as refused:
        print(f"REFUSED: {refused}")
        return 2
    body = json.dumps(facts, ensure_ascii=False, indent=1, sort_keys=True) + "\n"
    args.out.write_text(body, encoding="utf-8")
    args.out.chmod(0o600)
    totals = {k: sum(s[k] for s in summary) for k in ("facts_on_page", "keep", "fix", "drop", "pending", "added", "no_patterns", "critical_kept")}
    sidecar = {"notes": summary, "totals": totals, "answers_sha256": sha(json.dumps(
        {"verdicts": verdicts, "added": added}, sort_keys=True)), "facts_sha256": sha(body),
        "statement": "clinical validity: not established; no fact text in this file"}
    args.out.with_suffix(".summary.json").write_text(json.dumps(sidecar, indent=1, sort_keys=True) + "\n", encoding="utf-8")
    print(json.dumps({"written": args.out.name, "notes": len(summary), "totals": totals}, sort_keys=True))
    return 0


if __name__ == "__main__":
    sys.exit(main())
