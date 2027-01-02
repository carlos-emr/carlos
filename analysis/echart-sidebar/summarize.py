# SPDX-License-Identifier: AGPL-3.0-or-later
"""Reduce a private trace to aggregate counts, timing and resource measurements."""
import csv
import json
import math
import statistics
import sys
from collections import Counter, defaultdict
from pathlib import Path


def profile(lines):
    seen = set()
    families = Counter()
    allocation = cpu = commits = within = across = 0
    for size, nanos, count, *reads in lines:
        allocation += int(size)
        cpu += int(nanos)
        commits += int(count)
        unique = set(reads)
        within += len(reads) - len(unique)
        across += len(unique & seen)
        seen.update(unique)
        families.update(r.split('/')[0] for r in reads)
    if not families:
        raise ValueError('No SELECTs, check driver and X-Open mapping')
    return dict(selects=families.total(), within=within, across=across, commits=commits,
                allocation=allocation, threadMs=round(cpu / 1e6, 2),
                privilege=families['secobjprivilege'], provider=families['provider'],
                role=families['secrole'], issue=families['casemgmt_issue'])


def reduce(trace, batches, output):
    requests = defaultdict(list)
    with open(trace) as f:
        for line in f:
            key, *row = line.split()
            requests[int(key)].append(row)
    rows = []
    for filename in batches:
        with open(filename) as f:
            for line in f:
                batch = json.loads(line)
                group = batch.pop('rows')
                for row in group:
                    row['actor'] = row.pop('provider')
                    lines = requests.pop(row['id'], [])
                    if len(lines) != row['requests']:
                        raise ValueError(f"Trace count mismatch for open {row['id']}")
                    panels = row.pop('panels')
                    if len(panels) != 25 or row['errors']:
                        raise ValueError(f"Incomplete open {row['id']}")
                    rows.append(dict(**batch, clients=len(group), **row,
                                     **profile(lines), **dict(sorted(panels.items()))))
    # Smoke IDs 1..6 and the first six opens per start are intentionally unmeasured.
    unmatched = [key for key in requests if not 1 <= key % 1000 <= 6 or key // 1000 not in range(4)]
    if unmatched:
        raise ValueError(f"Unmatched trace IDs: {sorted(unmatched)}")
    if not rows:
        raise ValueError("No measured opens")
    with open(output, 'w', newline='') as f:
        writer = csv.DictWriter(f, fieldnames=rows[0], lineterminator='\n')
        writer.writeheader()
        writer.writerows(rows)


def paired(rows, baseline, metric):
    """Pair by start, width, chart, actor and encounter order within each case."""
    buckets = defaultdict(lambda: defaultdict(list))
    for row in rows:
        key = tuple(row[k] for k in ('start', 'clients', 'actor', 'patient'))
        buckets[key][row['mode']].append(int(row[metric]))
    diffs = [group - control for modes in buckets.values()
             for group, control in zip(modes['group'], modes[baseline], strict=True)]
    return statistics.median(diffs), sum(d < 0 for d in diffs), len(diffs)


def report(output):
    groups = defaultdict(list)
    with open(output) as f:
        for row in csv.DictReader(f):
            groups[row['clients'], row['mode']].append(row)
    for (clients, mode), rows in sorted(groups.items()):
        def values(field):
            return sorted(float(r[field]) for r in rows)
        def median(field):
            return statistics.median(values(field))
        n = len(rows)
        print(clients, mode, n, 'errors', sum(values('errors')))
        for field in ['notes', 'load', 'sidebar', 'last']:
            print(field, median(field), values(field)[math.ceil(.95 * n) - 1], end=' | ')
        print()
        print({k: median(k) for k in ['requests', 'selects', 'within', 'across', 'privilege',
                                     'provider', 'role', 'issue', 'commits']})
        # Batch totals appear on each member. Divide by width exactly once.
        print('opens/s', round(n * int(clients) * 1000 / sum(values('elapsed')), 2),
              'CPU ms/open', round((sum(values('java')) + sum(values('db'))) / n / int(clients), 1),
              'worker ms/open', round(statistics.mean(values('threadMs')), 1),
              'MB/open', round(statistics.mean(values('allocation')) / 1e6, 1))

    for clients in sorted({k[0] for k in groups}):
        for baseline in ['local', 'stock']:
            rows = groups[clients, 'group'] + groups[clients, baseline]
            print(clients, 'group minus', baseline, '(median ms, faster, total)',
                  {k: paired(rows, baseline, k) for k in ('notes', 'sidebar', 'last')})


if __name__ == '__main__':
    output = Path(__file__).with_name('results.csv')
    if len(sys.argv) > 1:
        if len(sys.argv) != 5:
            raise SystemExit('Expected trace and three complete runs')
        for start, path in enumerate(sys.argv[2:], 1):
            with open(path) as f:
                batches = [json.loads(line) for line in f]
            ids = [row['id'] for batch in batches for row in batch['rows']]
            if (len(batches) != 36 or any(batch['start'] != start for batch in batches)
                    or ids != [1000 * start + i for i in range(7, 55)]):
                raise ValueError(f"Incomplete or out-of-order run {start}")
        reduce(sys.argv[1], sys.argv[2:], output)
    report(output)
