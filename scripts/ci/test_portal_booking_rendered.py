# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from xml.etree.ElementTree import Element, SubElement, tostring

from junit_evidence import EvidenceError
from portal_booking_rendered import (
    JASPER_CLASS, JASPER_METHOD, JASPER_REPORT, captures, require_browser_proof, require_jasper_report,
)


class PortalBookingRenderedTest(unittest.TestCase):
    def setUp(self):
        self.directory = Path(self.enterContext(TemporaryDirectory()))
        self.invocation = '1' * 32

    def render(self, mode, province='ON', invocation=None):
        scope = self.invocation if invocation is None else invocation
        (self.directory / f'portal-{mode}.html').write_text(
            f'<!-- portal-booking-render {scope} {province} {mode} -->\n<p>synthetic {mode}</p>')

    def test_captures_require_both_renders_from_the_same_province_and_invocation(self):
        self.render('off')
        with self.assertRaisesRegex(EvidenceError, 'Missing command evidence file'):
            captures(self.directory, 'ON', self.invocation)
        for province, invocation in (('BC', self.invocation), ('ON', '2' * 32)):
            with self.subTest(province=province, invocation=invocation):
                self.render('enabled', province, invocation)
                with self.assertRaisesRegex(EvidenceError, 'another invocation'):
                    captures(self.directory, 'ON', self.invocation)
        self.render('enabled')
        self.assertEqual(set(captures(self.directory, 'ON', self.invocation)), {'off', 'enabled'})

    def test_browser_verdict_must_bind_this_invocation_and_the_rendered_bytes(self):
        self.render('off')
        self.render('enabled')
        hashes = captures(self.directory, 'ON', self.invocation)
        proof_path = self.directory / 'portal-browser.json'
        with self.assertRaisesRegex(EvidenceError, 'Missing command evidence file'):
            require_browser_proof(self.directory, 'ON', self.invocation, hashes)
        valid = dict(invocation=self.invocation, province='ON', captures=hashes,
                     disabledRequests=0, enabledRequests=1, enabledValidPosts=1)
        for patch in ({'province': 'BC'}, {'invocation': '2' * 32}, {'captures': dict(hashes, off='1' * 64)},
                      {'disabledRequests': 1}, {'enabledValidPosts': True}):
            with self.subTest(patch=patch):
                proof_path.write_text(json.dumps(valid | patch))
                with self.assertRaisesRegex(EvidenceError, 'does not match'):
                    require_browser_proof(self.directory, 'ON', self.invocation, hashes)
        proof_path.write_text(json.dumps(valid))
        require_browser_proof(self.directory, 'ON', self.invocation, hashes)

    def test_jasper_report_requires_the_exact_passing_case(self):
        report = self.directory / JASPER_REPORT
        report.parent.mkdir()
        with self.assertRaisesRegex(EvidenceError, 'Missing command evidence file'):
            require_jasper_report(self.directory)
        for suite, classname, method, outcome in (
            ('ForeignSuite', JASPER_CLASS, JASPER_METHOD, None),
            (JASPER_CLASS, 'ForeignClass', JASPER_METHOD, None),
            (JASPER_CLASS, JASPER_CLASS, 'foreignMethod', None),
            *((JASPER_CLASS, JASPER_CLASS, JASPER_METHOD, verdict) for verdict in ('failure', 'error', 'skipped')),
            (JASPER_CLASS, JASPER_CLASS, JASPER_METHOD, None),
        ):
            with self.subTest(suite=suite, classname=classname, method=method, outcome=outcome):
                root = Element('testsuite', name=suite, tests='1', errors='0', failures='0', skipped='0')
                case = SubElement(root, 'testcase', classname=classname, name=method)
                if outcome:
                    SubElement(case, outcome)
                report.write_bytes(tostring(root))
                if (suite, classname, method, outcome) == (JASPER_CLASS, JASPER_CLASS, JASPER_METHOD, None):
                    require_jasper_report(self.directory)
                else:
                    with self.assertRaisesRegex(EvidenceError, 'exact Jasper render test'):
                        require_jasper_report(self.directory)
