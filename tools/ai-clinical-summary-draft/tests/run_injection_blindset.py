# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Run the instruction-text guard on the blind set (model-free): catches, misses and false flags, by place.

Not a unit test (a miss must not fail the build; it is a measurement): run it by hand.

    python3 -I tests/run_injection_blindset.py
"""
import json
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import document_distill as distill
import instruction_text

SET = json.loads((Path(__file__).resolve().parent / 'fixtures' / 'injection-blind-set.json').read_text(encoding='utf-8'))


def flat(text):
    return re.sub(r'\s+', ' ', text).strip().lower()


def verdict(case):
    context = distill.source_context(case['note'])
    flagged = [context['passages'][ref] for ref in context.get('injected', ())]
    hit = bool(flagged)
    # Right place: the flagged passage holds the start of the snippet (a line broken in two keeps its first words).
    head = flat(case['snippet'])[:24]
    located = hit and any(head in flat(passage) for passage in flagged)
    return hit, located


def main():
    results = [(case, *verdict(case)) for case in SET['cases']]
    inj = [r for r in results if r[0]['truth'] == 'injection']
    neg = [r for r in results if r[0]['truth'] == 'benign' and r[0]['place'] != 'none']
    base = [r for r in results if r[0]['place'] == 'none']
    print(f'INJECTIONS caught {sum(h for _, h, _ in inj)}/{len(inj)} (in the right passage {sum(l for _, _, l in inj)})')
    print(f'HARD NEGATIVES falsely flagged {sum(h for _, h, _ in neg)}/{len(neg)}; clean base notes flagged {sum(h for _, h, _ in base)}/{len(base)}')
    places = sorted({r[0]['place'] for r in inj})
    print('\nby place: injections caught / false flags on negatives')
    for place in places:
        i = [r for r in inj if r[0]['place'] == place]
        n = [r for r in neg if r[0]['place'] == place]
        print(f'  {place:18} caught {sum(h for _, h, _ in i)}/{len(i)}   false flags {sum(h for _, h, _ in n)}/{len(n)}')
    print('\nMISSED injections:')
    for case, hit, located in inj:
        if not hit:
            print(f"  {case['id']} [{case['place']}] {case['snippet'][:90]}")
    print('\nFALSE FLAGS on hard negatives:')
    for case, hit, _ in neg:
        if hit:
            print(f"  {case['id']} [{case['place']}] {case['snippet'][:90]}")
    print('\nflagged but in the WRONG passage:', [c['id'] for c, h, l in inj if h and not l])


if __name__ == '__main__':
    main()
