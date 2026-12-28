# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
from contextlib import redirect_stdout
from io import StringIO
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import compare


PROVIDERS = ("control", "trial")


class ComparisonTest(unittest.TestCase):
    def setUp(self):
        work = TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.root = Path(work.name)
        self.enterContext(patch.object(compare, "COUNTS", {"call": 1}))
        self.enterContext(patch.object(compare, "COMPATIBILITY", {"http": 1}))
        self.enterContext(redirect_stdout(StringIO()))
        self.valid = {(side, "alive"): True for side in PROVIDERS}
        self.enterContext(patch.object(compare, "schema_results", return_value=self.valid))
        for provider in PROVIDERS:
            self.write(provider)
            (self.root / provider / "compatibility.tsv").write_text(
                "key\tgroup\tstatus\tprofile\tvary\tcontentType\n"
                "login\thttp\t200\tpublished\tX-Carlos-XML-Profile\ttext/xml;charset=ISO-8859-1\n")
            (self.root / provider / "login.body").write_bytes(b"<return>synthetic</return>")

    def test_legacy_checks_require_same_charset_and_values(self):
        self.assertTrue(compare.compare_compatibility(self.root, "trial"))
        headers = self.root / "trial/compatibility.tsv"
        original = headers.read_text()
        headers.write_text(original.replace("ISO-8859-1", "UTF-8"))
        self.assertFalse(compare.compare_compatibility(self.root, "trial"))
        headers.write_text(original)
        (self.root / "trial/login.body").write_bytes(b"<return/>")
        self.assertFalse(compare.compare_compatibility(self.root, "trial"))
        headers.write_text(original + original.splitlines(keepends=True)[1])
        with self.assertRaisesRegex(ValueError, "Incomplete or repeated"):
            compare.compare_compatibility(self.root, "trial")

    def write(self, provider, *, body=b'<s:body xmlns:s="urn:test"/>', status="200", group="call",
              dispatch="true", exact="true", profile="published", content="text/xml;charset=UTF-8"):
        path = self.root / provider
        path.mkdir(exist_ok=True)
        (path / "alive.body").write_bytes(body)
        (path / "alive.request").write_bytes(b"<request/>")
        (path / "cases.tsv").write_text(
            "key\tgroup\texpected\tstatus\texact\tdispatch\tprofile\tvary\tcontentType\n"
            f"alive\t{group}\t200\t{status}\t{exact}\t{dispatch}\t{profile}\tX-Carlos-XML-Profile\t{content}\n")

    def matches(self, provider="trial"):
        return compare.compare(self.root, provider, self.valid)

    def test_matching_responses_pass(self):
        self.assertTrue(self.matches())

    def test_equivalent_xml_keeps_bytes_diagnostic_only_for_metro(self):
        self.write("trial", body=b'<m:body xmlns:m="urn:test"/>', exact="false")
        self.assertTrue(self.matches())
        self.assertIn("False\tTrue\tTrue\tTrue\tTrue", (self.root / "trial/comparison.tsv").read_text())

    def test_rest_still_requires_exact_bytes(self):
        with patch.object(compare, "COUNTS", {"rest": 1}):
            self.write("control", group="rest")
            self.write("trial", group="rest", body=b'<m:body xmlns:m="urn:test"/>', exact="false")
            self.assertFalse(self.matches())

    def test_status_invocation_payload_and_headers_are_independent(self):
        self.write("trial", content='text/xml; charset="utf-8"')
        self.assertTrue(self.matches())
        for change in (dict(status="500"), dict(dispatch="false"), dict(body=b"<other/>"),
                       dict(profile="-"), dict(content="text/xml;charset=latin1"), dict(body=b"<broken>")):
            with self.subTest(change):
                self.write("trial", **change)
                self.assertFalse(self.matches())

    def test_schema_or_request_drift_is_not_hidden_by_matching_responses(self):
        self.valid["trial", "alive"] = False
        self.assertFalse(self.matches())
        (self.root / "trial/alive.request").write_bytes(b"<different/>")
        with self.assertRaisesRegex(ValueError, "Different SOAP requests"):
            self.matches()
        self.valid["control", "alive"] = False
        with self.assertRaisesRegex(ValueError, "Control failed WSDL"):
            self.matches()

    def test_fault_and_wsdl_references_resolve_namespaces(self):
        for group, template in (
                ("fault", '<faultcode xmlns:{0}="{1}">{0}:Client</faultcode>'),
                ("wsdl", '<part xmlns:{0}="{1}" element="{0}:operation"/>')):
            with self.subTest(group):
                expected = compare.xml(template.format("a", "urn:test").encode(), group)
                self.assertEqual(expected, compare.xml(template.format("other", "urn:test").encode(), group))
                self.assertNotEqual(expected, compare.xml(template.format("a", "urn:wrong").encode(), group))
        self.assertNotEqual(compare.xml(b"<return> value </return>", "call"),
                            compare.xml(b"<return>value</return>", "call"))

    def test_report_only_tolerates_only_metro_differences(self):
        self.write("trial", profile="-")
        with self.assertRaises(SystemExit):
            compare.main([str(self.root)])
        compare.main([str(self.root), "--report-only"])

    def test_metro_mismatch_does_not_hide_incomplete_compatibility_replay(self):
        self.write("trial", profile="-")
        report = self.root / "trial/compatibility.tsv"
        report.write_text(report.read_text().splitlines(keepends=True)[0])
        for options in ([], ["--report-only"]):
            with self.subTest(options=options), self.assertRaisesRegex(ValueError, "Incomplete or repeated"):
                compare.main([str(self.root), *options])

    def test_bad_baseline_or_incomplete_replay_is_an_error(self):
        self.write("control", profile="-")
        with self.assertRaisesRegex(ValueError, "control XML profile"):
            self.matches()
        self.write("control", exact="false")
        with self.assertRaisesRegex(ValueError, "Invalid control"):
            self.matches()
        self.write("control")
        path = self.root / "trial/cases.tsv"
        header, row = path.read_text().splitlines(keepends=True)
        for rows in (header, header + row + row):
            path.write_text(rows)
            with self.assertRaisesRegex(ValueError, "Incomplete or repeated"):
                self.matches()


class WireSchemaTest(unittest.TestCase):
    def test_published_schema_rejects_wrong_operation_and_wrong_type(self):
        with TemporaryDirectory() as work:
            root = Path(work)
            wsdl = Path(__file__).resolve().parents[4] / "src/main/resources/wsdl/published/SystemInfoService.wsdl"
            key = "SystemInfoService.getServerTimeGmtOffset"
            envelope = ('<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" '
                        'xmlns:c="http://ws.oscarehr.org/"><s:Body>{}</s:Body></s:Envelope>')
            request = envelope.format("<c:getServerTimeGmtOffset/>")
            result = envelope.format("<c:getServerTimeGmtOffsetResponse><return>1</return>"
                                     "</c:getServerTimeGmtOffsetResponse>")
            for provider in PROVIDERS:
                path = root / provider
                path.mkdir()
                (path / (key + ".request")).write_text(request)
                (path / (key + ".body")).write_text(result if provider != "trial" else result.replace(">1<", ">x<"))
            (root / "control/SystemInfoService.body").write_bytes(wsdl.read_bytes())
            (root / "control/cases.tsv").write_text(f"key\tgroup\nSystemInfoService\twsdl\n{key}\tcall\n")
            self.assertEqual(compare.schema_results(root), {
                ("control", key): True, ("trial", key): False})
            (root / "trial" / (key + ".body")).write_text(result)
            (root / "trial" / (key + ".request")).write_text(envelope.format("<c:isAlive/>"))
            self.assertFalse(compare.schema_results(root)["trial", key])


if __name__ == "__main__":
    unittest.main()
