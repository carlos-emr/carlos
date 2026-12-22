# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
import importlib.util
import json
from pathlib import Path
import subprocess
import sys
import re
import tempfile
import unittest
import fnmatch

import release_verification as gate
from junit_evidence import EvidenceError, display_literal


def native_family_selected(family, required_cases, selectors):
    if any(fnmatch.fnmatchcase(family, selector) for selector in selectors):
        return True
    # Surefire checks execution counts, including each invocation of a parameterized method.
    # A method-only selection must include every specifically required method.
    return bool(required_cases) and all(
        f'{family}#{case}' in selectors for case in required_cases)


class RequiredExecutionsTest(unittest.TestCase):
    def test_native_form_skips_require_the_installed_packages_and_every_invocation(self):
        plan = gate.load_plan()
        checks = {check['id']: check for check in plan['checks']}
        h2 = checks['java-all']
        forms = checks['java-native-forms']
        rourke = checks['java-native-rourke']
        self.assertIn('-Dcarlos.forms.test.root={formsRoot}', forms['command'])
        self.assertIn('-Dcarlos.forms.root={rourkeRoot}', rourke['command'])
        self.assertIn('-Dcarlos.forms.catalog={root}/docs/native-forms/qualification-catalog.json', rourke['command'])
        self.assertEqual(rourke['environment'], {'RBR_QA_DATABASE': '{database}',
                                                 'RBR_QA_PASSWORD': '{password}', 'RBR_QA_HOST': '127.0.0.1'})
        self.assertNotIn('{password}', ' '.join(rourke['command']))
        streams = next(w for w in plan['workstreams'] if w['id'] == 'T27')
        # Disabled parameterized tests emit one template in H2, then one case per actual argument.
        invocations = {
            'deployedPackageMatchesItsApprovedColumnsControlsAndWorkflow(NativeRowForm)': 33,
            'unlinkedImportedFormsNeverAcquireAnUnrelatedLaterPregnancy(boolean)': 2,
            'mountedReleaseRendersFiveLocalesAndAppendsTheBoundEntity(String, String, String)': 3,
            'untouchedImportedMultilineTextRetainsItsOriginalLineEndings(String, String)': 2,
            'everyDisplayKeyAndColumnIsDeclaredOnTheMountedEdition(String, String)': 10,
            'verifiesWorkflowAndKeepsUntouchedBlankFields(String)': 8,
            'rejectsScoresThatWouldOverflowTheNativeIntegerColumn(String)': 2,
            'rejectsNonDecimalReadingsInsteadOfCountingThemAsMissing(String)': 3,
        }
        bcar = 'io.github.carlos_emr.carlos.form.structured.bcar.BcarAdapterTest'
        self.assertIn({'name': 'flagsBothConflictingImportedChoicesWithoutRepairingOrDiscardingEither',
                       'container': ''}, h2['routedSkips'][bcar]['cases'])
        self.assertGreaterEqual(h2['requiredFamilies']['BcarAdapterTest'], 16)
        rh = 'io.github.carlos_emr.carlos.form.structured.service.SpecializedFormBindingIntegrationTest'
        self.assertIn({'name': 'shouldPreserveUnlinkedRhHistoryAndSupplyNeutralProviderLabels',
                       'container': ''}, h2['routedSkips'][rh]['cases'])
        rehab = 'io.github.carlos_emr.carlos.form.structured.service.NativeRehabWorkflowIntegrationTest'
        for method in ('requiresTheCalculateButtonAndItsMatchingScoreDefinition',
                       'requiresAReviewedNegativeBeforeCountingAStoredUnrecognizedAnswerAsUnchecked',
                       'verifiesTheConfiguredCesdScoreUnderThePatientLockBeforeWriting',
                       'rejectsUnknownCalculationsBeforeAnyQuestionnaireIsOpened'):
            self.assertIn({'name': method, 'container': ''}, h2['routedSkips'][rehab]['cases'])
        catalog = 'io.github.carlos_emr.carlos.form.structured.service.NativeFormCatalogIntegrationTest'
        expected_catalog = [
            'removedOptionalPackageOnlyAllowsKnownUnpinnedHistory(Path)',
            'requiresApprovedActiveDigestAndPreservesLegacyPolicy(Path)',
            'archivedDigestCanReadHistoryButCannotStartNewRecords(Path)',
            'enforcesIndependentPolicyAndFourthFormWithoutCompiledEnrollment(Path)',
            'verifiedOriginSelectsWordingAndPreservesBoundColumns',
            'walkKeepsVerifiedInstructionsSeparateFromUnmarkedObservations',
            'homeFastRetainsTheLightingCriteriaAndAllThreeAnswerStates',
            'internetLocationPromptKeepsItsTextBoxAndOriginalPunctuation',
            'riskAssessmentNeverInfersARecallPeriodFromSavedAnswers',
            'riskAssessmentRequiresTheExactEarlierManifestForMarkedOneMonthVisits',
            'sf36DistinguishesNewAndUnmarkedAnswersWithoutChangingTheStoredBindings',
            'caregiverSf36KeepsItsOwnTableAndEmotionalPromptForUnmarkedHistory',
            'bundledRoutesPinQualifiedReleasesAndKeepWalkHistoryUnmarked',
            'disallowsAmbiguousHistoricalOriginAndBadPageOrder(Path)',
            'pageDestinationsUseOnlyOrderedHostRoutes',
        ]
        self.assertCountEqual(h2['routedSkips'][catalog]['cases'],
                              [{'name': method, 'container': ''} for method in expected_catalog])
        self.assertEqual(len(forms['requiredFamilies']), 9)
        self.assertEqual(h2['requiredFamilies']['NativeFormCatalogIntegrationTest'], 15)
        self.assertEqual(forms['requiredFamilies']['NativeFormCatalogIntegrationTest'], 15)
        for lane, skips, executions in ((forms, 55, 120), (rourke, 4, 4)):
            self.assertIn(lane['id'], streams['requiredChecks'])
            self.assertTrue(lane['requireClassIdentity'] and lane['requireCoverage'])
            self.assertEqual(set(lane['requiresEnvironment']), set(lane['environmentInputs'].values()))
            self.assertGreaterEqual(lane['minimumCases'], executions)
            selectors = next(arg.removeprefix('-Dtest=') for arg in lane['command'] if arg.startswith('-Dtest='))
            routes = {name.rsplit('.', 1)[-1]: route['cases'] for name, route in h2['routedSkips'].items()
                      if route['check'] == lane['id']}
            self.assertEqual(set(selectors.split(',')), set(routes))
            self.assertEqual(sum(map(len, routes.values())), skips)
            for family, cases in routes.items():
                count = h2['requiredFamilies'][family]
                self.assertGreaterEqual(count, len(cases))
                for case in cases:
                    name = case['name']
                    self.assertEqual(case.get('check', lane['id']), lane['id'])
                    self.assertEqual(case.get('container', ''), '')
                    n = invocations.pop(name, 1)
                    count += n - 1
                    expected = [{'name': f'{name}[{i}]', 'container': ''} for i in range(1, n + 1)] if n > 1 else []
                    self.assertEqual(case.get('destinations', []), expected, name)
                self.assertGreaterEqual(lane['requiredFamilies'][family], count)
        self.assertFalse(invocations)

    def test_form_export_skips_require_the_coordinated_export_suite(self):
        checks = {check['id']: check for check in gate.load_plan()['checks']}
        family = 'CdsExportDataSummaryMariaDbIntegrationTest'
        suite = 'io.github.carlos_emr.carlos.demographic.cdsexport.service.' + family
        route = checks['java-all']['routedSkips'][suite]
        self.assertEqual(route['check'], 'java-cds-transfer-export')
        self.assertIn({'name': 'shouldCaptureSupplementalNotes_onlyWithTheirPatientAndSavedRourkeRevision',
                       'container': ''}, route['cases'])
        self.assertIn({'name': 'shouldExportPersonalInvoiceAndAntenatalHistory_onlyForTheOwningChart',
                       'container': ''}, route['cases'])
        self.assertIn(family, gate.read_json(gate.ROOT / 'scripts/ci/cds-coordinated-test-classes.json'))
        lane = checks[route['check']]
        self.assertEqual(lane['command'][-2:], ['--coordinated-shard', 'export'])
        self.assertGreaterEqual(lane['requiredFamilies'][family], 7)

    def test_permission_skips_require_a_real_covered_unprivileged_lane(self):
        plan = gate.load_plan()
        checks = {check['id']: check for check in plan['checks']}
        lane_id = 'java-unprivileged-permission'
        lane = checks[lane_id]
        self.assertEqual(lane['command'], ['bash', 'scripts/check-ci-permission-test.sh'])
        self.assertTrue(lane['requireCoverage'])
        self.assertTrue(lane['requireClassIdentity'])
        self.assertEqual(lane['environment'], {
            'CARLOS_PERMISSION_REPORTS': '{run}/reports',
            'CARLOS_PERMISSION_EXECUTION': '{run}/jacoco.exec',
            'CARLOS_PERMISSION_COVERAGE': '{run}/coverage'})
        cases = gate.read_json(gate.ROOT / 'scripts/ci/permission-cases.json')
        self.assertEqual(lane['minimumCases'], len(cases))
        for case in cases:
            route = checks['java-all']['routedSkips'][case['classname']]
            matches = [row for row in route['cases'] if isinstance(row, dict)
                       and (row['name'], row.get('container', '')) == (case['name'], case['container'])]
            self.assertEqual(len(matches), 1)
            self.assertEqual(matches[0].get('check', route['check']), lane_id)
            self.assertGreaterEqual(lane['requiredFamilies'][case['classname'].rsplit('.', 1)[-1]], 1)
        for stream_id in ('T02', 'T03'):
            stream = next(row for row in plan['workstreams'] if row['id'] == stream_id)
            self.assertIn(lane_id, stream['requiredChecks'])

    def test_legacy_note_flag_skips_route_every_native_invocation(self):
        checks = {check['id']: check for check in gate.load_plan()['checks']}
        family = 'CaseManagementNoteLegacyFlagsMariaDbIntegrationTest'
        classname = 'io.github.carlos_emr.carlos.casemgmt.dao.' + family
        route = checks['java-all']['routedSkips'][classname]
        self.assertEqual(route['check'], 'java-native-flyway')
        expected = {
            'shouldLoadNullableFlags_whenReadingANoteById(Boolean, Integer, boolean, int)': 9,
            'shouldLoadNullableFlags_whenReadingANoteIdList(Boolean, Integer, boolean, int)': 9,
            'shouldLoadNullableFlags_whenReadingTheNativePatientNoteList(Boolean, Integer, boolean, int)': 9,
            'shouldPersistExplicitFlagChanges_whenUpdatingALegacyNullNote(boolean)': 2,
            'shouldUseTheNullablePublishedColumnTypes_onThePhysicalSchema': 1,
        }
        self.assertEqual(len(route['cases']), len(expected))
        self.assertEqual({row['name'] for row in route['cases']}, set(expected))
        for row in route['cases']:
            self.assertEqual(row.get('container', ''), '')
            count = expected[row['name']]
            if count > 1:
                self.assertEqual(row['destinations'], [
                    {'name': row['name'] + f'[{index}]', 'container': ''}
                    for index in range(1, count + 1)])
        for lane_id in ('java-native-flyway', 'java-native-bc-flyway'):
            lane = checks[lane_id]
            self.assertGreaterEqual(lane['requiredFamilies'][family], sum(expected.values()))
            selection = next(arg.removeprefix('-Dtest=') for arg in lane['command']
                             if arg.startswith('-Dtest='))
            self.assertIn(family, selection.split(','))

    def test_path_bindings_reject_non_object_entries(self):
        plan = gate.read_json(gate.DEFAULT_PLAN)
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / 'plan.json'
            for invalid in (None, [], 'deleted binding'):
                with self.subTest(binding=invalid):
                    plan['pathBindings']['src/main/java/Invalid.java'] = invalid
                    path.write_text(json.dumps(plan))
                    with self.assertRaisesRegex(EvidenceError, 'Path bindings must map paths to objects'):
                        gate.load_plan(path)

    def test_native_selections_and_family_floors_cover_authoritative_schema_contract(self):
        spec = importlib.util.spec_from_file_location('native_contract',
            Path(__file__).with_name('verify-mariadb-dao-reports.py'))
        contract = importlib.util.module_from_spec(spec); spec.loader.exec_module(contract)
        checks = {check['id']: check for check in gate.load_plan()['checks']}
        for mode, check_id in (('generated', 'java-native-generated'),
                              ('flyway', 'java-native-flyway'), ('bc-flyway', 'java-native-bc-flyway')):
            check = checks[check_id]
            selectors = next(value[len('-Dtest='):] for value in check['command']
                             if value.startswith('-Dtest=')).split(',')
            for family, count in contract.REQUIRED[mode].items():
                with self.subTest(mode=mode, family=family):
                    minimum_cases = check['requiredFamilies'].get(family, 0)
                    self.assertGreaterEqual(minimum_cases, count)
                    self.assertTrue(native_family_selected(family,
                                                          contract.REQUIRED_CASES.get(family, set()), selectors),
                                    'Required native cases omitted from Maven selection: ' + family)

        schedule = 'ScheduleSyncMariaDbIntegrationTest'
        route = checks['java-all']['routedSkips']['io.github.carlos_emr.carlos.managers.' + schedule]
        self.assertEqual(route['check'], 'java-native-generated')
        self.assertEqual({case['name'] for case in route['cases']}, contract.REQUIRED_CASES[schedule])

    def test_method_selections_must_cover_the_named_contract(self):
        family = 'DrugDaoIntegrationTest'
        name = 'shouldScopeScriptLookup_toPersistedPatientOwnership'
        selector = f'{family}#{name}'
        self.assertTrue(native_family_selected(family, {name}, [selector]))
        self.assertTrue(native_family_selected(family, {name}, [selector, selector]))
        self.assertTrue(native_family_selected(family, {name}, ['*DaoIntegrationTest']))
        for required, selectors in (({name}, []), ({name}, [f'{family}#differentTest']),
                                    ({name}, [f'OtherIntegrationTest#{name}']),
                                    ({name, 'otherTest'}, [selector]), (set(), [selector])):
            with self.subTest(cases=required, selectors=selectors):
                self.assertFalse(native_family_selected(family, required, selectors))

    def test_removing_one_manual_province_is_rejected(self):
        plan = gate.read_json(gate.DEFAULT_PLAN)
        check = next(c for c in plan['checks'] if c['id'] == 'manual-legacy-encounter-editor-isolation')
        check['profiles'] = ['ON']
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / 'plan.json'
            path.write_text(json.dumps(plan))
            with self.assertRaisesRegex(EvidenceError, 'Manual browser'):
                gate.load_plan(path)

    def test_jdbc_parameterized_routes_require_both_native_invocations(self):
        plan = gate.load_plan()
        checks = {check['id']: check for check in plan['checks']}
        source = checks['java-all']['routedSkips']['io.github.carlos_emr.carlos.utility.JdbcConnectorMariaDbIntegrationTest']
        self.assertEqual(source['check'], 'java-native-generated')
        parameterized = [case for case in source['cases'] if case['name'].endswith('(boolean)')]
        self.assertEqual(len(parameterized), 23)
        self.assertEqual(checks['java-native-generated']['requiredFamilies']['JdbcConnectorMariaDbIntegrationTest'], 47)
        for case in parameterized:
            name = case['name']
            with self.subTest(case=name):
                self.assertEqual(case.get('container', ''), '')
                self.assertEqual([(row.get('container', ''), row['name']) for row in case['destinations']],
                                 [('', name + '[1]'), ('', name + '[2]')])
        # A plain @Test runs once natively under its own name, so it routes without destinations.
        plain = [case for case in source['cases'] if case not in parameterized]
        self.assertEqual([(case.get('container', ''), case['name']) for case in plain],
                         [('', 'shouldConnectAndApplyConnectorJYesNo_forLegacyBooleanOptions')])
        self.assertTrue(all('destinations' not in case for case in plain))
        self.assertIn('JdbcConnectorMariaDbIntegrationTest', ' '.join(checks['java-native-generated']['command']))

    def test_browser_smoke_routes_match_the_lane_selection_and_test_sources(self):
        # The smoke suites skip in java-all and must pass in java-browser-pdf. A renamed class
        # @DisplayName (Surefire reports it as the case container), an unselected class or an
        # unrouted @Test leaves java-all with an unrouted skip or the lane with a
        # ROUTED_CASE_NOT_EXECUTED gap, and neither shows until release evidence is gathered.
        checks = {check['id']: check for check in gate.load_plan()['checks']}
        lane = checks['java-browser-pdf']
        selectors = next(value[len('-Dtest='):] for value in lane['command']
                         if value.startswith('-Dtest=')).split(',')
        routes = {name: route for name, route in checks['java-all']['routedSkips'].items()
                  if route['check'] == 'java-browser-pdf'}
        self.assertEqual({name.rsplit('.', 1)[-1] for name in routes}, set(selectors))
        self.assertGreaterEqual(lane['minimumCases'], sum(len(route['cases']) for route in routes.values()))
        # The suites read these themselves (SmokeDriverService); no Selenium system property remains.
        self.assertEqual(set(lane['requiresEnvironment']), {'CARLOS_SMOKE_CHROMIUM', 'CARLOS_SMOKE_CHROMEDRIVER'})
        self.assertFalse(any('webdriver.chrome.driver' in value for value in lane['command']))
        quoted = r'"(?:[^"\\]|\\.)*"'
        annotation = r'@[\w.]+(?:\(\s*' + quoted + r'\s*\))?'
        for name, route in routes.items():
            with self.subTest(suite=name):
                simple = name.rsplit('.', 1)[-1]
                path = (gate.ROOT / 'src/test/java' / Path(*name.split('.'))).with_suffix('.java')
                source = path.read_text(encoding='utf-8')
                header = re.search(r'((?:' + annotation + r'\s*)*)(?:public\s+|final\s+)*class\s+'
                                   + re.escape(simple) + r'\b', source)
                self.assertIsNotNone(header, 'Routed suite class declaration not found')
                labels = re.findall(r'@DisplayName\s*\(\s*(' + quoted + r')\s*\)', header[1])
                container = display_literal(labels[0]) if labels else ''
                methods = re.findall(r'@Test\b(?:\s*' + annotation + r')*\s*void\s+(\w+)\s*\(', source)
                self.assertTrue(methods)
                self.assertEqual(sorted(case['name'] for case in route['cases']), sorted(methods))
                self.assertEqual({case.get('container', '') for case in route['cases']}, {container})

    def test_locked_chromium_rejects_missing_and_wrong_browser_metadata(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            (root / 'scripts').mkdir()
            (root / 'scripts/playwright-suite.json').write_text(json.dumps({'checks': [
                {'name': 'required', 'provinces': ['ON']}]}))
            (root / 'package-lock.json').write_text(json.dumps({'packages': {
                'node_modules/playwright-core': {'version': '1.61.1'}}}))
            installed = root / 'node_modules/playwright-core'
            installed.mkdir(parents=True)
            (installed / 'package.json').write_text('{"version":"1.61.1"}')
            (installed / 'browsers.json').write_text(json.dumps({'browsers': [
                {'name': 'chromium', 'browserVersion': '154.0.0.1'}]}))
            report = root / 'browser.xml'
            for version in ('', '148.0.0.1', '154.0.0.1,148.0.0.1', 'firefox 154.0.0.1', '154.0.0.1', 'chromium 154.0.0.1'):
                report.write_text('<testsuites><testsuite><properties><property name="browserVersion" value="' +
                                  version + '"/></properties><testcase name="required"/></testsuite></testsuites>')
                check = {'selectedProfile': 'ON', 'requireLockedChromium': True}
                if version in ('154.0.0.1', 'chromium 154.0.0.1'):
                    self.assertTrue(gate.browser_results(report, check, root)['ready'])
                else:
                    with self.assertRaisesRegex(EvidenceError, 'Chromium'):
                        gate.browser_results(report, check, root)


class PythonPackageDiscoveryTest(unittest.TestCase):
    def test_top_level_runs_package_initialization_and_retains_real_cases(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            package = root / 'example'
            package.mkdir()
            (package / '__init__.py').write_text('import builtins\nbuiltins.release_package_initialized=True\n')
            (package / 'test_required.py').write_text(
                'import unittest,builtins\nclass Required(unittest.TestCase):\n'
                ' def test_initialized(self): self.assertTrue(builtins.release_package_initialized)\n')
            output = root / 'python.json'
            command = [sys.executable, str(gate.ROOT / 'scripts/ci/run-python-release-tests.py'),
                       '--start', str(package), '--top-level', str(root), '--output', str(output)]
            child = subprocess.run(command, capture_output=True)
            self.assertEqual(child.returncode, 0, child.stderr)
            result = json.loads(output.read_text())
            self.assertEqual(result['tests'], 1)
            self.assertEqual(result['cases'][0]['id'], 'example.test_required.Required.test_initialized')
            self.assertTrue(result['ready'])
