# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""A reviewer issue about text the HOST copied word for word is not an error of the model's, and must not be sent back to it.

The host copies some passages whole into the draft (observations, plan, follow-up, a required section ...). A model draft that
cites one of them is refused before any review, so a point that cites only such passages is the note's own text by construction.
Yet the reviewer sometimes asks for those points to be "corrected" (the note's own typos: "ajaemia", "daaily", "Star IV
cefuroxime"). The model cannot change them, so it was given the request anyway and in some runs answered {"points": []}, which
threw away its good points and made the next review's omission claims true. Such an issue is set aside, and never reaches the
model, only when ALL of these hold:

  * every passage the issue names is host-copied (it is in `protected`, and its point in the combined draft is tagged so);
  * at review time the combined draft's point for each such passage is byte-identical to the source passage as the host
    copies it (CRLF made LF, stripped): checked here, not assumed;
  * the issue makes no claim about a model point: it names at least one passage, no passage that is not host-copied, and
    no numbered draft point ("draft point 12 ...").

Anything else, an issue about a model point, about a passage that is not copied, about the mismatch of a copy, or naming
no passage, still blocks and is still sent to the model. Returns ``(kept, set_aside)``.
"""
import re

import review_repair

NUMBERED_POINT = re.compile(r"\b(?:draft )?points? \d+\b", re.I)


def copy_of(passage):
    """The text the host puts in the draft for a host-copied passage (the same normalisation as document_distill)."""
    return passage.replace('\r\n', '\n').replace('\r', '\n').strip()


def verbatim(ref, combined, kinds, passages, protected_kind):
    """Whether the combined draft has a host-copied point for ``ref`` whose text is exactly the host's copy of the passage."""
    for point, kind in zip(combined['points'], kinds):
        if point['evidence_ids'] == [ref] and kind == protected_kind and point['text'] == copy_of(passages[ref]):
            return True
    return False


def set_aside(issues, combined, kinds, passages, protected, protected_kind):
    """``(issues that still block, issues about host-copied text only)``."""
    kept, aside = [], []
    for issue in issues:
        named = review_repair.issue_ids(issue)
        if (named and all(ref in passages and ref in protected for ref in named)
                and not NUMBERED_POINT.search(issue)
                and all(verbatim(ref, combined, kinds, passages, protected_kind) for ref in named)):
            aside.append(issue)
        else:
            kept.append(issue)
    return kept, aside
