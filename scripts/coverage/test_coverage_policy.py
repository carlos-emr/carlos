# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
import contextlib
import hashlib
import io
import json
from pathlib import Path
import subprocess
import sys
import unittest

import coverage_policy as policy
import test_check_coverage_floors as fixtures

floors = fixtures.floors


class CoveragePolicyTest(unittest.TestCase):
    setUp = fixtures.CoverageFreshnessTest.setUp
    git = fixtures.CoverageFreshnessTest.git

    def migrate(self):
        path = self.root / 'coverage/policy.json'
        policy.write_json(path, self.policy)
        policy.migrate_policy(path)
        return path

    def measure(self, source, value=100):
        return {'schemaVersion': 1, **floors.source_identity(self.base),
                'baselineCommit': self.git('rev-parse', 'HEAD'),
                'baselineSourceTree': self.git('rev-parse', 'HEAD:src/main/java'),
                'baselineReportSha256': 'a' * 64, 'baselineLane': 'FAKE focused fixture run',
                'files': {source: {'lines': value, 'instructions': value, 'branches': value,
                    'sourceBlob': self.git('rev-parse', 'HEAD:' + source)}}}

    def import_source(self, manifest, source, evidence=None):
        incoming = self.root / 'incoming.json'
        policy.write_json(incoming, evidence or self.measure(source))
        policy.import_sources(manifest, incoming, [source])

    def record_path(self, manifest, source=None):
        return manifest.parent / 'floors' / ((source or self.source) + '.json')

    def test_migration_preserves_original_bytes_metrics_waivers_and_all_prior_evidence(self):
        self.policy['baselinePriorEvidence'] = {'baselineLane': 'FAKE older retained run'}
        self.policy['files'][self.source]['requiredRefusalLines'] = [1]
        self.policy['zeroCoverageWaivers'] = {self.source: {'reason': 'FAKE retained review'}}
        raw = (json.dumps(self.policy, indent=4) + '\n').encode()
        manifest = self.root / 'coverage/policy.json'
        manifest.parent.mkdir()
        manifest.write_bytes(raw)
        policy.migrate_policy(manifest)
        identity = hashlib.sha256(raw).hexdigest()
        self.assertEqual((manifest.parent / 'evidence' / (identity + '.json')).read_bytes(), raw)
        loaded = policy.load_policy(manifest)
        for key in ('files', 'zeroCoverageWaivers'):
            self.assertEqual(loaded[key], self.policy[key])
        self.assertEqual(loaded['sourceEvidence'][self.source], self.policy)
        self.assertTrue(floors.check_freshness(loaded, self.base)['ready'])

    def test_two_independent_prs_merge_without_metadata_conflicts_or_remeasuring_the_other(self):
        manifest = self.migrate()
        original_manifest = manifest.read_bytes()
        self.git('add', 'coverage'); self.git('commit', '-qm', 'one-time migration')
        common = self.git('rev-parse', 'HEAD')
        self.git('checkout', '-qb', 'first')
        (self.root / self.source).write_text('class Guard { int value = 3; }\n')
        self.git('commit', '-qam', 'first production change')
        self.import_source(manifest, self.source)
        self.git('add', 'coverage'); self.git('commit', '-qm', 'first source evidence')
        first = self.git('rev-parse', 'HEAD')
        self.git('checkout', '-qb', 'second', common)
        other = 'src/main/java/example/Independent.java'
        (self.root / other).write_text('class Independent {}\n')
        self.git('add', other); self.git('commit', '-qm', 'second production change')
        self.import_source(manifest, other)
        self.git('add', 'coverage'); self.git('commit', '-qm', 'second source evidence')
        self.assertTrue(floors.check_freshness(policy.load_policy(manifest), self.base)['ready'])
        second_tree = floors.source_identity(self.base)['sourceTree']
        self.git('merge', '--no-ff', '-qm', 'merge first PR', first)
        loaded = policy.load_policy(manifest)
        self.assertNotEqual(second_tree, floors.source_identity(self.base)['sourceTree'])
        self.assertTrue(floors.check_freshness(loaded, self.base)['ready'])
        self.assertEqual(manifest.read_bytes(), original_manifest)
        self.assertEqual(set(loaded['files']), {self.source, other})
        # A subsequent unmeasured edit still fails; another file's run cannot hide it.
        (self.root / other).write_text('class Independent { int changed; }\n')
        self.git('commit', '-qam', 'stale second source')
        self.assertIn('sourceBlob:' + other, floors.check_freshness(loaded, self.base)['problems'])

    def test_import_updates_only_selected_source_and_retains_higher_floors_and_refusals(self):
        self.policy['files'][self.source]['requiredRefusalLines'] = [1]
        manifest = self.migrate()
        original = manifest.read_bytes()
        incoming = self.measure(self.source, 50)
        incoming['files'][self.source]['requiredRefusalLines'] = [2]
        incoming['files']['src/main/java/example/Unselected.java'] = incoming['files'][self.source]
        self.import_source(manifest, self.source, incoming)
        loaded = policy.load_policy(manifest)
        self.assertEqual(loaded['files'][self.source]['lines'], 100)
        self.assertEqual(loaded['files'][self.source]['requiredRefusalLines'], [1, 2])
        self.assertEqual(set(loaded['files']), {self.source})
        self.assertEqual(manifest.read_bytes(), original)
        self.assertTrue(floors.check_freshness(loaded, self.base)['ready'])

    def test_unmeasured_missing_dirty_and_wrong_base_sources_fail_after_migration(self):
        manifest = self.migrate()
        loaded = policy.load_policy(manifest)
        self.assertFalse(floors.check_freshness(loaded, 'HEAD')['ready'])
        (self.root / self.source).write_text('class Guard { int value = 3; }\n')
        self.assertIn('dirtyJavaSources', floors.check_freshness(loaded, self.base)['problems'])
        self.git('commit', '-qam', 'unmeasured source edit')
        self.assertIn('sourceBlob:' + self.source, floors.check_freshness(loaded, self.base)['problems'])
        other = 'src/main/java/example/Missing.java'
        (self.root / other).write_text('class Missing {}\n')
        self.git('add', other); self.git('commit', '-qm', 'missing source evidence')
        self.assertIn('missingSourceFloor:' + other, floors.check_freshness(loaded, self.base)['problems'])

    def test_shifted_refusals_require_explicit_mapping_and_cover_the_new_statement(self):
        self.policy['files'][self.source]['requiredRefusalLines'] = [1]
        previous_blob = self.policy['files'][self.source]['sourceBlob']
        manifest = self.migrate()
        (self.root / self.source).write_text('// FAKE comment shifts refusal\nclass Guard { int value = 2; }\n')
        self.git('commit', '-qam', 'shift guarded statement')
        incoming = self.measure(self.source)
        incoming['files'][self.source]['requiredRefusalLines'] = [2]
        with self.assertRaisesRegex(ValueError, 'explicit refusal-line mapping'):
            self.import_source(manifest, self.source, incoming)
        for mapping in ({'fromSourceBlob': 'b' * 40, 'lines': {'1': 2}},
                        {'fromSourceBlob': previous_blob, 'lines': {}},
                        {'fromSourceBlob': previous_blob, 'lines': {'1': 1}},
                        {'fromSourceBlob': previous_blob, 'lines': {'1': True}}):
            incoming['refusalLineMappings'] = {self.source: mapping}
            with self.subTest(mapping=mapping), self.assertRaises(ValueError):
                self.import_source(manifest, self.source, incoming)
        self.assertFalse(self.record_path(manifest).exists())
        incoming['refusalLineMappings'] = {self.source: {
            'fromSourceBlob': previous_blob, 'lines': {'1': 2}}}
        self.import_source(manifest, self.source, incoming)
        loaded = policy.load_policy(manifest)
        self.assertEqual(loaded['files'][self.source]['requiredRefusalLines'], [2])
        self.assertTrue(floors.check_freshness(loaded, self.base)['ready'])
        report = self.root / 'jacoco.xml'
        report.write_text('<report><package name="example"><sourcefile name="Guard.java">'
                          '<line nr="2" ci="1" mi="0" cb="0" mb="0"/></sourcefile></package></report>')
        diff = self.git('diff', '--no-renames', '-U0', self.base, 'HEAD', '--', 'src/main/java')
        self.assertTrue(floors.check_floors(report, loaded, diff)['ready'])

    def test_source_records_preserve_freshness_after_squash_and_pruned_history(self):
        self.policy['baselineSourceTree'] = self.policy['sourceTree']
        manifest = self.migrate()
        measured = self.policy['baselineCommit']
        self.git('reset', '--hard', self.base)
        (self.root / self.source).write_text('class Guard { int value = 2; }\n')
        self.git('add', '.'); self.git('commit', '-qm', 'squashed source and policy')
        self.git('reflog', 'expire', '--expire=now', '--all')
        self.git('gc', '--prune=now')
        self.assertNotEqual(subprocess.run(['git', 'cat-file', '-e', measured], capture_output=True).returncode, 0)
        self.assertTrue(floors.check_freshness(policy.load_policy(manifest), self.base)['ready'])
        other = 'src/main/java/example/Unrelated.java'
        (self.root / other).write_text('class Unrelated {}\n')
        self.git('add', other); self.git('commit', '-qm', 'another PR source')
        self.import_source(manifest, other)
        self.assertTrue(floors.check_freshness(policy.load_policy(manifest), self.base)['ready'])

    def test_corrupt_evidence_and_misnamed_or_unbound_records_are_rejected(self):
        manifest = self.migrate()
        self.import_source(manifest, self.source)
        record_path = self.record_path(manifest)
        record = policy.read_json(record_path)
        for bad in (dict(record, path='../outside'), dict(record, path='src/main/java/other.java'),
                    dict(record, evidenceSha256='a' * 64),
                    dict(record, floor=dict(record['floor'], sourceBlob='b' * 40)),
                    dict(record, floor=dict(record['floor'], lines=0))):
            with self.subTest(record=bad):
                policy.write_json(record_path, bad)
                with self.assertRaises((ValueError, FileNotFoundError)):
                    policy.load_policy(manifest)
        policy.write_json(record_path, record)
        evidence = manifest.parent / 'evidence' / (record['evidenceSha256'] + '.json')
        evidence.write_bytes(evidence.read_bytes() + b' ')
        with self.assertRaisesRegex(ValueError, 'digest mismatch'):
            policy.load_policy(manifest)

    def test_invalid_import_does_not_partially_update_selected_sources(self):
        manifest = self.migrate()
        incoming = self.root / 'incoming.json'
        policy.write_json(incoming, self.measure(self.source))
        with self.assertRaisesRegex(ValueError, 'Selected source'):
            policy.import_sources(manifest, incoming, [self.source, 'src/main/java/zzz.java'])
        self.assertFalse(self.record_path(manifest).exists())
        policy.write_json(incoming, dict(self.measure(self.source), base='b' * 40))
        with self.assertRaisesRegex(ValueError, 'reviewed base'):
            policy.import_sources(manifest, incoming, [self.source])

    def reviewed_zero_floor(self):
        self.policy['files'][self.source]['lines'] = 0
        review = {'reason': 'FAKE reviewed fixture limitation', 'reviewer': 'fixture-reviewer',
                  'reviewUrl': 'https://github.com/carlos-emr/carlos/pull/1#pullrequestreview-1',
                  'sourceBlob': self.policy['files'][self.source]['sourceBlob']}
        self.policy['zeroCoverageWaivers'] = {self.source: review}
        return review

    def test_unchanged_zero_floor_keeps_its_review_but_changed_source_cannot_inherit_it(self):
        review = self.reviewed_zero_floor()
        manifest = self.migrate()
        seed = policy.read_json(manifest)['seedEvidenceSha256']
        self.import_source(manifest, self.source, self.measure(self.source, 0))
        loaded = policy.load_policy(manifest)
        self.assertEqual(loaded['zeroCoverageWaivers'], {self.source: review})
        self.assertEqual(loaded['waiverEvidence'][self.source], seed)
        self.assertEqual(floors.check_freshness(loaded, self.base)['unreviewedZeroFloors'], [])
        (self.root / self.source).write_text('class Guard { int value = 3; }\n')
        self.git('commit', '-qam', 'changed reviewed source')
        self.import_source(manifest, self.source, self.measure(self.source, 0))
        loaded = policy.load_policy(manifest)
        self.assertEqual(loaded['zeroCoverageWaivers'], {})
        self.assertEqual(floors.check_freshness(loaded, self.base)['unreviewedZeroFloors'], [self.source])
        record_path = self.record_path(manifest)
        record = policy.read_json(record_path)
        record.update(zeroCoverageWaiver=review, waiverEvidenceSha256=seed)
        policy.write_json(record_path, record)
        with self.assertRaisesRegex(ValueError, 'Zero-coverage review'):
            policy.load_policy(manifest)

    def test_raised_nonzero_floor_retires_its_no_longer_needed_zero_floor_review(self):
        self.reviewed_zero_floor()
        manifest = self.migrate()
        self.import_source(manifest, self.source, self.measure(self.source, 100))
        self.assertEqual(policy.load_policy(manifest)['zeroCoverageWaivers'], {})

    def test_exclusions_are_source_bound_and_must_remain_nonexecutable(self):
        package = 'src/main/java/example/package-info.java'
        (self.root / package).write_text('/** FAKE package docs */\npackage example;\n')
        self.git('add', package); self.git('commit', '-qm', 'package docs')
        self.policy.update(floors.source_identity(self.base), baselineCommit=self.git('rev-parse', 'HEAD'))
        self.policy['exclusions'] = {package: {'reason': 'FAKE package docs', 'tests': ['FAKE contract test']}}
        manifest = self.migrate()
        self.assertTrue(floors.check_freshness(policy.load_policy(manifest), self.base)['ready'])
        (self.root / package).write_text('/** FAKE changed docs */\npackage example;\n')
        self.git('commit', '-qam', 'changed package')
        self.assertIn('sourceBlob:' + package,
                      floors.check_freshness(policy.load_policy(manifest), self.base)['problems'])
        incoming = self.measure(self.source)
        incoming['exclusions'] = self.policy['exclusions']
        incoming['files'] = {}  # A focused package-only run has no executable floor rows.
        self.import_source(manifest, package, incoming)
        self.assertTrue(floors.check_freshness(policy.load_policy(manifest), self.base)['ready'])

    def test_removal_cannot_hide_a_changed_source_but_allows_a_reverted_source(self):
        other = 'src/main/java/example/Other.java'
        (self.root / other).write_text('class Other {}\n')
        self.git('add', other); self.git('commit', '-qm', 'other source')
        manifest = self.migrate()
        self.import_source(manifest, other)
        policy.write_json(self.record_path(manifest), {'schemaVersion': 1, 'kind': 'remove', 'path': self.source})
        self.assertIn('missingSourceFloor:' + self.source,
                      floors.check_freshness(policy.load_policy(manifest), self.base)['problems'])
        self.git('checkout', self.base, '--', self.source)
        self.git('commit', '-qm', 'revert source to comparison base')
        self.assertTrue(floors.check_freshness(policy.load_policy(manifest), self.base)['ready'])

    def test_exclusion_cannot_be_rebound_after_its_measured_commit_is_pruned(self):
        package = 'src/main/java/example/package-info.java'
        (self.root / package).write_text('/** FAKE package docs */\npackage example;\n')
        self.git('add', package); self.git('commit', '-qm', 'package docs')
        self.policy.update(floors.source_identity(self.base), baselineCommit=self.git('rev-parse', 'HEAD'),
                           baselineSourceTree=self.git('rev-parse', 'HEAD:src/main/java'))
        exclusions = {package: {'reason': 'FAKE package docs', 'tests': ['FAKE contract test']}}
        self.policy['exclusions'] = exclusions
        manifest = self.migrate()
        incoming = self.measure(self.source)
        incoming.update(exclusions=exclusions,
                        exclusionSourceBlobs={package: self.git('rev-parse', 'HEAD:' + package)})
        self.import_source(manifest, package, incoming)
        measured = incoming['baselineCommit']
        self.git('add', 'coverage'); self.git('commit', '-qm', 'keep source evidence')
        self.git('reset', '--soft', self.base); self.git('commit', '-qm', 'squashed candidate')
        self.git('reflog', 'expire', '--expire=now', '--all'); self.git('gc', '--prune=now')
        self.assertNotEqual(subprocess.run(['git', 'cat-file', '-e', measured], capture_output=True).returncode, 0)
        self.assertTrue(floors.check_freshness(policy.load_policy(manifest), self.base)['ready'])
        (self.root / package).write_text('/** FAKE unmeasured annotations */\npackage example;\n')
        self.git('commit', '-qam', 'unmeasured package change')
        record_path = self.record_path(manifest, package)
        record = policy.read_json(record_path)
        record['sourceBlob'] = self.git('rev-parse', 'HEAD:' + package)
        policy.write_json(record_path, record)
        with self.assertRaisesRegex(ValueError, 'immutable evidence'):
            policy.load_policy(manifest)

    def test_cli_keeps_zero_floors_refusal_and_partial_coverage_failures_separate_from_freshness(self):
        self.policy['files'][self.source].update(lines=0, requiredRefusalLines=[1])
        manifest = self.migrate()
        report = self.root / 'jacoco.xml'
        report.write_text('<report><package name="example"><sourcefile name="Guard.java">'
                          '<line nr="1" ci="1" mi="1" cb="1" mb="1"/></sourcefile></package></report>')
        output = self.root / 'output.json'
        command = [sys.executable, floors.__file__, '--floors', str(manifest), '--base', self.base,
                   '--output', str(output)]
        fresh = subprocess.run([*command, '--freshness-only'], capture_output=True, text=True)
        self.assertEqual(fresh.returncode, 0, fresh.stderr)
        self.assertFalse(policy.read_json(output)['coverageEvaluated'])
        checked = subprocess.run([*command, str(report)], capture_output=True, text=True)
        self.assertEqual(checked.returncode, 1, checked.stderr)
        result = policy.read_json(output)
        self.assertTrue(result['freshness']['ready'])
        self.assertEqual({row['reason'] for row in result['problems']},
                         {'instructions', 'branches', 'uncovered-refusal', 'unreviewed-zero-floor'})
        seed = policy.read_json(manifest)['seedEvidenceSha256']
        (manifest.parent / 'evidence' / (seed + '.json')).write_text('{}')
        self.assertNotEqual(subprocess.run([*command, '--freshness-only'], capture_output=True).returncode, 0)
        self.assertFalse(output.exists(), 'A failed load retained an earlier result')

    def test_cleanroom_rebaseline_establishes_fresh_floors_and_refusals_without_legacy_mapping(self):
        self.policy['files'][self.source]['requiredRefusalLines'] = [1]
        manifest = self.migrate()
        (self.root / self.source).write_text('// FAKE clean-room rewrite\nclass Guard { int value = 9; }\n')
        self.git('commit', '-qam', 'clean-room rewrite')
        incoming = self.measure(self.source, 85)
        incoming['files'][self.source]['requiredRefusalLines'] = [2]
        incoming_path = self.root / 'cleanroom-incoming.json'
        policy.write_json(incoming_path, incoming)
        # Default mode still rejects unmapped shifted refusal lines on a changed blob.
        with self.assertRaisesRegex(ValueError, 'refusal-line mapping'):
            policy.import_sources(manifest, incoming_path, [self.source])
        # Clean-room rebaseline bypasses legacy max() carry-over and legacy refusal mapping while preserving fresh refusals.
        manager = Path(policy.__file__).with_name('manage-coverage-floors.py')
        res = subprocess.run(
            [sys.executable, str(manager), '--floors', str(manifest),
             '--import-from', str(incoming_path), '--allow-cleanroom-rebaseline',
             '--source', self.source],
            capture_output=True, text=True,
        )
        self.assertEqual(res.returncode, 0, res.stderr)
        loaded = policy.load_policy(manifest)
        self.assertEqual(loaded['files'][self.source]['lines'], 85)
        self.assertEqual(loaded['files'][self.source]['requiredRefusalLines'], [2])
        self.assertTrue(floors.check_freshness(loaded, self.base)['ready'])

    def test_remove_cli_emits_tombstone_preventing_seed_fallback_for_deleted_source(self):
        other = 'src/main/java/example/CleanReplacement.java'
        (self.root / other).write_text('class CleanReplacement { int value = 1; }\n')
        self.git('add', other); self.git('commit', '-qm', 'add replacement source')
        manifest = self.migrate()
        self.import_source(manifest, other)
        self.git('rm', '-q', self.source)
        self.git('commit', '-qm', 'delete Tier C class')
        manager = Path(policy.__file__).with_name('manage-coverage-floors.py')
        res = subprocess.run(
            [sys.executable, str(manager), '--floors', str(manifest),
             '--remove', '--source', self.source],
            capture_output=True, text=True,
        )
        self.assertEqual(res.returncode, 0, res.stderr)
        tombstone = policy.read_json(self.record_path(manifest))
        self.assertEqual(tombstone, {'schemaVersion': 1, 'kind': 'remove', 'path': self.source})
        loaded = policy.load_policy(manifest)
        self.assertNotIn(self.source, loaded['files'])
        self.assertIn(other, loaded['files'])
        self.assertTrue(floors.check_freshness(loaded, self.base)['ready'])

    def test_measure_jacoco_and_cross_verification_reject_fabricated_floors(self):
        manifest = self.migrate()
        (self.root / self.source).write_text('// FAKE clean-room rewrite\nclass Guard { int value = 42; }\n')
        report = self.root / 'jacoco.xml'
        report.write_text(
            '<report><package name="example"><sourcefile name="Guard.java">'
            '<line nr="2" ci="4" mi="0" cb="0" mb="0"/>'
            '</sourcefile></package></report>',
            encoding='utf-8',
        )
        # Dirty src/main/java must fail closed
        with self.assertRaisesRegex(ValueError, 'dirty src/main/java'):
            policy.measure_from_jacoco(manifest, report, [self.source], 'FAKE lane', allow_cleanroom_rebaseline=True)
        self.git('commit', '-qam', 'commit rewrite')
        # Clean HEAD measurement succeeds and records exact executableLines=1
        policy.measure_from_jacoco(manifest, report, [self.source], 'FAKE lane', allow_cleanroom_rebaseline=True)
        loaded = policy.load_policy(manifest)
        self.assertEqual(loaded['files'][self.source]['executableLines'], 1)
        self.assertEqual(loaded['files'][self.source]['lines'], 100.0)
        self.assertTrue(floors.check_freshness(loaded, self.base)['ready'])
        # Fabricated executableLines=0 is rejected when --jacoco cross-check is supplied
        bad_incoming = self.measure(self.source, 100)
        bad_incoming['baselineReportSha256'] = hashlib.sha256(report.read_bytes()).hexdigest()
        bad_incoming['files'][self.source]['executableLines'] = 0
        bad_path = self.root / 'fabricated.json'
        policy.write_json(bad_path, bad_incoming)
        with self.assertRaisesRegex(ValueError, 'Fabricated executableLines'):
            policy.import_sources(manifest, bad_path, [self.source], allow_cleanroom_rebaseline=True, jacoco_xml=report)

    def test_a_measured_floor_is_the_share_the_checker_computes_from_the_same_report(self):
        self.policy['files'][self.source].update(lines=50, instructions=50, branches=50)
        manifest = self.migrate()
        exact = floors.percentage(11, 1)
        self.assertLess(exact, 91.67, 'rounded, the floor is more than what it was measured from')
        report = self.root / 'jacoco.xml'
        # Over an older lower floor; over its own rounding only when asked to; and never over a higher one.
        for covered, previous, correct, expected in ((11, None, False, exact), (11, 91.67, False, 91.67),
                                                     (11, 91.67, True, exact), (10, None, True, exact),
                                                     (11, 91.68, True, 91.68)):
            with self.subTest(covered=covered, previous=previous, correct=correct):
                if previous is not None:
                    self.import_source(manifest, self.source, self.measure(self.source, previous))
                    self.assertEqual(policy.load_policy(manifest)['files'][self.source]['branches'], previous)
                report.write_text('<report><package name="example"><sourcefile name="Guard.java">'
                                  f'<line nr="1" ci="1" mi="0" cb="{covered}" mb="{12 - covered}"/></sourcefile></package></report>')
                said = io.StringIO()
                with contextlib.redirect_stderr(said):
                    policy.measure_from_jacoco(manifest, report, [self.source], 'FAKE lane', correct_rounded_floors=correct)
                self.assertEqual(policy.load_policy(manifest)['files'][self.source]['branches'], expected)
                self.assertEqual('kept the branches floor 91.67' in said.getvalue(), previous == 91.67 and not correct)

    def test_an_exact_floor_is_kept_when_a_new_gap_rounds_to_it(self):
        self.policy['files'][self.source].update(lines=50, instructions=50, branches=50)
        manifest = self.migrate()
        self.import_source(manifest, self.source, self.measure(self.source, 90))
        report = self.root / 'jacoco.xml'
        report.write_text('<report><package name="example"><sourcefile name="Guard.java">'
                          '<line nr="1" ci="22499" mi="2501" cb="22499" mb="2501"/></sourcefile></package></report>')
        self.assertEqual(round(floors.percentage(22499, 2501), 2), 90)
        with contextlib.redirect_stderr(io.StringIO()):
            policy.measure_from_jacoco(manifest, report, [self.source], 'FAKE lane')
        measured = policy.load_policy(manifest)['files'][self.source]
        self.assertEqual((measured['instructions'], measured['branches']), (90, 90))

    def test_a_full_floor_is_not_the_rounding_of_a_share_just_below_it(self):
        self.policy['files'][self.source].update(lines=50, instructions=50, branches=50)
        manifest = self.migrate()
        self.import_source(manifest, self.source, self.measure(self.source, 100))
        report = self.root / 'jacoco.xml'
        report.write_text('<report><package name="example"><sourcefile name="Guard.java">'
                          '<line nr="1" ci="24999" mi="1" cb="24999" mb="1"/></sourcefile></package></report>')
        self.assertEqual(round(floors.percentage(24999, 1), 2), 100)
        policy.measure_from_jacoco(manifest, report, [self.source], 'FAKE lane', correct_rounded_floors=True)
        measured = policy.load_policy(manifest)['files'][self.source]
        self.assertEqual((measured['instructions'], measured['branches']), (100, 100))

