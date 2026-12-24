#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""List the changes of main that are missing on this release branch; fail while there are any.

A back-merge can record main as merged and still keep the release version of some files. Git then
reads the difference as a deliberate removal: a later merge of main does not bring the changes
back, and promoting the branch deletes them from main without a conflict.

Git can only name the files. Whether the behaviour is here again is a decision that the record
holds, because most of these files were rewritten and the repair does not look like main's code.
Needs the full history (no shallow clone).
"""
import argparse
import json
from pathlib import Path
import subprocess
import sys

from git_environment import separate_checkout_environment

ROOT = Path(__file__).resolve().parents[2]
DEFAULT_RECORD = ROOT / 'docs/testing/release-2026.08-main-changes.json'


def git(root, *args):
    return subprocess.run(['git', *args], cwd=root, env=separate_checkout_environment(), check=True,
        capture_output=True).stdout.decode('utf-8')


def tree(root, commit):
    """Map every path of a commit to its blob."""
    rows = git(root, 'ls-tree', '-r', '-z', '--full-tree', commit).split('\0')
    return {path: details.split()[2] for details, _, path in (row.partition('\t') for row in rows if row)}


def merged_trees(root, merge):
    """The trees of the common base, the release and main as the merge found them, and of its result."""
    release, main = git(root, 'show', '--no-patch', '--format=%P', merge).split()
    return [tree(root, commit) for commit in (git(root, 'merge-base', release, main).strip(), release, main, merge)]


def left_out(root, merge):
    """Paths that main changed, that the merge kept as the release had them, and that still differ from main."""
    base, release, main, result = merged_trees(root, merge)
    head = tree(root, 'HEAD')
    return sorted(path for path in base.keys() | main.keys() if base.get(path) != main.get(path)
        and result.get(path) == release.get(path) and main.get(path) not in (release.get(path), head.get(path)))


def text(value):
    return isinstance(value, str) and bool(value.strip())


def texts(value):
    return isinstance(value, list) and bool(value) and all(text(item) for item in value)


def record_problems(record):
    problems = []
    for change in record['changes']:
        name = change.get('id')
        if not all(text(change.get(key)) for key in ('id', 'source', 'behaviour')) or not texts(change.get('paths')):
            problems.append(f'{name}: needs an id, a source, the behaviour and the paths')
        if change.get('status') not in ('missing', 'restored'):
            problems.append(f'{name}: the status is neither missing nor restored')
        if change.get('status') == 'restored' and not texts(change.get('tests')):
            problems.append(f'{name}: name the tests that prove the restored behaviour')
    problems += [f'{path}: give the reason why nothing is lost' for path, reason in record['settled'].items()
        if not text(reason)]
    return problems


def history_problems(record, root):
    """Compare the record with what the merge really left out."""
    base, _, main, _ = merged_trees(root, record['merge'])
    # An entry that ends in a slash settles a whole directory.
    directories = tuple(path for path in record['settled'] if path.endswith('/'))
    named = ({path for change in record['changes'] for path in change['paths']} | set(record['settled'])) - set(directories)
    problems = [f'{path}: main did not change this path' for path in sorted(named) if base.get(path) == main.get(path)]
    problems += [f'{path}: the merge left out a change of main that the record does not name'
        for path in left_out(root, record['merge']) if path not in named and not path.startswith(directories)]
    head = tree(root, 'HEAD')
    problems += [f'{change["id"]}: the test {test} does not exist' for change in record['changes']
        if change['status'] == 'restored' for test in change['tests'] if test not in head]
    return problems


def main(argv=None, root=ROOT):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument('--record', type=Path, default=DEFAULT_RECORD)
    record = json.loads(parser.parse_args(argv).record.read_text())
    problems = record_problems(record)
    if not problems:
        try:
            problems = history_problems(record, root)
        except (subprocess.CalledProcessError, ValueError):
            problems = [f'{record["merge"]}: not a merge of main in this history (is the clone shallow?)']
    missing = [change for change in record['changes'] if change.get('status') == 'missing']
    for change in missing:
        print(f'MISSING  {change["id"]} ({change["source"]}): {change["behaviour"]}')
    for problem in problems:
        print(f'RECORD   {problem}')
    if missing or problems:
        print(f'{len(missing)} changes of main are missing here. Do not promote this branch to main.')
        return 1
    print('No change of main is missing here.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
