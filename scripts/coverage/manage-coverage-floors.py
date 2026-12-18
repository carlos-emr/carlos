#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Migrate legacy floors, import selected source evidence, or emit remove tombstones without shared-file edits."""
import argparse
from pathlib import Path

from coverage_policy import import_sources, migrate_policy, remove_sources


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--floors', type=Path,
                        default=Path(__file__).with_name('release-coverage-floors.json'))
    action = parser.add_mutually_exclusive_group(required=True)
    action.add_argument('--migrate', action='store_true', help='Freeze a v1 policy as immutable seed evidence')
    action.add_argument('--import-from', dest='incoming', type=Path,
                        help='Source-bound v1 evidence from a measured run or existing PR')
    action.add_argument('--remove', action='store_true',
                        help='Emit kind=remove tombstones for deleted seed-covered Java sources')
    parser.add_argument('--allow-cleanroom-rebaseline', action='store_true',
                        help='With --import-from, establish fresh floors/refusals for clean-room rewrites without legacy carry-over')
    parser.add_argument('--source', action='append', default=[],
                        help='Java path to update or remove; repeat for multiple paths')
    args = parser.parse_args()
    if args.migrate:
        if args.source or args.allow_cleanroom_rebaseline:
            parser.error('--source and --allow-cleanroom-rebaseline are not valid with --migrate')
        migrate_policy(args.floors)
    elif args.remove:
        if args.allow_cleanroom_rebaseline:
            parser.error('--allow-cleanroom-rebaseline is only valid with --import-from')
        remove_sources(args.floors, args.source)
    else:
        import_sources(args.floors, args.incoming, args.source,
                       allow_cleanroom_rebaseline=args.allow_cleanroom_rebaseline)


if __name__ == '__main__':
    main()
