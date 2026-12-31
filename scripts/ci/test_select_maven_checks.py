# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Regression checks for Java selection, release calls and the required tests status."""
import os
from pathlib import Path
import subprocess
import tempfile
import textwrap
import unittest

import select_maven_checks as checks


ROOT = Path(__file__).resolve().parents[2]
WORKFLOW = (ROOT / '.github/workflows/maven-project.yml').read_text()


class MavenSelectionTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)
        self.git('init', '-q')
        self.git('config', 'user.name', 'CI fixture')
        self.git('config', 'user.email', 'test@example.invalid')
        self.write('docs/old guide.doc')
        self.write('src/main/resources/label.xml')
        self.base = self.commit()

    def git(self, *args):
        return subprocess.check_output(['git', *args], cwd=self.root, text=True).strip()

    def write(self, name):
        path = self.root / name
        path.parent.mkdir(exist_ok=True, parents=True)
        path.write_text('fixture')

    def commit(self):
        self.git('add', '.')
        self.git('commit', '-qm', 'fixture')
        return self.git('rev-parse', 'HEAD')

    def test_docs_only_including_deletions(self):
        self.git('rm', 'docs/old guide.doc')
        self.write('README.md')
        self.write('docs/README.md')
        self.commit()
        self.assertEqual((False, False), checks.select(self.base, self.root))

    def test_code_after_more_than_300_docs_runs_java_without_fonts(self):
        for i in range(310):
            self.write(f'docs/file-{i}.md')
        self.write('src/main/java/Example.java')
        self.commit()
        self.assertEqual((True, False), checks.select(self.base, self.root))

    def test_rename_from_rendering_to_documentation_still_runs_both(self):
        self.git('mv', 'src/main/resources/label.xml', 'docs/file.md')
        self.commit()
        self.assertEqual((True, True), checks.select(self.base, self.root))

    def test_empty_diff_new_branch_and_missing_base_are_conservative(self):
        for base in (self.base, '', '0' * 40, 'f' * 40):
            self.assertEqual((True, True), checks.select(base, self.root))

    def test_executable_docs_and_data_are_checked(self):
        for path in ('docs/sig-parser.md', 'docs/ereferral-workqueue.md',
                     'docs/native-forms/spec/operations.md', 'docs/postman-rest-collection.json',
                     'docs/security/cleanroom/README.md', 'docs/testing/coverage-floor-policy.md',
                     'src/main/resources/README.md'):
            self.assertFalse(checks.documentation(path), path)

    def test_font_matrix_covers_its_default_tests_and_inputs(self):
        harness = (ROOT / 'scripts/check-report-fonts.sh').read_text()
        classes = harness.split('REPORT_FONT_TESTS:-')[1].split('}')[0].split(',')
        for path in (['src/test/java/' + name + '.java' for name in classes] + [
                'scripts/check-report-fonts.sh', 'scripts/fonts/TallLineFont.java',
                'src/main/resources/Addresslabel.xml', 'src/main/resources/fonts/example.ttf',
                'src/main/resources/labDaySheet.xml', 'src/main/resources/invoice.jrxml',
                'src/main/java/commn/printing/Font.java', 'src/test/resources/htmlpdf/fixture.html',
                'pom.xml', 'dependencies-lock.json', '.devcontainer/development/Dockerfile']):
            self.assertTrue(checks.rendering(path), path)


class MavenWorkflowTest(unittest.TestCase):
    def test_only_expected_skips_can_pass_the_tests_gate(self):
        gate = WORKFLOW.split('\n  tests:\n')[1].split('\n  report-fonts:\n')[0]
        self.assertIn("github.event_name == 'pull_request' || inputs.ref != ''", gate)
        script = textwrap.dedent(gate.split('run: |\n')[1])
        for selection, java, fonts, h2, matrix, passes in (
                ('success', 'true', 'true', 'success', 'success', True),
                ('success', 'true', 'false', 'success', 'skipped', True),
                ('success', 'false', 'false', 'skipped', 'skipped', True),
                ('failure', 'false', 'false', 'skipped', 'skipped', False),
                ('success', 'true', 'true', 'success', 'skipped', False),
                ('success', 'true', 'true', 'success', 'failure', False),
                ('success', 'true', 'false', 'failure', 'skipped', False),
                ('success', 'true', 'false', 'skipped', 'skipped', False)):
            with self.subTest(selection=selection, java=java, fonts=fonts, h2=h2, matrix=matrix):
                env = dict(os.environ, SELECTION=selection, JAVA=java, FONTS=fonts,
                           H2_RESULT=h2, FONT_RESULT=matrix)
                result = subprocess.run(['bash', '-ec', script], env=env, capture_output=True)
                self.assertEqual(passes, result.returncode == 0, result.stderr)

    def test_tag_is_checked_once_by_the_release_caller(self):
        self.assertNotIn('tags:', WORKFLOW.split('jobs:')[0])
        step = WORKFLOW.split('id: select\n')[1].split('\n  build:')[0]
        with tempfile.TemporaryDirectory() as folder:
            output = Path(folder) / 'output'
            env = dict(os.environ, RELEASE_REF='refs/tags/2026.08.0', GITHUB_OUTPUT=str(output))
            subprocess.run(['bash', '-ec', textwrap.dedent(step.split('run: |\n')[1])],
                           cwd=folder, env=env, check=True)
            self.assertEqual(['java=true', 'fonts=true'], output.read_text().splitlines())

    def test_only_the_successful_h2_job_supplies_sonar_coverage(self):
        self.assertIn('coverage-artifact-id: ${{ steps.upload-coverage.outputs.artifact-id }}', WORKFLOW)
        sonar = WORKFLOW.split('\n  sonar:\n')[1].split('\n  tests:\n')[0]
        self.assertIn('needs: tests-h2', sonar)
        self.assertIn('uses: ./.github/workflows/sonarcloud.yml', sonar)
        self.assertIn('coverage-artifact-id: ${{ needs.tests-h2.outputs.coverage-artifact-id }}', sonar)
        self.assertIn("inputs.ref == ''", sonar)
        self.assertIn('github.event.pull_request.head.repo.full_name == github.repository', sonar)
        self.assertNotIn('always()', sonar)
