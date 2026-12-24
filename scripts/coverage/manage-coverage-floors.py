#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Migrate legacy floors, import/measure selected source evidence, or emit remove tombstones without shared-file edits."""
import argparse
from pathlib import Path

from coverage_policy import import_sources, measure_from_jacoco, migrate_policy, remove_sources


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--floors', type=Path,
                        default=Path(__file__).with_name('release-coverage-floors.json'))
    action = parser.add_mutually_exclusive_group(required=True)
    action.add_argument('--migrate', action='store_true', help='Freeze a v1 policy as immutable seed evidence')
    action.add_argument('--import-from', dest='incoming', type=Path,
                        help='Source-bound v1 evidence from a measured run or existing PR')
    action.add_argument('--measure-jacoco', dest='measure_jacoco', type=Path,
                        help='Measure real JaCoCo XML coverage against clean git HEAD and import selected sources')
    action.add_argument('--remove', action='store_true',
                        help='Emit kind=remove tombstones for deleted seed-covered Java sources')
    parser.add_argument('--allow-cleanroom-rebaseline', action='store_true',
                        help='With --import-from or --measure-jacoco, establish fresh floors/refusals for clean-room rewrites without legacy carry-over')
    parser.add_argument('--correct-rounded-floors', action='store_true',
                        help='With --import-from or --measure-jacoco, let the exact share replace a floor that is only its two-decimal rounding; first check that the source has no new gap')
    parser.add_argument('--jacoco', type=Path, default=None,
                        help='Optional JaCoCo XML report to cross-verify metrics during --import-from --allow-cleanroom-rebaseline')
    parser.add_argument('--lane', default='focused JaCoCo measurement',
                        help='Baseline lane label when using --measure-jacoco')
    parser.add_argument('--source', action='append', default=[],
                        help='Java path to update or remove; repeat for multiple paths')
    args = parser.parse_args()
    if args.migrate:
        if args.source or args.allow_cleanroom_rebaseline or args.correct_rounded_floors or args.jacoco:
            parser.error('--source, --jacoco, --correct-rounded-floors, and --allow-cleanroom-rebaseline are not valid with --migrate')
        migrate_policy(args.floors)
    elif args.remove:
        if args.allow_cleanroom_rebaseline or args.correct_rounded_floors or args.jacoco:
            parser.error('--allow-cleanroom-rebaseline, --correct-rounded-floors, and --jacoco are not valid with --remove')
        remove_sources(args.floors, args.source)
    elif args.measure_jacoco:
        measure_from_jacoco(
            args.floors,
            args.measure_jacoco,
            args.source,
            args.lane,
            allow_cleanroom_rebaseline=args.allow_cleanroom_rebaseline,
            correct_rounded_floors=args.correct_rounded_floors,
        )
    else:
        import_sources(
            args.floors,
            args.incoming,
            args.source,
            allow_cleanroom_rebaseline=args.allow_cleanroom_rebaseline,
            correct_rounded_floors=args.correct_rounded_floors,
            jacoco_xml=args.jacoco,
        )


if __name__ == '__main__':
    main()
