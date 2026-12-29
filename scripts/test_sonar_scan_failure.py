# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""The failure diagnostic must describe only this invocation and must preserve the scanner's exit status."""
import contextlib
import io
import json
import os
from pathlib import Path
import subprocess
import tempfile
import textwrap
import unittest
from unittest.mock import patch
from urllib.error import HTTPError

import sonar_scan_failure as scanner


class ScannerFailureTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.temp = Path(temp.name)
        self.metadata = self.temp / "sonar-scan-task.properties"
        self.metadata.write_text("projectKey=carlos-emr_carlos\nceTaskId=abc-123\nceTaskUrl=https://untrusted.invalid/private\n")

    def test_gate_uses_verified_task_analysis_and_only_public_field_types(self):
        requests = []

        def fetch(path, params):
            requests.append((path, params))
            if path == "/api/ce/task":
                return {"task": {"id": "abc-123", "componentKey": scanner.PROJECT, "analysisId": "analysis-123",
                                 "status": "SUCCESS", "errorMessage": "private source"}}
            return {"projectStatus": {"status": "ERROR", "conditions": [
                {"status": "OK", "metricKey": "coverage"},
                {"status": "ERROR", "metricKey": "new_coverage", "actualValue": "77.8", "errorThreshold": "80",
                 "comparator": "LT", "source": "private source"},
                {"status": "WARN", "metricKey": "custom", "actualValue": "private source"}]}}

        report = {}
        scanner.collect(report, self.metadata, fetch)
        self.assertEqual([("/api/ce/task", {"id": "abc-123"}),
                          ("/api/qualitygates/project_status", {"analysisId": "analysis-123"})], requests)
        self.assertEqual("analysis-123", report["task"]["analysisId"])
        self.assertEqual([{"metric": "new_coverage", "status": "ERROR", "comparator": "LT",
                           "actualValue": "77.8", "errorThreshold": "80"},
                          {"metric": "custom", "status": "WARN"}], report["qualityGate"]["failedConditions"])
        self.assertNotIn("private", json.dumps(report))

    def test_rejects_mismatched_tasks_and_never_substitutes_the_latest_analysis(self):
        task = {"id": "abc-123", "componentKey": scanner.PROJECT, "status": "FAILED",
                "errorMessage": "synthetic-secret java.lang.OutOfMemoryError", "analysisId": "older"}
        for values in ({"id": "other"}, {"componentKey": "another-project"}, {"status": "UNKNOWN"}):
            with self.subTest(values=values), self.assertRaises(ValueError):
                scanner.collect({}, self.metadata, lambda _path, _params: {"task": {**task, **values}})
        report = {}
        scanner.collect(report, self.metadata, lambda _path, _params: {"task": task})
        self.assertEqual({"task": {"id": "abc-123", "status": "FAILED", "signals": ["Scanner exhausted memory"]}}, report)
        self.metadata.write_text("projectKey=other\nceTaskId=abc-123")
        with self.assertRaises(ValueError):
            scanner.collect({}, self.metadata, lambda *_: self.fail("unexpected API request"))

    def test_report_upload_timeout_is_distinct_from_a_quality_gate_timeout(self):
        self.assertEqual(["Connection failed or timed out"], scanner.signals([
            "Caused by: java.net.http.HttpTimeoutException: request timed out"
        ]))

    def test_failed_api_still_publishes_scanner_evidence_without_secrets(self):
        output = io.StringIO()
        env = {"RUNNER_TEMP": str(self.temp), "SONAR_TOKEN": "synthetic-secret", "SCANNER_EXIT_CODE": "23",
               "GITHUB_STEP_SUMMARY": str(self.temp / "summary")}
        with patch.dict(os.environ, env), contextlib.redirect_stdout(output):
            with patch("sys.argv", ["scanner", "--capture"]), patch("sys.stdin", io.StringIO(
                    "Could not transfer artifact via https://host.invalid/private?token=synthetic-secret: status code: 429\n")):
                scanner.main()
            with patch("sys.argv", ["scanner"]), patch.object(scanner, "fetch_sonar", side_effect=HTTPError(
                    "https://private.invalid", 403, "synthetic-secret", {}, None)):
                scanner.main()
        report = json.loads((self.temp / "sonar-scan-failure.json").read_text())
        self.assertEqual(23, report["scannerExitCode"])
        self.assertEqual(["Maven dependency or plugin resolution failed", "HTTP 429 rate limit"], report["scannerSignals"])
        self.assertEqual("SonarCloud returned HTTP 403", report["taskLookup"])
        retained = output.getvalue() + (self.temp / "summary").read_text() + json.dumps(report)
        self.assertNotIn("synthetic-secret", retained)
        self.assertNotIn("private", retained)

    def test_workflow_preserves_scanner_exit_and_leaves_a_missing_submission_explicit(self):
        root = Path(__file__).resolve().parents[1]
        workflow = (root / ".github/workflows/sonarcloud.yml").read_text()
        step = workflow.split("- name: Analyze compiled project with SonarCloud", 1)[1].split("\n      - name:", 1)[0]
        script = textwrap.dedent(step.split("        run: |\n", 1)[1])
        docker = self.temp / "docker"
        docker.write_text('#!/bin/sh\nprintf "scanner completed its call\\n"\nexit "$FAKE_SCANNER_STATUS"\n')
        docker.chmod(0o700)
        env = {**os.environ, "PATH": str(self.temp) + os.pathsep + os.environ["PATH"],
               "GITHUB_OUTPUT": str(self.temp / "output"), "GITHUB_EVENT_NAME": "pull_request", "PR_NUMBER": "7199",
               "PR_BRANCH": "branch", "PR_BASE": "release", "GITHUB_RUN_ID": "8", "GITHUB_RUN_ATTEMPT": "2",
               "RUNNER_TEMP": str(self.temp)}
        for status in (0, 23):
            result = subprocess.run(["bash", "-e", "-o", "pipefail", "-c", script], env={**env, "FAKE_SCANNER_STATUS": str(status)},
                                    cwd=root, capture_output=True, text=True, check=False)
            self.assertEqual(status, result.returncode, result.stderr)
            self.assertIn("scanner completed its call", result.stderr)
            self.assertIn(f"exit_code={status}\n", (self.temp / "output").read_text())
        self.metadata.unlink()
        report = {}
        scanner.collect(report, self.metadata, lambda *_: self.fail("unexpected API request"))
        self.assertEqual("Scanner did not produce task metadata", report["taskLookup"])


if __name__ == "__main__":
    unittest.main()
