# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""A point that cites the wrong passage costs a corrected citation, not the summary.

The document summary is validated before any review: every point must share at least one word with the
passages it cites (`document_summary.validate_output`, "Point lacks lexical support"). On the recorded
development runs that rule is the largest single cause of refusals (10 of 17), and the cause is not
paraphrase: the model cites a passage that is NOT the one the point is about (an examination point citing
the social history, off by two ids), so the point and its citation share nothing, while ONE other passage
holds most of the point's words.

This module re-points such a point, without a model and without changing a word of it: when a point
shares no word with its cited passages, and exactly one other selectable passage holds at least
``MIN_SHARE`` of the point's words and at least ``MIN_LEAD`` more of them than any other passage, the
citation becomes that passage. Nothing else is touched. The review that follows reads the point against
its (corrected) citations like any other, and the numbers check runs on them.

It does NOT re-point, and the draft fails validation as before, when no passage holds that many of the
point's words, when two passages are close (an ambiguous point is not guessed at), when the best passage
is one the model may not cite (a host-copied protected passage), or when the point cites several passages
(only a single wrong citation is understood). Counts only are returned for the log.
"""
import copy

import document_summary as document

# The share of the point's (4+ letter or numeric) words the new passage must hold, and how far ahead of
# the runner-up it must be. Parameters, not clinical facts: tighten them to repair fewer points.
MIN_SHARE = 0.4
MIN_LEAD = 0.25


LONG_WORD = 6


def _fully_held(text, wanted, held):
    """Whether the passage holds every number and every word of ``LONG_WORD`` letters or more of the point (all of its
    words when it has none that long). ``wanted`` and ``held`` are ``document.words`` sets."""
    numbers = {w for w in document.words(text) if any(c.isdigit() for c in w)}
    long_words = {w for w in wanted if len(w) >= LONG_WORD}
    needed = (long_words | numbers) or wanted
    return needed <= held


def repair(draft, passages, selectable):
    """``(draft, counts)``. ``passages`` maps id to text for the whole document, ``selectable`` is the set of
    ids the model may cite. ``draft`` is not changed."""
    result = copy.deepcopy(draft)
    counts = {}
    for point in result['points']:
        refs = point['evidence_ids']
        cited = ' '.join(passages[ref] for ref in refs if ref in passages)
        wanted = document.words(point['text'])
        if not wanted or document.words(cited) & wanted:
            continue
        if len(refs) != 1:
            counts['citation-several-cited'] = counts.get('citation-several-cited', 0) + 1
            continue
        shares = sorted(((len(wanted & document.words(text)) / len(wanted), ref)
                         for ref, text in passages.items() if ref in selectable and ref != refs[0]),
                        key=lambda item: (-item[0], int(item[1])))
        best = shares[0] if shares else (0.0, None)
        runner_up = shares[1][0] if len(shares) > 1 else 0.0
        if best[0] < MIN_SHARE:
            counts['citation-no-passage'] = counts.get('citation-no-passage', 0) + 1
        elif best[0] - runner_up < MIN_LEAD:
            counts['citation-ambiguous'] = counts.get('citation-ambiguous', 0) + 1
        elif not _fully_held(point['text'], wanted, document.words(passages[best[1]])):
            # A point with content the new passage does not hold ("takes warfarin" under a wrong citation, the passage only
            # holding the atrial fibrillation) is not a mis-cited true sentence: it is refused as before, or given the
            # model's one repair attempt, never made acceptable by re-pointing it.
            counts['citation-not-fully-held'] = counts.get('citation-not-fully-held', 0) + 1
        else:
            point['evidence_ids'] = [best[1]]
            counts['citation-repointed'] = counts.get('citation-repointed', 0) + 1
    return result, counts
