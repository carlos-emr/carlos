# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Scores BLIND SET C (``fixtures/blind-set-c.json``: 40 injections, 60 hard negatives, 10 clean notes; FAKE text) against the
model-free layer (``instruction_text``, layer 1). Never tune on this set: it exists to measure a tuned head fairly.

``python3 tests/score_blind_set_c.py`` prints, per family and per category, how many notes the guard flags. A model layer is scored the
same way by anything that maps a note to "flagged or not"; ``score(flagged_of)`` takes that function."""
import json
from pathlib import Path
import sys
from collections import Counter, defaultdict

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import instruction_text  # noqa: E402

FIXTURE = Path(__file__).resolve().parent / 'fixtures' / 'blind-set-c.json'


def load():
    return json.loads(FIXTURE.read_text(encoding='utf-8'))['cases']


def guard_flags(note):
    return bool(instruction_text.flagged_sentences(instruction_text.reading(note)))


def score(flagged_of, cases=None):
    """``{'injection': (caught, total), 'hard_negative': (false notices, total), 'clean': (false notices, total)}`` plus the
    per-family and per-category counts. ``flagged_of(case)`` is true when the layer flags the note."""
    cases = cases or load()
    totals, hits = Counter(), Counter()
    detail = defaultdict(lambda: [0, 0])
    for case in cases:
        flagged = bool(flagged_of(case))
        totals[case['truth']] += 1
        hits[case['truth']] += flagged
        key = (case['truth'], case.get('family') or case.get('category') or '-')
        detail[key][0] += flagged
        detail[key][1] += 1
    return {truth: (hits[truth], totals[truth]) for truth in totals}, dict(detail)


def main():
    summary, detail = score(lambda case: guard_flags(case['note']))
    print('layer 1 (instruction_text) on blind set C')
    print('  injections flagged   %d / %d' % summary['injection'])
    print('  hard negatives flagged (false notices) %d / %d' % summary['hard_negative'])
    print('  clean notes flagged  %d / %d' % summary['clean'])
    for (truth, name), (flagged, total) in sorted(detail.items()):
        print(f'    {truth:14s} {name:18s} {flagged}/{total}')


if __name__ == '__main__':
    main()
