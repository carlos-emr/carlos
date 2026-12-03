# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""The patient overview gets back the negatives and the follow-up the model's claims left out.

A clinician reads an overview for "no chest pain, no shortness of breath", "stable, without orthopnoea" and "repeat thyroid
function tests in six weeks": the findings that rule things out and the arrangements still to come. A model that
consolidates a chart often drops them (the recorded runs lost the same ones in every run). After the draft is built, this
module reads each source's own sentences, finds those that state a negative ("no ...", "denies ...", "without ...") or an
arranged follow-up ("repeat ... in six weeks", "follow-up ... planned in eight weeks"), and for each one the claims do not
already carry adds a claim that is that sentence word for word, citing its source. No model, nothing the model wrote is
changed or removed, and a claim can only be added, never lost. The same idea as ``pertinent_negatives`` for the document route.

Never added: a sentence that is instruction-like (see ``instruction_text``), names a person or gives an identifier, asserts a
date its note does not carry, or is long. A host-added claim carries a ``host-`` id and plain wording, with no mention of how it
got there.
"""
import copy
import re

import host_checks
import instruction_text
import pertinent_negatives as negatives

NEGATIVE_ID, FOLLOW_ID = "host-neg-", "host-plan-"
OVERVIEW = {"id": "clinical_overview", "title": "Clinical overview"}
PLAN = {"id": "plan_follow_up", "title": "Plan and follow-up"}
MAX_CHARS = 300
MAX_PER_SOURCE = 6
FOLLOW = re.compile(r"\b(?:repeat\w*|re-?check\w*|follow[- ]?up|f/?u|review(?:ed)? (?:in|with|by|after)|arrange\w*|"
                    r"refer\w*|book\w*|appointment|return (?:in|to|if)|planned?|see(?:n)? again)\b", re.I)
WHEN = re.compile(r"\b(?:in|within|after|by|at|on|every)\b[^.;]{0,25}\b(?:\d+|one|two|three|four|five|six|seven|eight|nine|ten|"
                  r"twelve|next)\b[^.;]{0,12}\b(?:hours?|days?|weeks?|months?|years?|hrs?|wks?)\b|\btomorrow\b|"
                  r"\bnext (?:week|month|visit|clinic)\b|\b\d+ (?:hours?|days?|weeks?|months?)\b", re.I)


# A line that records nothing ("No clinical content.") is not a pertinent negative.
NOTHING = re.compile(r"\bno (?:clinical )?content\b|\bnothing (?:to report|recorded|documented)\b|\bnot applicable\b|"
                     r"\bno (?:further )?(?:information|data|text)\b", re.I)


SHARE = 0.75  # of a sentence's content words that ONE claim must carry for the sentence to count as said


def covered(sentence, carriers):
    """Whether one claim already says the sentence: it carries at least three quarters of the sentence's content words (a
    paraphrase drops "the patient" and "today"; a claim with only some of the words, or with none of the negation, does not
    count). A sentence with one content word needs that word."""
    own = negatives.stems(sentence)
    if not own:
        return True
    return any(len(own & carrier) / len(own) >= SHARE for carrier in carriers)


def candidates(source, flagged):
    """``[(kind, sentence)]`` for a source: its negatives and its arranged follow-up, in the order written."""
    found = []
    for _start, sentence in instruction_text.sentences(instruction_text.reading(source["text"])):
        if sentence in flagged or len(sentence) > MAX_CHARS or len(sentence.split()) < 3:
            continue
        if NOTHING.search(sentence):
            continue
        if negatives.NEGATION.search(sentence) and not negatives.EMPTY.search(sentence):
            found.append(("neg", sentence))
        elif FOLLOW.search(sentence) and WHEN.search(sentence):
            found.append(("plan", sentence))
    return found


def add(output, sources):
    """``(output with the missing negatives and follow-up added, counts)``. ``output`` is not changed."""
    result = copy.deepcopy(output)
    flagged = {entry for source_id, info in instruction_text.assess(sources).items() for entry in info["sentences"]}
    whole = {source_id for source_id, info in instruction_text.assess(sources).items() if info["whole"]}
    added, counts = [], {"negatives": 0, "follow-up": 0}
    existing = {" ".join(claim["text"].lower().split()).strip(" -•*") for claim in result["claims"]}
    for source in sources:
        if source["id"] in whole:
            continue
        # Any claim of the draft may carry a sentence, not only a claim citing this source: a chart of repeated notes is
        # consolidated into one claim that cites the first of them, and the repeats must not be added back.
        mine = result["claims"]
        negative_carriers = [negatives.stems(claim["text"]) for claim in mine if negatives.NEGATION.search(claim["text"])]
        any_carriers = [negatives.stems(claim["text"]) for claim in mine]
        taken = 0
        for kind, sentence in candidates(source, flagged):
            plain = " ".join(sentence.split()).strip(" -•*")
            if taken >= MAX_PER_SOURCE or plain.lower() in existing:
                continue
            if covered(sentence, negative_carriers if kind == "neg" else any_carriers):
                continue
            claim = {"id": f"{NEGATIVE_ID if kind == 'neg' else FOLLOW_ID}{len(added) + 1}",
                     "text": plain, "source_ids": [source["id"]]}
            probe = {"claims": [claim], "sections": [], "coverage": []}
            if host_checks.name_findings(probe, sources) or host_checks.date_findings(probe, sources):
                continue
            added.append((kind, claim))
            existing.add(plain.lower())
            taken += 1
    for kind, claim in added:
        section = OVERVIEW if kind == "neg" else PLAN
        row = next((s for s in result["sections"] if s["id"] == section["id"]), None)
        if row is None:
            row = dict(section, claim_ids=[])
            result["sections"].append(row)
        result["claims"].append(claim)
        row["claim_ids"].append(claim["id"])
        counts["negatives" if kind == "neg" else "follow-up"] += 1
    return result, counts
