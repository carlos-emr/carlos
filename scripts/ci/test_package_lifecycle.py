# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
import base64
import copy
import hashlib
import importlib.util
import json
import os
import signal
import runpy
import sys
from pathlib import Path
import tempfile
import subprocess
from types import SimpleNamespace
import unittest
import zipfile
from unittest.mock import patch

import release_verification as gate
from junit_evidence import EvidenceError
from lifecycle_baselines import BASELINE_TAGS
from o19_package_lifecycle import (OSCAR_COMMIT, contract_digest, fixture_resume_flags, pre_copy_state,
                                   require_candidate_packages, require_drugref_deferral, resumed_migrations_match, shipped_migrations)
from package_lifecycle import RESUME_ASSERTIONS, CELL_ASSERTIONS, validate_config, validate_inventory, require_checkout_playwright


class PackageLifecycleTest(unittest.TestCase):
    def test_prebuilt_war_requires_both_phone_entry_points_and_exact_inputs(self):
        exporter = runpy.run_path(str(gate.ROOT / 'scripts/schema-contract.py'))
        verify = exporter['verify_phone_payload']
        classes = 'WEB-INF/classes/'
        package = classes + 'io/github/carlos_emr/carlos/phone/conversion/'
        cli = package + 'PhoneNumberConversionCli.class'
        converter = package + 'PhoneNumberConversion.class'
        migration = classes + exporter['PHONE_SCRIPT'].replace('.', '/') + '.class'
        corrections = classes + 'phone/public-source-corrections.json'
        jar = 'WEB-INF/lib/libphonenumber-1.jar'
        entries = {key: b'\xca\xfe\xba\xbe' for key in (cli, converter, migration)}
        entries.update({corrections: b'[]', jar: b'locked metadata'})
        digest = base64.b64encode(hashlib.sha512(entries[jar]).digest()).decode()
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            fixture = root / 'scripts/fixtures/phone/public-source-corrections.json'
            fixture.parent.mkdir(parents=True)
            fixture.write_bytes(entries[corrections])
            (root / 'dependencies-lock.json').write_text(json.dumps({'dependencies': [
                {'artifactId': 'libphonenumber', 'version': '1', 'integrity': 'sha512:' + digest}]}))
            with patch.dict(verify.__globals__, ROOT=root):
                for missing in (None, *entries):
                    with self.subTest(missing=missing), zipfile.ZipFile(root / 'candidate.war', 'w') as archive:
                        for name, value in entries.items():
                            if name != missing:
                                archive.writestr(name, value)
                        if missing is None:
                            verify(archive)
                        else:
                            with self.assertRaises(SystemExit):
                                verify(archive)
                for changed in (corrections, jar):
                    with self.subTest(changed=changed), zipfile.ZipFile(root / 'candidate.war', 'w') as archive:
                        for name, value in entries.items():
                            archive.writestr(name, b'stale' if name == changed else value)
                        with self.assertRaises(SystemExit):
                            verify(archive)

    def test_packaged_recovery_pairs_cover_every_published_and_the_current_physical_contracts(self):
        """An import staged on a published release resumes after the upgrade only through its own entry."""
        root = gate.ROOT / 'database/mysql/schema-contract'
        # Canonical (contract, migrations) hashes of the published EMR packages. Beta 12 ships beta 11's contracts.
        published = {
            '2026.08.0-beta10': {
                'on': ('c91172a797fc9d165bdd62d752e4f7c7fae16d04d7513e06e90c1fa8998b62b2',
                       'ba49a0e2626cf0269fc5580d459b9e8c006fa07982ca445b24d3b587beb7333a'),
                'bc': ('a5438cc9634b67f12c7f532a78661e0c3d115254e50d3e902b1f20d6d9b74087',
                       '0968ccc83d52bd44949c70eb6dad02b110ad8b655945834e590963f100a69147')},
            '2026.08.0-beta11': {
                'on': ('9b7ba27106b7512b529858014672a38fa81eb9e73781bb3713274e7cae2f139c',
                       'e36cc24fcb991c671b5e9ee0a2518f9c7c959028a7a6fb067d697e144655e20c'),
                'bc': ('1f2a2aae557bd2f31cfba7e10e1b11e934a26e658c5e02efe013bf93f7f6657d',
                       'd11c3bb609d8591ccbae16a9cc55b76b4f7d86970edd8ada71113b94f05db583')},
        }
        # Recording a release's migrations here brings its contracts into this check too.
        recorded = list(dict.fromkeys(
            line.split()[0] for line in (gate.ROOT / 'scripts/flyway-released-migrations.txt').read_text().splitlines()
            if line and not line.startswith(('#', 'floor '))))
        self.assertEqual(recorded[recorded.index('2026.08.0-beta10'):], list(published),
                         'add the contract of the release, and its entries in o19-pre-copy-transitions.json')
        transitions = json.loads((root / 'o19-pre-copy-transitions.json').read_text())
        migration_digest = runpy.run_path(str(gate.ROOT / 'scripts/schema-contract.py'))['migration_digest']
        for province in ('on', 'bc'):
            # Even a SQL-only edit that preserves the physical tables changes the migration digest.
            contract = root / (province + '.json')
            self.assertEqual(json.loads(contract.read_text())['migration_sha256'], migration_digest(province))
            target = contract_digest(contract)
            for release, contracts in published.items():
                with self.subTest(province=province, release=release):
                    previous, migrations = contracts[province]
                    self.assertEqual([step for step in transitions if step['province'] == province
                                      and step['from_contract_sha256'] == previous],
                                     [{'province': province, 'from_contract_sha256': previous,
                                       'from_migrations_sha256': migrations, 'to_contract_sha256': target}])

    def test_fresh_history_requires_the_exact_successful_java_phone_migration(self):
        exporter = runpy.run_path(str(gate.ROOT / 'scripts/schema-contract.py'))
        scripts = [path for area in ('common', 'on')
                   for path in (gate.ROOT / 'database/mysql/migration' / area).glob('V*.sql')]
        history = [f"{path.name[1:].split('__')[0]}\tSQL\t{path.name}\t1" for path in scripts]
        java = "1.0.59.72\tJDBC\tdb.migration.common.V1_0_59_72__Convert_phone_numbers\t1"
        exporter['validate_history'](history + [java], 'on')
        for bad in ([], [java, java], [java[:-1] + '0'], [java.replace('72', '73')],
                    [java.replace('JDBC', 'SQL')], [java.replace('Convert', 'Rename')]):
            with self.assertRaises(ValueError):
                exporter['validate_history'](history + bad, 'on')

    def test_resume_requires_all_new_packaged_migrations_and_the_original_history(self):
        previous = ['1', '1.0.1', '1.0.59.62']
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            for area in ('common', 'on', 'bc'):
                directory = root / 'migration' / area
                directory.mkdir(parents=True)
                (directory / ('V1__baseline.sql' if area == 'common' else 'V1.0.1__province.sql')).touch()
            (root / 'migration' / 'common' / 'V1.0.59.62__existing.sql').touch()
            with patch('o19_package_lifecycle.SCHEMA', root / 'contracts'):
                old = shipped_migrations('on')
                for area, version in [('common', '1.0.59.65'), ('common', '1.0.59.100'), ('on', '1.0.59.64')]:
                    (root / 'migration' / area / ('V' + version + '__fixture.sql')).touch()
                (root / 'migration' / 'common' / 'V1_0_59_72__Convert_phone_numbers.java').touch()
                for province, added in [('on', ['1.0.59.64', '1.0.59.65', '1.0.59.72', '1.0.59.100']),
                                        ('bc', ['1.0.59.65', '1.0.59.72', '1.0.59.100'])]:
                    new = shipped_migrations(province)
                    self.assertTrue(resumed_migrations_match(previous, previous + added, old, new))
                    for incorrect in (previous + added[:-1], previous + added[::-1], previous[1:] + added,
                                      previous + added + added[-1:]):
                        self.assertFalse(resumed_migrations_match(previous, incorrect, old, new))
                    self.assertFalse(resumed_migrations_match(previous, previous + added, old, new - old))
                (root / 'migration' / 'bc' / 'V1.0.1__province.sql').unlink()
                with self.assertRaisesRegex(EvidenceError, 'bc Flyway migrations'):
                    shipped_migrations('bc')

    def test_fresh_package_database_accepts_a_never_installed_app_and_rejects_residue_or_query_errors(self):
        spec = importlib.util.spec_from_file_location('fresh_cell', Path(__file__).with_name('run-package-lifecycle-cell.py'))
        cell = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(cell)
        with patch.object(cell.subprocess, 'check_output') as query:
            query.return_value = 'base-files\tinstalled\n'
            cell.require_fresh_package_database()
            query.assert_called_once_with(['dpkg-query', '-W', '-f=${Package}\t${db:Status-Status}\n'],
                                          text=True, timeout=20)
            for package, state in [('carlos-emr', 'installed'), ('carlos-emr-drugref', 'unpacked'),
                                   ('carlos-ctl', 'config-files')]:
                with self.subTest(package=package, state=state):
                    query.return_value = f'base-files\tinstalled\n{package}\t{state}\n'
                    with self.assertRaisesRegex(EvidenceError, 'CARLOS package state'):
                        cell.require_fresh_package_database()
            query.return_value = ''
            with self.assertRaisesRegex(EvidenceError, 'verify the Ubuntu package database'):
                cell.require_fresh_package_database()
            query.side_effect = subprocess.CalledProcessError(2, 'dpkg-query')
            with self.assertRaises(subprocess.CalledProcessError):
                cell.require_fresh_package_database()

    def run_stubbed_clean_cell(self, root, *, change_cli=False, cell_error=False, invalid_image=False,
                              profile_exit=0, commands=None):
        spec = importlib.util.spec_from_file_location('lifecycle_controller', Path(__file__).with_name('run-package-lifecycle.py'))
        host = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(host)
        evidence = root / 'evidence'
        evidence.mkdir(mode=0o700)
        output = evidence / 'result.json'
        packages = {}
        for key, filename in [('emr', 'carlos-emr_test.deb'), ('drugref', 'carlos-emr-drugref_test.deb'),
                              ('ctl', 'carlos-ctl_test.deb')]:
            path = root / filename
            path.write_text(filename)
            packages[key] = {'path': str(path), 'sha256': gate.digest(path)}
        assets = [{'name': Path(row['path']).name, 'sha256': row['sha256']} for row in packages.values()]
        baselines = [{'tag': tag, 'assets': assets} for tag in host.BASELINE_TAGS.values()]
        candidate_cli = root / 'candidate-ctl.deb'
        candidate_cli.write_text('candidate cli')
        target = {**packages, 'ctl': {'path': str(candidate_cli), 'sha256': gate.digest(candidate_cli)}}
        image = 'sha256:' + 'a' * 64
        config = root / 'config.json'
        gate.write_json(config, {'runtimeImage': image, 'caFile': str(root / 'ca.pem'),
            'browserDirectory': str(root), 'packages': {'target': target, **dict.fromkeys(host.BASELINE_TAGS.values(), packages)}})
        for name in ('ca.pem', 'chrome', 'candidate.war'):
            (root / name).write_text(name)

        def docker(operation, *args, **kwargs):
            if commands is not None:
                commands.append((operation, *args))
            if operation == 'image':
                return 'invalid docker response' if invalid_image else json.dumps([{'Id': image}])
            if operation == 'exec' and '/source/scripts/ci/prepare-container-securityfs.sh' in args:
                return profile_exit
            if operation == 'exec' and 'scripts/ci/run-package-lifecycle-cell.py' in args:
                if cell_error:
                    raise RuntimeError('private command detail')
                gate.write_json(evidence / 'clean/cell.json', {'role': 'clean'})
            if operation == 'rm' and change_cli:
                candidate_cli.write_text('changed during the run')
            return 0

        argv = ['controller', '--profile', 'ON', '--role', 'clean', '--artifact', str(root / 'candidate.war'),
                '--output', str(output)]
        env = {'CARLOS_DISPOSABLE_HOST': 'true', 'EXCLUSIVE': '1', 'CARLOS_PACKAGE_LIFECYCLE_CONFIG': str(config)}
        with patch.object(sys, 'argv', argv), patch.dict(os.environ, env), patch.object(os, 'umask'), \
                patch.object(gate, 'source_identity', return_value={'clean': True}), \
                patch.object(host, 'require_checkout_playwright'), \
                patch.object(host, 'required_baselines', return_value=baselines), \
                patch.object(host, 'candidate_cli', return_value=target['ctl']), \
                patch.object(host, 'modsecurity_versions', return_value={}), \
                patch.object(host, 'docker', side_effect=docker), \
                patch.object(subprocess, 'run', return_value=SimpleNamespace(returncode=0)), \
                patch.object(host, 'stop_failed_cell', return_value=True), patch.object(host, 'validate_inventory'):
            code = host.run_lifecycle()
        return code, gate.read_json(output)

    def test_completed_cell_accepts_unchanged_package_inputs(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            code, result = self.run_stubbed_clean_cell(root)
            self.assertEqual(code, 0)
            self.assertIs(result['assertions']['complete-lifecycle-core'], True)
            self.assertIn('clean/cell.json', [row['path'] for row in result['inputs']])
            self.assertFalse((root / 'evidence/lifecycle-failure.json').exists())

    def test_renderer_policy_is_prepared_in_the_owned_cell_before_installation(self):
        for status in (0, 1):
            with self.subTest(preparation_exit=status), tempfile.TemporaryDirectory() as temporary:
                root = Path(temporary)
                calls = []
                code, result = self.run_stubbed_clean_cell(root, profile_exit=status, commands=calls)
                ready, = [cmd for cmd in calls if 'is-system-running' in cmd]
                name = ready[1]
                prepare = ('exec', '-e', 'CARLOS_DISPOSABLE_HOST=true', name,
                           'bash', '/source/scripts/ci/prepare-container-securityfs.sh')
                self.assertIn(prepare, calls)
                self.assertLess(calls.index(ready), calls.index(prepare))
                installs = [cmd for cmd in calls if 'scripts/ci/run-package-lifecycle-cell.py' in cmd]
                self.assertEqual(code, status)
                self.assertEqual(result['assertions']['complete-lifecycle-core'], status == 0)
                if status == 0:
                    install, = installs
                    self.assertIn(name, install)
                    self.assertLess(calls.index(prepare), calls.index(install))
                else:
                    self.assertEqual(installs, [])
                    failure = gate.read_json(root / 'evidence/lifecycle.json')
                    self.assertIn('renderer', failure['failureReason'])
                    self.assertEqual(failure['reconciliation']['container'], name)

    def test_completed_cell_rejects_changed_cli_bytes(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            code, result = self.run_stubbed_clean_cell(root, change_cli=True)
            self.assertEqual(code, 1)
            self.assertIs(result['assertions']['complete-lifecycle-core'], False)
            failure = root / 'evidence/lifecycle-failure.json'
            self.assertEqual(result['inputs'], [{'path': failure.name, 'sha256': gate.digest(failure)}])
            record = gate.read_json(failure)
            self.assertEqual(record['failureType'], 'EvidenceError')
            self.assertIn('differs from its pin', record['failureReason'])

    def test_unexpected_controller_failure_records_location_without_private_command_details(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            code, result = self.run_stubbed_clean_cell(root, cell_error=True)
            self.assertEqual(code, 1)
            self.assertIs(result['assertions']['complete-lifecycle-core'], False)
            failure = gate.read_json(root / 'evidence/lifecycle.json')
            self.assertEqual(failure['failureType'], 'RuntimeError')
            self.assertRegex(failure['failureReason'], r'run-package-lifecycle\.py:\d+')
            self.assertNotIn('private command detail', failure['failureReason'])

    def test_preflight_failure_writes_a_failed_receipt_before_creating_cells(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            code, result = self.run_stubbed_clean_cell(root, invalid_image=True)
            self.assertEqual(code, 1)
            self.assertIs(result['assertions']['complete-lifecycle-core'], False)
            failure = gate.read_json(root / 'evidence/lifecycle.json')
            self.assertEqual(failure['cells'], [])
            self.assertEqual(failure['failureType'], 'JSONDecodeError')
            self.assertRegex(failure['failureReason'], r'run-package-lifecycle\.py:\d+')

    def test_cell_uses_verified_private_bytes_after_a_host_input_changes(self):
        spec = importlib.util.spec_from_file_location('lifecycle_cell_inputs', Path(__file__).with_name('run-package-lifecycle-cell.py'))
        cell = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(cell)
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            original = root / 'host-file'
            original.write_bytes(b'reviewed')
            row = {'path': str(original), 'sha256': gate.digest(original)}
            packages = {name: dict(row) for name in ('ctl', 'emr', 'drugref')}
            context = {'war': dict(row), 'target': packages, 'baseline': copy.deepcopy(packages)}
            previous = copy.deepcopy(context)
            data = root / 'private'
            data.mkdir()
            cell.copy_verified_inputs(context, data)
            original.write_bytes(b'changed')
            for retained in [context['war'], *context['target'].values(), *context['baseline'].values()]:
                self.assertEqual(Path(retained['path']).read_bytes(), b'reviewed')
                self.assertEqual(Path(retained['path']).parent, data)
            other = root / 'retry'
            other.mkdir()
            with self.assertRaisesRegex(EvidenceError, 'differs from its pin'):
                cell.copy_verified_inputs(previous, other)

    def test_candidate_cli_pin_does_not_replace_any_predecessor_package(self):
        import importlib.util
        from lifecycle_baselines import candidate_cli, required_baselines
        spec = importlib.util.spec_from_file_location('lifecycle_cli_inputs', Path(__file__).with_name('run-package-lifecycle.py'))
        host = importlib.util.module_from_spec(spec); spec.loader.exec_module(host)
        pins = gate.read_json(gate.ROOT / 'docs/testing/release-2026.08-lifecycle-baselines.json')
        baselines = required_baselines(pins); target = candidate_cli(pins)
        packages = {'target': {'ctl': {'path': 'candidate-ctl.deb', 'sha256': target['sha256']}}}
        for row in baselines:
            packages[row['tag']] = {name: {'path': name + '.deb', 'sha256': next(
                asset['sha256'] for asset in row['assets'] if asset['name'].startswith(prefix))}
                for name, prefix in [('emr', 'carlos-emr_'), ('drugref', 'carlos-emr-drugref_'), ('ctl', 'carlos-ctl_')]}
        config = {'packages': packages}
        with patch.object(host, 'checked_file'):
            host.package_inputs(config, baselines, target)
            stale = copy.deepcopy(config)
            stale['packages']['target']['ctl'] = copy.deepcopy(packages[baselines[0]['tag']]['ctl'])
            with self.assertRaisesRegex(EvidenceError, 'target CLI'): host.package_inputs(stale, baselines, target)
            replaced = copy.deepcopy(config)
            replaced['packages'][baselines[0]['tag']]['ctl'] = copy.deepcopy(packages['target']['ctl'])
            with self.assertRaisesRegex(EvidenceError, 'predecessor'): host.package_inputs(replaced, baselines, target)

    def test_fault_adapter_budget_includes_both_restarts_and_the_browser_suite(self):
        import importlib.util
        spec = importlib.util.spec_from_file_location('lifecycle_budget', Path(__file__).with_name('run-package-lifecycle-cell.py'))
        cell = importlib.util.module_from_spec(spec); spec.loader.exec_module(cell)
        budgets = []
        with tempfile.TemporaryDirectory() as temporary, patch.object(cell, 'OUTPUT', Path(temporary)), \
                patch.object(cell, 'run', side_effect=lambda command, *args, **kwargs: budgets.append((command, kwargs['timeout']))), \
                patch.object(cell.gate, 'browser_results', return_value={'ready': True}):
            for selection in (None, ['error-sanitization'], cell.BASELINE_READ_ONLY):
                cell.smoke({'CARLOS_SUITE_PROVINCE': 'ON'}, 'budget', selection)
        for command, seconds in budgets[:2]:
            self.assertEqual(command[:2], ['node', 'scripts/run-playwright-suite.js'])
            self.assertNotIn('scripts/ci/run-installed-error-sanitization.py', command)
            self.assertGreaterEqual(seconds, 2 * (120 + 420) + 60 + 40 + 600)
        self.assertNotIn('scripts/ci/run-installed-error-sanitization.py', budgets[2][0])
        self.assertEqual(budgets[2][1], 600)

    def test_installer_wrapper_preserves_existing_files_and_rejects_symlinked_ancestors(self):
        import importlib.util
        spec = importlib.util.spec_from_file_location('lifecycle_wrapper', Path(__file__).with_name('run-package-lifecycle-cell.py'))
        cell = importlib.util.module_from_spec(spec); spec.loader.exec_module(cell)
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary).resolve()
            for name, existing in [('created', False), ('existing', True)]:
                wrapper = root / name / 'lib/install.sh'
                if existing: wrapper.parent.mkdir(parents=True)
                cell.write_installer_wrapper(wrapper, ['true'])
                self.assertEqual(wrapper.stat().st_mode & 0o777, 0o700)
                original = wrapper.read_bytes()
                with self.assertRaisesRegex(EvidenceError, 'occupied'):
                    cell.write_installer_wrapper(wrapper, ['false'])
                self.assertEqual(wrapper.read_bytes(), original)
            foreign = root / 'foreign'; foreign.mkdir()
            sentinel = foreign / 'install.sh'; sentinel.write_text('FAKE unrelated wrapper')
            linked = root / 'linked'; linked.symlink_to(foreign, target_is_directory=True)
            for wrapper in (linked / 'install.sh', linked / 'new/lib/install.sh'):
                with self.assertRaisesRegex(EvidenceError, 'parent'):
                    cell.write_installer_wrapper(wrapper, ['false'])
                self.assertEqual(sentinel.read_text(), 'FAKE unrelated wrapper')
                self.assertEqual(list(foreign.iterdir()), [sentinel])
            wrapper_link = root / 'install-link.sh'; wrapper_link.symlink_to(sentinel)
            with self.assertRaisesRegex(EvidenceError, 'occupied'):
                cell.write_installer_wrapper(wrapper_link, ['false'])
            self.assertTrue(wrapper_link.is_symlink())
            self.assertEqual(sentinel.read_text(), 'FAKE unrelated wrapper')

    def test_read_only_selection_reaches_each_real_browser_check_in_both_provinces(self):
        import importlib.util
        spec = importlib.util.spec_from_file_location('lifecycle_selection', Path(__file__).with_name('run-package-lifecycle-cell.py'))
        cell = importlib.util.module_from_spec(spec); spec.loader.exec_module(cell)
        self.assertEqual(set(cell.BASELINE_READ_ONLY), {'application-health-routes', 'drug-search', 'schedule-links'})
        manifest = {row['name']: row for row in gate.read_json(gate.ROOT / 'scripts/playwright-suite.json')['checks']}
        self.assertEqual(manifest['application-health-routes']['tiers'], ['core'])
        self.assertFalse(manifest['application-health'].get('manual'))
        self.assertIn('smoke', manifest['application-health']['tiers'])

        def list_actual_selection(command, *_args, **_kwargs):
            listed = subprocess.run([*command, '--list'], cwd=gate.ROOT,
                capture_output=True, text=True, timeout=15)
            self.assertEqual(listed.returncode, 0, listed.stderr)
            self.assertEqual({line.split()[0] for line in listed.stdout.splitlines()},
                             set(cell.BASELINE_READ_ONLY))
        with tempfile.TemporaryDirectory() as temporary, patch.object(cell, 'OUTPUT', Path(temporary)), \
                patch.object(cell, 'run', side_effect=list_actual_selection), \
                patch.object(cell.gate, 'browser_results', return_value={'ready': True}):
            for province in ('ON', 'BC'):
                with self.subTest(province=province):
                    cell.smoke({'CARLOS_SUITE_PROVINCE': province}, 'client-before', cell.BASELINE_READ_ONLY)

    def test_local_playwright_is_required_and_loadable_before_installation(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary) / 'checkout'; root.mkdir()
            packages = {'node_modules/' + name: {'version': '1.0.0'} for name in ('playwright', 'playwright-core')}
            gate.write_json(root / 'package-lock.json', {'packages': packages})
            global_modules = root.parent / 'node_modules'
            for name in ('playwright', 'playwright-core'):
                (global_modules / name).mkdir(parents=True)
                gate.write_json(global_modules / name / 'package.json', {'version': '1.0.0'})
            with patch('package_lifecycle.subprocess.run') as run:
                with self.assertRaises(EvidenceError): require_checkout_playwright(root, gate.read_json)
                run.assert_not_called()
            for name in ('playwright', 'playwright-core'):
                directory = root / 'node_modules' / name; directory.mkdir(parents=True)
                gate.write_json(directory / 'package.json', {'version': '1.0.0'})
                (directory / 'index.js').write_text('module.exports = {};')
            gate.write_json(root / 'node_modules/playwright-core/browsers.json',
                {'browsers': [{'name': 'chromium', 'browserVersion': '149.0.7827.55'}]})
            require_checkout_playwright(root, gate.read_json)
            (root / 'node_modules/playwright/index.js').write_text("require('./FAKE-missing-dependency');")
            with self.assertRaisesRegex(EvidenceError, 'cannot load'):
                require_checkout_playwright(root, gate.read_json)
            (root / 'node_modules/playwright-core/package.json').write_text('{"version":"2.0.0"}')
            with patch('package_lifecycle.subprocess.run') as run:
                with self.assertRaisesRegex(EvidenceError, 'match its lock'):
                    require_checkout_playwright(root, gate.read_json)
                run.assert_not_called()

    def test_clean_cell_must_match_configured_package_even_with_identical_war_binding(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary); source, document = self.fixture(root)
            row = next(row for row in document['cells'] if row['role'] == 'clean')
            path = root / row['path']; cell = gate.read_json(path)
            cell['initialDeployment']['packageSha256'] = '0' * 64
            path.write_text(json.dumps(cell)); row['sha256'] = gate.digest(path)
            with self.assertRaisesRegex(EvidenceError, 'installed candidate'):
                self.validate(root, source, document)
            document['targetPackageSha256'] = '0' * 64
            with self.assertRaisesRegex(EvidenceError, 'target package'):
                self.validate(root, source, document)
    def test_independent_role_receipts_cannot_omit_another_required_global_baseline(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary); source, document = self.fixture(root)
            document['cells'] = [row for row in document['cells'] if row['role'] == 'main']
            document['requestedRoles'] = ['main']
            gate.write_json(root / 'selected-lifecycle.json', document)
            # The normal lifecycle.json file is part of the installed-byte binding.
            (root / 'lifecycle.json').write_text(json.dumps(document))
            validate_inventory(document, source, 'ON', 'c' * 64, root, gate.read_json, gate.digest, ['main'], target_package_hash='d' * 64)
            with self.assertRaises(EvidenceError):
                validate_inventory(document, source, 'ON', 'c' * 64, root, gate.read_json, gate.digest, ['historical'], target_package_hash='d' * 64)
            path = root / 'plan.json'
            for required in ('package-beta5-upgrade', 'package-beta8-upgrade', 'package-beta10-upgrade', 'package-beta10-o19-resume'):
                plan = gate.read_json(gate.DEFAULT_PLAN)
                plan['checks'] = [row for row in plan['checks'] if row['id'] != required]
                path.write_text(json.dumps(plan))
                with self.assertRaisesRegex(EvidenceError, 'independent clean/main/historical/previous'):
                    gate.load_plan(path)
            plan = gate.read_json(gate.DEFAULT_PLAN)
            next(row for row in plan['checks'] if row['id'] == 'package-main-upgrade')['profiles'] = ['ON']
            path.write_text(json.dumps(plan))
            with self.assertRaisesRegex(EvidenceError, 'required on ON and BC'):
                gate.load_plan(path)

    def test_passing_read_only_clients_cannot_hide_a_clinical_value_change(self):
        import importlib.util
        spec = importlib.util.spec_from_file_location('lifecycle_cell', Path(__file__).with_name('run-package-lifecycle-cell.py'))
        cell = importlib.util.module_from_spec(spec); spec.loader.exec_module(cell)
        with tempfile.TemporaryDirectory() as temporary, patch.object(cell, 'OUTPUT', Path(temporary)), \
                patch.object(cell, 'smoke'), patch.object(cell.state, 'stored_files', return_value={}), \
                patch.object(cell.state, 'encryption_key', return_value='a' * 64), \
                patch.object(cell.state, 'clinical_state', side_effect=[
                    {'records': {'rows': 1, 'dataSha256': 'a' * 64}},
                    {'records': {'rows': 1, 'dataSha256': 'b' * 64}}]):
            with self.assertRaisesRegex(EvidenceError, 'Read-only package baseline changed'):
                cell.read_only({}, 'synthetic-read-only')
            self.assertTrue((Path(temporary) / 'private-synthetic-read-only-state.json').is_file())

    def test_failed_result_retains_diagnosis_without_reading_unreconciled_private_files(self):
        import importlib.util
        spec = importlib.util.spec_from_file_location('lifecycle_inputs', Path(__file__).with_name('run-package-lifecycle.py'))
        controller = importlib.util.module_from_spec(spec); spec.loader.exec_module(controller)
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            private = root / 'private'; private.mkdir()
            (private / 'unfinished.log').symlink_to('/unreadable-root-owned-log')
            diagnosis = root / 'lifecycle-failure.json'
            diagnosis.write_text('{"failureType":"ProcessGroupFailure","hostRequiresReconciliation":true}')
            inputs = controller.retained_inputs(root, root / 'result.json', False)
            self.assertEqual(inputs, [{'path': diagnosis.name, 'sha256': gate.digest(diagnosis)}])
            self.assertTrue((private / 'unfinished.log').is_symlink())
            with self.assertRaises(EvidenceError):
                controller.retained_inputs(root, root / 'result.json', True)

    def test_failed_container_is_stopped_and_retained_and_uncertain_shutdown_cannot_pass(self):
        import importlib.util
        spec = importlib.util.spec_from_file_location('lifecycle_stop', Path(__file__).with_name('run-package-lifecycle.py'))
        controller = importlib.util.module_from_spec(spec); spec.loader.exec_module(controller)
        for code, state, expected in [(0, 'false', True), (0, 'true', False), (1, 'false', False)]:
            with self.subTest(code=code, state=state), patch.object(controller.subprocess, 'run',
                    side_effect=[SimpleNamespace(returncode=code), SimpleNamespace(returncode=0, stdout=state)]) as run:
                self.assertIs(controller.stop_failed_cell('owned-fixture'), expected)
                self.assertEqual(run.call_args_list[0].args[0][-4:], ['stop', '--time', '30', 'owned-fixture'])
                self.assertFalse(any('rm' in call.args[0] for call in run.call_args_list))
        for failure in (PermissionError('synthetic'), subprocess.TimeoutExpired(['docker'], 45)):
            with patch.object(controller.subprocess, 'run', side_effect=failure):
                self.assertFalse(controller.stop_failed_cell('owned-fixture'))
        previous = signal.getsignal(signal.SIGTERM)
        with patch.object(controller, 'run_lifecycle', side_effect=lambda: os.kill(os.getpid(), signal.SIGTERM)):
            with self.assertRaises(KeyboardInterrupt):
                controller.main()
        self.assertEqual(signal.getsignal(signal.SIGTERM), previous)

    def test_local_daemon_selection_preserves_registry_config_and_runtime_proxy_defaults(self):
        import importlib.util
        spec = importlib.util.spec_from_file_location('lifecycle_host', Path(__file__).with_name('run-package-lifecycle.py'))
        controller = importlib.util.module_from_spec(spec); spec.loader.exec_module(controller)
        with patch.dict('os.environ', {'DOCKER_HOST': 'tcp://FAKE:2375', 'DOCKER_CONTEXT': 'FAKE',
                'DOCKER_TLS_VERIFY': '1', 'DOCKER_CERT_PATH': '/FAKE', 'DOCKER_CONFIG': '/FAKE/registry-config',
                'HTTPS_PROXY': 'http://FAKE-outer-proxy:8080'}, clear=True):
            self.assertEqual(controller.docker_environment(), {'DOCKER_CONFIG': '/FAKE/registry-config',
                'HTTPS_PROXY': 'http://FAKE-outer-proxy:8080'})

    def fixture(self, root):
        source = {'commit': 'a' * 40, 'tree': 'b' * 40, 'clean': True}
        document = {'schemaVersion': 1, 'source': source, 'profile': 'ON', 'warSha256': 'c' * 64, 'targetPackageSha256': 'd' * 64, 'cells': []}
        for role in ('clean', *BASELINE_TAGS, 'o19-resume'):
            cell = {'role': role, 'profile': 'ON', 'source': source, 'warSha256': 'c' * 64,
                'failureType': None, 'assertions': dict.fromkeys(CELL_ASSERTIONS, True),
                'dependencyContract': {'floor': '1.6.2', 'installedCli': '1.6.2', 'olderCliRefused': True,
                    'compatibleCliResolved': True, 'statePreserved': True},
                'initialDeployment': {'scope': 'installed-package-application', 'packageSha256': 'd' * 64,
                    'contentSha256': 'e' * 64},
                'candidateDeployment': {'scope': 'installed-package-application', 'warSha256': 'c' * 64,
                    'contentSha256': 'f' * 64}}
            if role != 'clean':
                pins = gate.read_json(gate.ROOT / 'docs/testing/release-2026.08-lifecycle-baselines.json')
                baseline = next(row for row in (pins, *pins['additionalSupportedBaselines'])
                                if row['tag'] == BASELINE_TAGS['beta10' if role == 'o19-resume' else role])
                cell['dependencyContract']['installedCli'] = baseline['cliVersion']
                cell['initialDeployment']['packageSha256'] = next(a['sha256'] for a in baseline['assets'] if a['name'].startswith('carlos-emr_'))
            if role == 'o19-resume':
                cell['assertions'] = dict.fromkeys(RESUME_ASSERTIONS, True)
                cell['o19Recovery'] = {'previousContract': baseline['o19ContractSha256']['ON'],
                    'currentContract': contract_digest(gate.ROOT / 'database/mysql/schema-contract/on.json'),
                    'sourceRevision': OSCAR_COMMIT}
            path = root / (role + '.json'); gate.write_json(path, cell)
            document['cells'].append({'role': role, 'path': path.name, 'sha256': gate.digest(path)})
        (root / 'lifecycle.json').write_text(json.dumps(document))
        return source, document

    def validate(self, root, source, document):
        (root / 'lifecycle.json').write_text(json.dumps(document))
        return validate_inventory(document, source, 'ON', 'c' * 64, root, gate.read_json, gate.digest, target_package_hash='d' * 64)

    def test_main_cannot_replace_the_distinct_historical_or_clean_cell(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary); source, document = self.fixture(root)
            self.assertEqual(self.validate(root, source, document)['scope'], 'orchestrated-package-lifecycle')
            for roles in (document['cells'][:2], [document['cells'][0], document['cells'][1], document['cells'][1]]):
                broken = copy.deepcopy(document); broken['cells'] = roles
                with self.assertRaises(EvidenceError): self.validate(root, source, broken)

    def test_resume_refuses_a_partial_copy_or_unrelated_preflight_failure(self):
        stage = {'phases': {'stage': {'status': 'done'}, 'backup': {'status': 'done'}}}
        width = {'id': 'target-column-width', 'severity': 'blocker', 'detail': 'measurementMap.lab_type'}
        with tempfile.TemporaryDirectory() as temporary, patch('o19_package_lifecycle.STATE', Path(temporary)):
            pre_copy_state(stage, [width])
            with self.assertRaises(EvidenceError):
                pre_copy_state(stage, [width, {'id': 'unrelated', 'severity': 'blocker'}])
            (Path(temporary) / 'etl-progress.json').write_text(json.dumps({'tables': {'appointment': 1}}))
            with self.assertRaises(EvidenceError):
                pre_copy_state(stage, [width])

    def test_upgrade_requires_the_specific_drugref_guard_and_no_other_package_error(self):
        guard = 'carlos-emr-drugref: ERROR: an OSCAR 19 import is in progress and owns the'
        error = 'dpkg: error processing package carlos-emr-drugref (--configure):'
        apt = 'E: Sub-process /usr/bin/dpkg returned an error code (1)'
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / 'apt.log'
            path.write_bytes(('\r\n'.join([guard, error, apt]) + '\r\n').encode())
            require_drugref_deferral(100, path)
            with self.assertRaises(EvidenceError):
                require_drugref_deferral(0, path)
            for lines in ([error, apt], [guard, apt], [guard, error, error, apt],
                          [guard, error, apt, 'E: another failure']):
                path.write_text('\n'.join(lines))
                with self.subTest(lines=lines), self.assertRaises(EvidenceError):
                    require_drugref_deferral(100, path)

    def test_resume_requires_the_candidate_versions_and_all_three_configured_at_completion(self):
        from lifecycle_baselines import candidate_cli
        cli_version = candidate_cli(gate.read_json(gate.ROOT / 'docs/testing/release-2026.08-lifecycle-baselines.json'))['version']
        version = '2026.08.0~beta11'
        rows = (f'carlos-emr\t{version}\tinstall ok installed\n'
                f'carlos-emr-drugref\t{version}\tinstall ok half-configured\n'
                f'carlos-ctl\t{cli_version}\tinstall ok installed\n')
        with patch('o19_package_lifecycle.subprocess.check_output', return_value=rows) as query:
            require_candidate_packages(version, 'half-configured')
            with self.assertRaises(EvidenceError):
                require_candidate_packages(version, 'installed')
            query.return_value = rows.replace('half-configured', 'installed')
            require_candidate_packages(version, 'installed')
            for previous in ('1.3.7', '1.5.2', '1.5.3', '1.5.4', '1.5.5', '1.6.0', '1.6.1'):
                query.return_value = rows.replace('half-configured', 'installed').replace(cli_version, previous)
                with self.subTest(previous=previous), self.assertRaises(EvidenceError):
                    require_candidate_packages(version, 'installed')
            query.return_value = rows.replace('half-configured', 'installed').replace(cli_version, '1.6.3')
            with patch('o19_package_lifecycle.candidate_cli', return_value={'version': '1.6.3'}):
                require_candidate_packages(version, 'installed')

    def test_fixture_resume_acknowledges_only_the_reviewed_vendor_columns_and_missing_scan(self):
        vendor = {'severity': 'blocker', 'id': 'B2-unknown-columns', 'accept': 'unknown-as-archive',
                  'data': {'pharmacyInfo': ['ID'], 'lst_discharge_reason': ['id']}}
        missing = {'severity': 'blocker', 'id': 'missing-source-documents', 'accept': 'missing-source-documents'}
        detail = "document 3: 'demo_missing_scan.pdf' absent from the OSCAR 19 backup; notice o19-source-unavailable-3.pdf"
        self.assertEqual(fixture_resume_flags([], [vendor, missing], detail),
                         ['--accept', 'missing-source-documents', '--accept', 'unknown-as-archive'])
        self.assertEqual(fixture_resume_flags(['--accept', 'unknown-as-archive'], [vendor, missing], detail),
                         ['--accept', 'missing-source-documents'])
        for findings, contents in (([dict(vendor, data={}), missing], detail), ([vendor, missing], detail + '\n' + detail),
                                   ([vendor, missing], detail.replace('-3.pdf', '-4.pdf')),
                                   ([vendor, missing, dict(missing, accept='another-flag')], detail)):
            with self.subTest(findings=findings, contents=contents), self.assertRaises(EvidenceError):
                fixture_resume_flags([], findings, contents)

    def test_direct_upgrade_and_resumed_import_prove_independent_results(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            source, document = self.fixture(root)
            row = next(r for r in document['cells'] if r['role'] == 'o19-resume')
            path = root / row['path']
            original = gate.read_json(path)
            for section, field, invalid in [('assertions', 'deferred-package-upgrade', False),
                    ('assertions', 'resumed-import-verified', False),
                    ('assertions', 'drugref-configured-after-resume', False),
                    ('o19Recovery', 'previousContract', '0' * 64), ('o19Recovery', 'currentContract', '0' * 64)]:
                cell = copy.deepcopy(original)
                cell[section][field] = invalid
                path.write_text(json.dumps(cell))
                row['sha256'] = gate.digest(path)
                with self.subTest(field=field), self.assertRaises(EvidenceError):
                    self.validate(root, source, document)

    def test_receipts_require_the_installed_cli_for_each_baseline_and_actual_refusal_below_the_floor(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            source, document = self.fixture(root)
            for row in document['cells']:
                path = root / row['path']
                original = gate.read_json(path)
                changes = [('floor', '1.3.1'), ('installedCli', '1.3.4')]
                if row['role'] in ('historical', 'main'):
                    changes.append(('olderCliRefused', False))
                for key, value in changes:
                    with self.subTest(role=row['role'], key=key):
                        changed = copy.deepcopy(original)
                        changed['dependencyContract'][key] = value
                        path.write_text(json.dumps(changed))
                        row['sha256'] = gate.digest(path)
                        with self.assertRaises(EvidenceError):
                            self.validate(root, source, document)
                path.write_text(json.dumps(original))
                row['sha256'] = gate.digest(path)
            self.validate(root, source, document)

    def test_dependency_probe_uses_the_shipped_floor_and_each_installed_cli(self):
        import importlib.util
        from lifecycle_baselines import CANDIDATE_CLI_FLOOR
        spec = importlib.util.spec_from_file_location('lifecycle_dependency', Path(__file__).with_name('run-package-lifecycle-cell.py'))
        cell = importlib.util.module_from_spec(spec); spec.loader.exec_module(cell)
        dependency = f'carlos-ctl (>= {CANDIDATE_CLI_FLOOR})'
        self.assertIn('\n ' + dependency + ',\n', (gate.ROOT / 'debian/control').read_text())
        packages = {name: {'path': '/' + name + '.deb'} for name in ('emr', 'ctl', 'drugref')}
        for role, version, below_floor in [('clean', '1.6.2', False), ('beta10', '1.3.7', True),
                                          ('previous', '1.3.5', True), ('upgrade', '1.6.1', True),
                                          ('upgrade', '1.6.0', True),
                                          ('upgrade', '1.5.5', True),
                                          ('upgrade', '1.5.4', True),
                                          ('upgrade', '1.5.3', True),
                                          ('upgrade', '1.5.2', True),
                                          ('main', '1.3.1', True), ('historical', '1.3.0', True)]:
            with self.subTest(role=role, version=version), tempfile.TemporaryDirectory() as directory, \
                    patch.object(cell, 'OUTPUT', Path(directory)), \
                    patch.object(cell.subprocess, 'check_output', side_effect=['nginx, ' + dependency, version, version + '\n']), \
                    patch.object(cell.state, 'clinical_state', return_value={}), patch.object(cell.state, 'stored_files', return_value={}), \
                    patch.object(cell.state, 'encryption_key', return_value='key'):
                def apt_probe(command, name, **_options):
                    self.assertEqual(command[:3], ['apt-get', '-s', 'install'])
                    if name == 'older-cli-refusal':
                        (Path(directory) / (name + '.log')).write_text(f'Depends: {dependency} but {version} is to be installed\n')
                        return 100
                    self.assertEqual(command[-1], packages['ctl']['path'])
                    return 0
                with patch.object(cell, 'run', side_effect=apt_probe) as apt:
                    result = cell.dependency_contract({'role': role, 'target': packages, 'baseline': packages})
                self.assertEqual(result['installedCli'], version)
                self.assertEqual(apt.call_count, 2 if below_floor else 0)
                self.assertEqual(result.get('statePreserved', False), below_floor)

    def test_green_cell_without_same_source_province_war_or_cleanup_cannot_qualify(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary); source, document = self.fixture(root)
            row = document['cells'][1]; path = root / row['path']; original = gate.read_json(path)
            for name, value in [('source', {}), ('profile', 'BC'), ('warSha256', '0' * 64),
                    ('failureType', 'TimeoutExpired'), ('candidateDeployment', {}), ('initialDeployment', {}),
                    ('dependencyContract', {})]:
                broken = dict(original); broken[name] = value; path.write_text(json.dumps(broken))
                row['sha256'] = gate.digest(path)
                with self.assertRaises(EvidenceError): self.validate(root, source, document)
            for value in (False, 1, None):
                broken = copy.deepcopy(original); broken['assertions']['clinical-cleanup-preserved'] = value
                path.write_text(json.dumps(broken)); row['sha256'] = gate.digest(path)
                with self.assertRaises(EvidenceError): self.validate(root, source, document)

    def test_modified_or_linked_cell_is_rejected_even_when_summary_stays_green(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary); source, document = self.fixture(root)
            row = document['cells'][0]; path = root / row['path']
            path.write_text(path.read_text() + '\n')
            with self.assertRaises(EvidenceError): self.validate(root, source, document)
            path.unlink(); path.symlink_to(root / 'main.json'); row['sha256'] = gate.digest(root / 'main.json')
            with self.assertRaises(EvidenceError): self.validate(root, source, document)

    def test_mutable_runtime_or_missing_drugref_cli_and_baselines_are_refused(self):
        packages = {name: {'path': '/FAKE/' + name + '.deb', 'sha256': 'd' * 64}
                    for name in ('emr', 'drugref', 'ctl')}
        config = {'runtimeImage': 'sha256:' + 'a' * 64, 'caFile': '/FAKE/ca.pem',
                  'browserDirectory': '/FAKE/browser', 'packages': {key: packages for key in
                    ('target', *BASELINE_TAGS.values())}}
        validate_config(config)
        for name, value in [('runtimeImage', 'ubuntu:26.04'), ('caFile', 'relative'), ('packages', {'target': packages})]:
            broken = copy.deepcopy(config); broken[name] = value
            with self.assertRaises(EvidenceError): validate_config(broken)
        for name in ('drugref', 'ctl'):
            broken = copy.deepcopy(config); broken['packages']['2026.08.0-beta5'].pop(name)
            with self.assertRaises(EvidenceError): validate_config(broken)

        backports = ('libmodsecurity3t64', 'libmodsecurity-dev')
        with self.assertRaises(EvidenceError):
            validate_config(config, target_backports=backports)
        candidate = copy.deepcopy(config)
        candidate['packages']['target'] = {**packages, **{
            name: {'path': '/FAKE/' + name + '.deb', 'sha256': 'b' * 64} for name in backports}}
        validate_config(candidate, target_backports=backports)
        candidate['packages']['target'].pop('libmodsecurity-dev')
        with self.assertRaises(EvidenceError):
            validate_config(candidate, target_backports=backports)

    def test_host_collection_and_final_verification_require_lifecycle_byte_binding(self):
        from test_verify_release_evidence import ReleaseEvidenceTest
        helper = ReleaseEvidenceTest('test_clean_source_bound_control_is_ready')
        helper.setUp(); self.addCleanup(helper.doCleanups)
        producer = helper.root / 'lifecycle.py'
        producer.write_text('''import sys,json,pathlib
sys.path.insert(0,sys.argv[1])
import release_verification as gate
from lifecycle_baselines import BASELINE_TAGS
from o19_package_lifecycle import OSCAR_COMMIT, contract_digest
from package_lifecycle import RESUME_ASSERTIONS, CELL_ASSERTIONS
directory=pathlib.Path(sys.argv[2]); artifact=pathlib.Path(sys.argv[3]); source=gate.source_identity(pathlib.Path.cwd())
document={'schemaVersion':1,'source':source,'profile':'ON','warSha256':gate.digest(artifact),'targetPackageSha256':'d'*64,'cells':[]}
for role in ['clean', *BASELINE_TAGS, 'o19-resume']:
 cell={'role':role,'profile':'ON','source':source,'warSha256':gate.digest(artifact),'failureType':None,
  'assertions':dict.fromkeys(CELL_ASSERTIONS,True),
  'dependencyContract':{'floor':'1.6.2','installedCli':'1.6.2','olderCliRefused':True,'compatibleCliResolved':True,'statePreserved':True},
  'initialDeployment':{'scope':'installed-package-application','packageSha256':'d'*64,'contentSha256':'e'*64},
  'candidateDeployment':{'scope':'installed-package-application','warSha256':gate.digest(artifact),'contentSha256':'f'*64}}
 if role!='clean':
  pins=gate.read_json(gate.ROOT/'docs/testing/release-2026.08-lifecycle-baselines.json')
  baseline=next(row for row in (pins, *pins['additionalSupportedBaselines']) if row['tag']==BASELINE_TAGS['beta10' if role == 'o19-resume' else role])
  cell['dependencyContract']['installedCli']=baseline['cliVersion']
  cell['initialDeployment']['packageSha256']=next(a['sha256'] for a in baseline['assets'] if a['name'].startswith('carlos-emr_'))
 if role=='o19-resume':
  cell['assertions']=dict.fromkeys(RESUME_ASSERTIONS,True)
  cell['o19Recovery']={'previousContract':baseline['o19ContractSha256']['ON'],
   'currentContract':contract_digest(gate.ROOT/'database/mysql/schema-contract/on.json'),'sourceRevision':OSCAR_COMMIT}
 path=directory/(role+'.json');gate.write_json(path,cell)
 document['cells'].append({'role':role,'path':path.name,'sha256':gate.digest(path)})
gate.write_json(directory/'lifecycle.json',document)
gate.write_json(directory/'lifecycle-result.json',{'schemaVersion':1,'assertions':{'complete-lifecycle-core':True},'inputs':[
 {'path':p.name,'sha256':gate.digest(p)} for p in directory.glob('*.json')]})
''')
        check = {'id': 'lifecycle-core', 'kind': 'command', 'profiles': ['ON'], 'packaged': True,
            'deploymentScope': 'orchestrated-package-lifecycle',
            'command': [__import__('sys').executable, str(producer), str(Path(__file__).parent), '{run}', '{artifact}'],
            'resultContract': {'file': 'lifecycle-result.json', 'assertions': ['complete-lifecycle-core']}}
        helper.plan['checks'].append(check)
        helper.plan['workstreams'][0]['requiredChecks'].append(check['id'])
        (helper.root / 'debian').mkdir()
        (helper.root / 'debian/modsecurity.pin').write_text('deb_version=3.0.17-1~carlos26.04.1\n')
        helper.save_plan(); helper.commit(); helper.seed()
        packages = {name: {'path': '/FAKE/' + name + '.deb', 'sha256': 'd' * 64}
                    for name in ('emr', 'drugref', 'ctl')}
        config = {'runtimeImage': 'sha256:' + 'a' * 64, 'caFile': '/FAKE/ca.pem',
            'browserDirectory': '/FAKE/browser', 'packages': {key: packages for key in
                ('target', *BASELINE_TAGS.values())}}
        config['packages']['target'] = {**packages, **{
            name: {'path': f'/FAKE/{name}.deb', 'sha256': 'b' * 64}
            for name in ('libmodsecurity3t64', 'libmodsecurity-dev')}}
        config_path = helper.base / 'config.json'; gate.write_json(config_path, config)
        def collect():
            with patch.dict(os.environ, {'CARLOS_PACKAGE_LIFECYCLE_CONFIG': str(config_path)}):
                return gate.run_check(helper.plan_path, check['id'], helper.evidence, 'ON', 1,
                                      artifact=helper.artifact, root=helper.root)
        receipt = collect()
        self.assertEqual(receipt['outcome'], 'PASS', receipt)
        self.assertTrue(helper.verify()['releaseReady'])
        receipt_path = helper.evidence / receipt['runId'] / 'receipt.json'
        self.assertEqual(receipt['targetPackageSha256'], 'd' * 64)
        receipt['targetPackageSha256'] = '0' * 64; receipt_path.write_text(json.dumps(receipt))
        with self.assertRaisesRegex(EvidenceError, 'target package'): helper.verify()
        receipt['targetPackageSha256'] = 'd' * 64
        receipt['deployment']['warSha256'] = '0' * 64; receipt_path.write_text(json.dumps(receipt))
        with self.assertRaisesRegex(EvidenceError, 'installed-byte binding'): helper.verify()

        config['packages']['target']['emr']['sha256'] = '0' * 64
        config_path.write_text(json.dumps(config))
        refused = collect()
        self.assertEqual(refused['outcome'], 'FAIL')
        self.assertIn('target package', refused['reason'])

        config['packages']['target'].pop('libmodsecurity-dev')
        config_path.write_text(json.dumps(config))
        refused = collect()
        self.assertEqual(refused['outcome'], 'FAIL')
        self.assertIn('package set is incomplete', refused['reason'])
