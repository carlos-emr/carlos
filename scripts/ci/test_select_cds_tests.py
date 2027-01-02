#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Exercise CDS selection against real Git changes without starting the CDS jobs."""
import importlib.util
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import unittest

DIRECTORY = Path(__file__).resolve().parent
ROOT = DIRECTORY.parents[1]
SPEC = importlib.util.spec_from_file_location('select_cds_tests', DIRECTORY / 'select-cds-tests.py')
SELECT = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(SELECT)
CDS = 'src/main/java/io/github/carlos_emr/carlos/demographic/cdsimport/service/Example.java'


class CdsSelectionTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        # CI may itself run under a Git hook; isolate the fixture's Git metadata.
        self.env = {key: value for key, value in os.environ.items()
                    if not key.startswith('GIT_')}
        self.git('init', '-q', '-b', 'release/2026.08')
        self.git('config', 'user.email', 'fixture@example.invalid')
        self.git('config', 'user.name', 'CDS selection fixture')
        self.write('README.md')
        self.write(CDS)
        self.base = self.save()

    def git(self, *args):
        return subprocess.check_output(['git', *args], cwd=self.root, env=self.env,
                                       stderr=subprocess.PIPE).decode().strip()

    def write(self, path, content='fixture\n'):
        target = self.root / path
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(content)

    def save(self):
        self.git('add', '.')
        self.git('commit', '-qm', 'fixture')
        return self.git('rev-parse', 'HEAD')

    def pr(self, branch='release/2026.08', base=None):
        return {'pull_request': {'base': {'ref': branch, 'sha': base or self.base},
                                 'head': {'sha': self.git('rev-parse', 'HEAD')}}}

    def selected(self, event_name, event):
        return SELECT.select(event_name, event, self.root)[0]

    def test_either_cds_changes_or_main_target_runs_tests(self):
        self.write('src/main/webapp/billing/unrelated.jsp')
        self.save()
        for branch in ('release/2026.08', 'develop', 'main'):
            with self.subTest(branch=branch, related=False):
                self.assertEqual(branch == 'main', self.selected('pull_request', self.pr(branch)))
        self.write(CDS, 'changed\n')
        self.save()
        for branch in ('release/2026.08', 'develop', 'main'):
            with self.subTest(branch=branch, related=True):
                self.assertTrue(self.selected('pull_request', self.pr(branch)))

    def test_retargeted_main_pr_runs_without_changed_files(self):
        event = self.pr('main')
        event.update(action='edited', changes={'base': {'ref': {'from': 'release/2026.08'}}})
        self.assertTrue(self.selected('pull_request', event))

    def test_target_branch_only_changes_do_not_select_unrelated_pr(self):
        self.git('checkout', '-qb', 'feature')
        self.write('README.md', 'feature\n')
        self.save()
        event = self.pr()
        self.git('checkout', '-q', 'release/2026.08')
        self.write(CDS, 'base branch change\n')
        event['pull_request']['base']['sha'] = self.save()
        self.assertFalse(self.selected('pull_request', event))

    def test_deleting_cds_source_runs_tests(self):
        (self.root / CDS).unlink()
        self.save()
        self.assertTrue(self.selected('pull_request', self.pr()))

    def test_rename_out_of_cds_scope_still_runs_tests(self):
        self.git('mv', CDS, 'renamed.java')
        self.save()
        self.assertTrue(self.selected('pull_request', self.pr()))

    def test_cds_change_after_more_than_300_unrelated_files_is_not_missed(self):
        for index in range(350):
            self.write(f'docs/unrelated-{index}.md')
        self.write(CDS, 'changed\n')
        self.save()
        self.assertTrue(self.selected('pull_request', self.pr()))

    def test_push_compares_every_commit_since_previous_head(self):
        self.write(CDS, 'changed\n')
        self.save()
        self.write('README.md', 'later unrelated commit\n')
        after = self.save()
        self.assertTrue(self.selected('push', {'before': self.base, 'after': after}))
        self.assertFalse(self.selected('push', {'before': self.git('rev-parse', 'HEAD^'), 'after': after}))

    def test_new_branch_and_existing_manual_runs_are_conservative(self):
        self.assertTrue(self.selected('push', {'before': '0' * 40, 'after': self.base}))
        self.assertTrue(self.selected('workflow_dispatch', {}))

    def test_missing_or_invalid_git_revision_cannot_silently_skip(self):
        event = self.pr()
        event['pull_request']['head']['sha'] = 'f' * 40
        with self.assertRaises(subprocess.CalledProcessError):
            self.selected('pull_request', event)
        event['pull_request']['head']['sha'] = '--output=unexpected'
        with self.assertRaises(ValueError):
            self.selected('pull_request', event)

    def test_cli_publishes_decision_and_summary(self):
        for name in ('select-cds-tests.py', 'cds-paths.txt', 'cds-coordinated-test-classes.json'):
            destination = self.root / 'scripts/ci' / name
            destination.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(DIRECTORY / name, destination)
        event = self.root / 'event.json'
        event.write_text(json.dumps(self.pr()))
        output, summary = self.root / 'output', self.root / 'summary'
        subprocess.run([sys.executable, str(self.root / 'scripts/ci/select-cds-tests.py')],
                       cwd=self.root, env={**self.env, 'GITHUB_EVENT_NAME': 'pull_request',
                           'GITHUB_EVENT_PATH': str(event), 'GITHUB_OUTPUT': str(output),
                           'GITHUB_STEP_SUMMARY': str(summary)}, check=True, capture_output=True)
        self.assertEqual('run-tests=false\n', output.read_text())
        self.assertIn('**skip**', summary.read_text())


class CdsWorkflowTest(unittest.TestCase):
    @staticmethod
    def workflow(name):
        return (ROOT / '.github/workflows' / f'cds-{name}.yml').read_text()

    def test_one_branch_decision_controls_all_functional_workflows(self):
        parent = self.workflow('change-detection')
        self.assertIn('types: [opened, synchronize, reopened, edited]', parent)
        self.assertIn("push:\n    branches: [main, 'release/**']", parent)
        self.assertEqual(1, parent.count('run: python3 scripts/ci/select-cds-tests.py'))
        self.assertIn("cancel-in-progress: ${{ github.event_name == 'pull_request' }}", parent)
        # Metadata edits neither replace the current PR run nor schedule another.
        retarget = "github.event.action != 'edited' || github.event.changes.base.ref.from != ''"
        self.assertIn(f'({retarget}) && github.event.pull_request.number || github.run_id', parent)
        self.assertIn('if: ' + retarget, parent)
        self.assertNotIn('workflow_dispatch:', parent)
        children = ['import-native', 'transfer', 'export-resources', 'export-installed']
        self.assertCountEqual(children, re.findall(
            r"    needs: changes\n    if: needs.changes.outputs.run-tests == 'true'\n"
            r"    uses: \./\.github/workflows/cds-([\w-]+)\.yml", parent))
        for name in children:
            with self.subTest(name=name):
                workflow = self.workflow(name)
                self.assertIn('  workflow_call:', workflow)
                self.assertNotIn('  pull_request:', workflow)
                self.assertNotIn('branches:', workflow)
                self.assertNotIn('cds-change-detection.yml', workflow)
                self.assertEqual(name != 'export-installed', '  workflow_dispatch:' in workflow)
                self.assertEqual(name == 'import-native', "  push:\n    tags: ['20*']" in workflow)

    def test_only_scheduled_and_tagged_candidates_run_all_installed_profiles(self):
        pin = (ROOT / 'debian/carlos-ctl.pin').read_text()
        expected = re.findall(r'^fallback=([a-f0-9]{40})$', pin, re.M)
        self.assertEqual(1, len(expected))
        for name, profiles in (
                ('import-performance', 'scaling, aggregate20, zip64, disk-reserve, disk-enospc'),
                ('export-performance', 'native-patients, native-charts, imported-patients, imported-charts')):
            with self.subTest(name=name):
                workflow = self.workflow(name)
                triggers = workflow.split('\non:\n')[1].split('\n\n')[0]
                self.assertCountEqual(['push', 'schedule'], re.findall(r'^  (\w+):', triggers, re.M))
                self.assertIn("  push:\n    tags: ['20*']", triggers)
                self.assertNotIn('branches:', triggers)
                self.assertIn('    - cron:', triggers)
                self.assertNotIn('cds-change-detection.yml', workflow)
                self.assertIn(f'profile: [{profiles}]', workflow)
                self.assertIn('fail-fast: false', workflow)
                cli = workflow.split('repository: carlos-emr/carlos-ctl\n')[1].split('path:')[0]
                self.assertEqual(expected, re.findall(r'^ +ref: (\S+)$', cli, re.M))


class CdsPathInventoryTest(unittest.TestCase):
    def test_shared_dependencies_and_cds_assets_are_selected(self):
        patterns = SELECT.related_paths()
        paths = [
            'src/main/java/io/github/carlos_emr/carlos/commn/model/Drug.java',
            'src/main/java/io/github/carlos_emr/carlos/form/engine/catalog/FormCatalog.java',
            'src/main/resources/native-forms/report.properties',
            'src/main/webapp/WEB-INF/jsp/form/engine/export-forms.jsp',
            'src/main/webapp/js/export-forms.js',
            'src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java',
            'src/main/java/io/github/carlos_emr/carlos/prescript/data/UniqueMedicationList.java',
            'src/main/java/io/github/carlos_emr/carlos/prescript/data/MedicationActivity.java',
            'src/main/java/io/github/carlos_emr/carlos/prescript/data/MedicationDisplay.java',
            'src/test/java/io/github/carlos_emr/carlos/prescript/data/RxUniquePrescriptionsUnitTest.java',
            'src/main/java/io/github/carlos_emr/carlos/prescript/util/DrugStrength.java',
            'src/main/java/io/github/carlos_emr/carlos/prescript/util/PrescriptionDispensingFooter.java',
            'src/main/java/io/github/carlos_emr/carlos/webserv/rest/to/model/MedicationDetails.java',
            'src/main/java/io/github/carlos_emr/carlos/utility/CarlosDataSource.java',
            'src/main/java/io/github/carlos_emr/carlos/report/data/QueryByExampleSqlValidator.java',
            'src/test/java/io/github/carlos_emr/carlos/report/data/QueryByExampleSqlValidatorUnitTest.java',
            'src/main/java/io/github/carlos_emr/carlos/eform/data/DatabaseAP.java',
            'src/main/java/io/github/carlos_emr/carlos/eform/data/EFormApConfig.java',
            'src/main/resources/oscar/eform/apconfig.xml',
            'scripts/build/GenerateJdbcRows.java',
            'scripts/build/GenerateSigCatalogue.java',
            'database/mysql/development-drugref.sql',
            'src/main/java/io/github/carlos_emr/carlos/prescript/sig/ProductCatalogue.java',
            'src/main/java/io/github/carlos_emr/carlos/prescript/sig/CourseRules.java',
            'src/main/resources/cds-import/schema/EMR_Data_Migration_Schema.xsd',
            'src/main/resources/spring_cds_export.xml',
            'src/main/webapp/WEB-INF/jsp/demographic/demographicImport.jsp',
            'src/main/webapp/js/demographic/cds-export.js',
            'src/test/resources/demographic/cds-import-all-categories.xml',
            'database/mysql/migration/common/V1.0.59.50__cds_preparation_payload_capacity.sql',
            'scripts/ci/cds-paths.txt', 'scripts/ci/cds-coordinated-test-classes.json',
            'scripts/ci/run-cds-native-tier.py', 'scripts/ci/compiled_classes.py',
            '.github/workflows/cds-change-detection.yml', '.github/actions/dev-container/action.yml',
            '.devcontainer/development/Dockerfile', 'debian/carlos-ctl.pin', 'pom.xml',
            # This shared test has no CDS identifier in its filename.
            'src/test/java/io/github/carlos_emr/carlos/app/contract/MutatorActionGetRejectionContractUnitTest.java',
        ]
        for path in paths:
            with self.subTest(path=path):
                self.assertTrue(SELECT.is_related(path, patterns))

    def test_unrelated_application_docs_and_ci_changes_are_skipped(self):
        for path in ('README.md', 'docs/release-process.md', 'src/main/webapp/billing/invoice.jsp',
                     'src/main/java/io/github/carlos_emr/carlos/billing/BillingController.java',
                     'src/main/resources/billing_invoice_email.properties',
                     'scripts/ci/report-codefactor-findings.py', '.github/workflows/pmd.yml'):
            with self.subTest(path=path):
                self.assertFalse(SELECT.is_related(path, SELECT.related_paths()))

    def test_local_java_dependencies_imported_by_cds_engines_remain_selected(self):
        source_root = ROOT / 'src/main/java'
        patterns = SELECT.related_paths()
        for component in ('cds', 'cdsimport', 'cdsexport'):
            for source in source_root.glob('**/demographic/' + component + '/**/*.java'):
                for name in re.findall(r'^import\s+(?:static\s+)?([\w.]+);', source.read_text(), re.M):
                    path = source_root / (name.replace('.', '/') + '.java')
                    if path.is_file():
                        with self.subTest(dependency=str(path.relative_to(ROOT))):
                            self.assertTrue(SELECT.is_related(str(path.relative_to(ROOT)), patterns))


if __name__ == '__main__':
    unittest.main()
