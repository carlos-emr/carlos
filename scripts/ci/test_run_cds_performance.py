#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Workload producers and evidence guards must not manufacture large-import success."""

from collections import Counter
import copy
import importlib.util
import json
import os
from pathlib import Path
import struct
import tempfile
import sys
from types import SimpleNamespace
import unittest
from unittest.mock import patch
import zipfile
from urllib.parse import urlsplit

SPEC = importlib.util.spec_from_file_location(
    "cds_performance", Path(__file__).with_name("run-cds-performance.py")
)
GATE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(GATE)


CI_SPEC = importlib.util.spec_from_file_location(
    "cds_performance_ci", Path(__file__).with_name("run-cds-performance-ci.py")
)
CI = importlib.util.module_from_spec(CI_SPEC)
CI_SPEC.loader.exec_module(CI)


class PerformanceEvidenceTest(unittest.TestCase):
    def test_both_connector_schemes_retain_disposable_database_and_plain_endpoint_guards(self):
        for scheme in ('mysql', 'mariadb'):
            with self.subTest(scheme=scheme):
                self.assertTrue(GATE.is_synthetic_database_endpoint(
                    urlsplit(scheme + '://owned-db:3306/carlos_cds_test')))
                for suffix in ('/clinic', '/carlos_cds_test?option=value', '/carlos_cds_test#fragment'):
                    self.assertFalse(GATE.is_synthetic_database_endpoint(urlsplit(scheme + '://owned-db' + suffix)))
                self.assertFalse(GATE.is_synthetic_database_endpoint(
                    urlsplit(scheme + '://user:password@owned-db/carlos_cds_test')))
        self.assertFalse(GATE.is_synthetic_database_endpoint(urlsplit('postgresql://owned-db/carlos_cds_test')))

    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)

    def test_candidate_war_is_service_readable_under_a_restrictive_umask(self):
        war = self.root / "candidate.war"
        with zipfile.ZipFile(war, "w") as archive:
            # Omit directory entries: extraction must also repair implicit parents.
            archive.writestr("WEB-INF/classes/sample.class", b"candidate bytecode")
            archive.writestr("WEB-INF/lib/runtime.jar", b"candidate dependency")
        private = self.root / "private"
        private.mkdir(mode=0o700)
        secret = private / "credentials"
        secret.write_text("synthetic private material")
        secret.chmod(0o600)
        webapp = self.root / "webapp"
        previous = os.umask(0o077)
        try:
            webapp.mkdir(mode=0o755)
            CI.extract_candidate_war(war, webapp)
        finally:
            os.umask(previous)
        for path in (webapp, *webapp.rglob("*")):
            self.assertEqual(path.stat().st_mode & 0o777, 0o755 if path.is_dir() else 0o644)
        self.assertEqual((webapp / "WEB-INF/classes/sample.class").read_bytes(), b"candidate bytecode")
        self.assertEqual(private.stat().st_mode & 0o777, 0o700)
        self.assertEqual(secret.stat().st_mode & 0o777, 0o600)

    def test_candidate_war_rejects_members_outside_its_owned_mount(self):
        for index, name in enumerate(("../outside", "/absolute", "WEB-INF/../../outside")):
            with self.subTest(name=name):
                war = self.root / (str(index) + ".war")
                with zipfile.ZipFile(war, "w") as archive:
                    archive.writestr(name, b"must never escape")
                webapp = self.root / ("webapp-" + str(index))
                webapp.mkdir()
                with self.assertRaisesRegex(RuntimeError, "unsafe member"):
                    CI.extract_candidate_war(war, webapp)
                self.assertEqual(list(webapp.iterdir()), [])
                self.assertFalse((self.root / "outside").exists())

    def test_valid_pdf_has_real_stream_length_object_offsets_and_terminal_xref(self):
        file = self.root / "source.pdf"
        length, sha256 = GATE.pdf(file, 100000, "explicit-seed")
        data = file.read_bytes()
        self.assertEqual(length, len(data))
        self.assertEqual(sha256, GATE.digest(file))
        self.assertIn(b"/Length 100000 >>\nstream\n", data)
        start = data.index(b">>\nstream\n") + len(b">>\nstream\n")
        self.assertEqual(data[start + 100000 : start + 100000 + 10], b"endstream\n")
        xref = int(data.split(b"startxref\n")[-1].splitlines()[0])
        self.assertTrue(data[xref:].startswith(b"xref\n0 5\n"))
        rows = data[xref:].splitlines()
        for index, row in enumerate(rows[3:7], 1):
            offset = int(row.split()[0])
            self.assertTrue(data[offset:].startswith(str(index).encode() + b" 0 obj"))
        self.assertTrue(data.endswith(b"%%EOF\n"))

    def test_native_publication_requires_group_read_without_other_access(self):
        document = self.root / "published.pdf"
        document.write_bytes(b"owned synthetic document")
        for mode in (0o600, 0o644, 0o660, 0o666):
            document.chmod(mode)
            with self.assertRaises(RuntimeError):
                GATE.native_document_proof(document, self.root)
        document.chmod(0o640)
        self.assertEqual(
            GATE.native_document_proof(document, self.root),
            (document.stat().st_size, GATE.digest(document)),
        )
        link = self.root / "linked.pdf"
        link.symlink_to(document)
        with self.assertRaises(RuntimeError):
            GATE.native_document_proof(link, self.root)

    def test_wait4_preserves_a_short_allocation_peak_and_actual_process_cpu_after_exit(
        self,
    ):
        receipt = self.root / "resources.json"
        child = 'import subprocess,sys;subprocess.run([sys.executable,"-c","x=bytearray(64*1024*1024);x[0]=1;del x"],check=True)'
        code = GATE.supervise(receipt, [sys.executable, "-c", child])
        self.assertEqual(code, 0)
        value = json.loads(receipt.read_text())
        self.assertGreaterEqual(value["largestProcessPeakRssBytes"], 64 * 1024 * 1024)
        self.assertGreater(value["userCpuSeconds"] + value["systemCpuSeconds"], 0)
        self.assertEqual(value["exitCode"], 0)

    def test_capability_probe_cannot_be_mistaken_for_the_actual_owned_import_jvm(self):
        # Verbatim public entry/argument shape from the paired installed companion.
        main = b"io.github.carlos_emr.carlos.demographic.cdsimport.CdsImport"
        probe = [b"java", main, b"--capabilities"]
        actual = [
            b"java",
            main,
            b"--operation",
            b"import",
            b"--provider",
            b"999998",
            b"--input",
            b"/owned/source",
        ]
        self.assertFalse(GATE.is_import_command(probe, "/owned/source", "999998"))
        self.assertTrue(GATE.is_import_command(actual, "/owned/source", "999998"))
        self.assertFalse(GATE.is_import_command(actual, "/different/source", "999998"))
        self.assertFalse(GATE.is_import_command(actual, "/owned/source", "other"))
        runuser = [b"/usr/sbin/runuser", b"-u", b"carlos", b"--", *actual]
        self.assertFalse(GATE.is_import_command(runuser, "/owned/source", "999998"))

    def test_distinct_kernel_resident_peak_interfaces_enforce_same_budget_without_false_ordering(
        self,
    ):
        budget = 1024 * GATE.MIB
        actual = {"exitCode": 0, "largestProcessPeakRssBytes": 502616064}
        self.assertEqual(GATE.enforce_rss_budget(502784000, actual, budget), 502784000)
        for observed, kernel in (
            (budget + 1, actual),
            (502784000, {"exitCode": 0, "largestProcessPeakRssBytes": budget + 1}),
            (502784000, {"exitCode": 4, "largestProcessPeakRssBytes": 502616064}),
            (502784000, {"exitCode": 0}),
            (0, actual),
        ):
            with self.subTest(observed=observed, kernel=kernel):
                with self.assertRaises(RuntimeError):
                    GATE.enforce_rss_budget(observed, kernel, budget)

    def test_candidate_scan_retains_live_jvm_when_another_descendant_exits(self):
        command = [
            b"java",
            b"io.github.carlos_emr.carlos.demographic.cdsimport.CdsImport",
            b"--operation",
            b"import",
            b"--input",
            b"/owned/source",
            b"--provider",
            b"999998",
        ]
        for missing_file in ("stat", "cmdline", "status"):
            for error in (FileNotFoundError, ProcessLookupError, PermissionError):
                with self.subTest(missing_file=missing_file, error=error):

                    def read(path, *args, **kwargs):
                        pid = int(path.parent.name)
                        if pid == 101 and path.name == missing_file:
                            raise error()
                        if path.name == "stat":
                            return f"{pid} (java) S 100 0"
                        if path.name == "status":
                            return "Uid:\t999\n"
                        return b"\0".join(command) if pid != 100 else b"supervisor\0"

                    with (
                        patch.object(
                            Path,
                            "iterdir",
                            return_value=iter(
                                [Path("/proc") / str(pid) for pid in (100, 101, 102)]
                            ),
                        ),
                        patch.object(
                            Path, "read_text", autospec=True, side_effect=read
                        ),
                        patch.object(
                            Path, "read_bytes", autospec=True, side_effect=read
                        ),
                    ):
                        if error is PermissionError:
                            with self.assertRaises(PermissionError):
                                GATE.import_candidates(
                                    100, "/owned/source", "999998", 999
                                )
                        else:
                            self.assertEqual(
                                GATE.import_candidates(
                                    100, "/owned/source", "999998", 999
                                ),
                                [(102, command)],
                            )

    def test_normal_process_disappearance_is_distinct_from_an_unreadable_live_process(
        self,
    ):
        for error in (FileNotFoundError, ProcessLookupError):
            with (
                self.subTest(error=error),
                patch.object(Path, "read_text", side_effect=error),
            ):
                self.assertIsNone(GATE.service_sample(123456))
        with patch.object(Path, "read_text", side_effect=PermissionError):
            with self.assertRaises(PermissionError):
                GATE.service_sample(123456)
        stat = "123456 (java) Z " + " ".join("0" for _ in range(20))
        with patch.object(
            Path, "read_text", side_effect=[stat, "State:\tZ (zombie)\nUid:\t999\n"]
        ):
            self.assertIsNone(GATE.service_sample(123456))

    def test_memory_disappearing_before_zombie_state_requires_confirmed_exit(self):
        def stat(flags: int, started: str = "7") -> str:
            fields = ["R", "1", "0", "0", "0", "0", str(flags)] + ["0"] * 12 + [started]
            return "123456 (java) " + " ".join(fields)

        missing = "State:\tR (running)\nUid:\t999\n"
        for final in (stat(4), FileNotFoundError(), ProcessLookupError()):
            with self.subTest(final=final):
                with patch.object(
                    Path, "read_text", side_effect=[stat(0), missing, final]
                ):
                    self.assertIsNone(GATE.service_sample(123456))
        with patch.object(Path, "read_text", side_effect=[stat(0), missing, stat(0)]):
            with self.assertRaisesRegex(RuntimeError, "live service JVM"):
                GATE.service_sample(123456)
        with patch.object(
            Path, "read_text", side_effect=[stat(0), missing, stat(4, started="8")]
        ):
            with self.assertRaisesRegex(RuntimeError, "identity changed"):
                GATE.service_sample(123456)
        with patch.object(
            Path, "read_text", side_effect=[stat(0), missing, PermissionError()]
        ):
            with self.assertRaises(PermissionError):
                GATE.service_sample(123456)
        complete = missing + "VmRSS:\t23 kB\nVmHWM:\t34 kB\n"
        with patch.object(Path, "read_text", side_effect=[stat(0), complete]):
            self.assertEqual(
                GATE.service_sample(123456),
                {"started": "7", "uid": 999, "rss": 23 * 1024, "highWater": 34 * 1024},
            )

    def test_large_pdf_shape_uses_bounded_stream_lengths_and_complete_dynamic_xref(
        self,
    ):
        file = self.root / "multiple.pdf"
        GATE.pdf(file, 5000, "multi", max_stream_bytes=1024)
        data = file.read_bytes()
        lengths = [
            int(value) for value in __import__("re").findall(rb"/Length (\d+)", data)
        ]
        self.assertEqual(sum(lengths), 5000)
        self.assertTrue(all(value <= 1024 for value in lengths))
        self.assertEqual(len(lengths), 5)
        self.assertIn(b"/Contents [4 0 R 5 0 R 6 0 R 7 0 R 8 0 R]", data)
        self.assertIn(b"xref\n0 9\n", data)
        self.assertIn(b"/Size 9 /Root 1 0 R", data)

    def test_gc_proof_requires_multiple_numeric_monotonic_samples_and_real_time_deltas(
        self,
    ):
        log = self.root / "gc.log"
        header = "Timestamp S0C YGC YGCT FGC FGCT GCT\n"
        log.write_text(header + "0.1 0 1 0.1 0 0 0.1\n1.1 0 2 0.2 0 0 0.2\n")
        proof = GATE.gc_evidence(log)
        self.assertEqual(proof["samples"], 2)
        self.assertAlmostEqual(proof["delta"]["GCT"], 0.1)
        for body in (
            "0.1 0 1 0.1 0 0 0.1\n",
            "jstat process disappeared\n",
            "0.1 0 1 NaN 0 0 0.1\n1.1 0 2 0.2 0 0 0.2\n",
            "0.1 0 2 0.2 0 0 0.2\n1.1 0 1 0.1 0 0 0.1\n",
        ):
            log.write_text(header + body)
            with self.assertRaises((RuntimeError, ValueError)):
                GATE.gc_evidence(log)

    def test_scaling_cases_have_real_valid_wire_occurrences_and_both_payload_representations(
        self,
    ):
        case = GATE.generate_case(self.root, "small", "ABCDEF0001", 2, 3, 10000)
        self.assertEqual(
            (2, 6, 6, 4),
            (case["patients"], case["notes"], case["labs"], case["documents"]),
        )
        self.assertEqual(
            case["sourceBytes"], sum(row["bytes"] for row in case["members"])
        )
        expected = Counter(row["sha256"] for row in case["members"] if row["document"])
        self.assertEqual(sum(expected.values()), 2)
        self.assertEqual(len(expected), 2)
        self.assertIn(
            b"<FilePath>", (Path(case["source"]) / "patient-000000.xml").read_bytes()
        )
        self.assertIn(
            b"<cdsd:Media>", (Path(case["source"]) / "patient-000000.xml").read_bytes()
        )
        xml = (Path(case["source"]) / "patient-000000.xml").read_bytes()
        self.assertEqual(xml.count(b"<Reports><Format>Binary</Format>"), 2)
        self.assertEqual(
            xml.count(b"<FileExtensionAndVersion>PDF</FileExtensionAndVersion>"), 2
        )

    def test_streamed_zip_retains_exact_original_members_and_declares_actual_zip64_sizes(
        self,
    ):
        case = GATE.generate_case(
            self.root, "zip", "ABCDEF0002", 2, 0, 10000, archive=True
        )
        self.assertFalse((self.root / "zip").exists())
        with zipfile.ZipFile(case["source"]) as archive:
            self.assertEqual(archive.testzip(), None)
            self.assertEqual(
                set(archive.namelist()), {row["member"] for row in case["members"]}
            )
            for row in case["members"]:
                data = archive.read(row["member"])
                self.assertEqual(len(data), row["bytes"])
                self.assertEqual(
                    __import__("hashlib").sha256(data).hexdigest(), row["sha256"]
                )
                if row["member"].endswith(".xml"):
                    self.assertIn(
                        b"<Format>Binary</Format><FileExtensionAndVersion>PDF</FileExtensionAndVersion><FilePath>",
                        data,
                    )
            first = archive.infolist()[0]
            with Path(case["source"]).open("rb") as source:
                source.seek(first.header_offset)
                header = source.read(30)
                self.assertEqual(struct.unpack("<I", header[18:22])[0], 0xFFFFFFFF)

    def test_missing_storage_is_an_explicit_failure_not_a_skip_or_logical_byte_counter(
        self,
    ):
        with patch.object(
            GATE.shutil, "disk_usage", return_value=type("Usage", (), {"free": 1024})()
        ):
            with self.assertRaisesRegex(RuntimeError, "STORAGE_PREREQUISITE"):
                GATE.storage_admission(self.root, 20 * GATE.GIB)

    def test_clean_receipt_requires_all_delivery_release_and_exact_run_proofs(self):
        run = "12345678-1234-1234-1234-123456789abc"
        result = {
            "event": "RESULT",
            "runId": run,
            "cleanComplete": True,
            "clinicalComplete": True,
            "reportsDelivered": True,
            "cleanupComplete": True,
            "resumeRequested": False,
            "maintenanceReleasePending": False,
            "maintenanceReleaseState": "RELEASED",
        }
        rows = [{"event": "ACCEPTED", "runId": run}, result]
        self.assertEqual(GATE.complete_result(rows), result)
        for key in result.keys() - {"event", "runId"}:
            with self.subTest(key=key):
                changed = dict(result)
                changed.pop(key)
                with self.assertRaises(RuntimeError):
                    GATE.complete_result([rows[0], changed])
        with self.assertRaises(RuntimeError):
            GATE.complete_result([*rows, rows[0]])

    def test_incomplete_and_overlong_operational_rows_refuse(self):
        log = self.root / "operator.log"
        for data in ('{"event":"ACCEPTED"}', "x" * 65537 + "\n"):
            log.write_text(data)
            with self.assertRaises(RuntimeError):
                GATE.rows(log)

    def test_atomic_evidence_replacement_preserves_protected_mode_and_refuses_symlinks(
        self,
    ):
        output = self.root / "proof.json"
        GATE.private_json(output, {"state": "RUNNING"}, exclusive=True)
        GATE.private_json(output, {"state": "PASSED"})
        self.assertEqual(json.loads(output.read_text()), {"state": "PASSED"})
        self.assertEqual(output.stat().st_mode & 0o777, 0o600)
        with self.assertRaises(RuntimeError):
            GATE.private_json(output, {}, exclusive=True)
        link = self.root / "link"
        link.symlink_to(output)
        with self.assertRaises(RuntimeError):
            GATE.private_json(link, {})

    def test_failure_evidence_retains_code_locations_without_exception_messages_or_secrets(
        self,
    ):
        sentinel = "synthetic-private-password-and-SQL"
        try:
            raise RuntimeError(sentinel)
        except RuntimeError as failure:
            evidence = GATE.safe_failure(failure)
        self.assertEqual(evidence["exceptionClass"], "RuntimeError")
        self.assertTrue(evidence["codeLocations"])
        self.assertNotIn(sentinel, json.dumps(evidence))

    def test_operator_failure_projection_retains_finite_reason_and_receipt_but_withholds_raw_startup_lines(
        self,
    ):
        log = self.root / "operator.log"
        hidden = "synthetic-private-password-and-SQL"
        log.write_text(
            "CDS_BOOTSTRAP: "
            + hidden
            + "\n"
            + hidden
            + "\n"
            + "CDS_REASON: safeCode=CDS_INPUT_DISK_RESERVE outcomeUnknown=false\n"
            + json.dumps(
                {
                    "event": "RESULT",
                    "cleanComplete": False,
                    "state": "REVIEW_REQUIRED",
                    "unexpectedPrivateField": hidden,
                }
            )
            + "\n"
        )
        proof = GATE.operator_projection(log)
        self.assertEqual(
            proof["diagnosticPrefixes"], {"CDS_BOOTSTRAP": 1, "CDS_REASON": 1}
        )
        self.assertEqual(
            proof["reasonCodes"],
            [{"code": "CDS_INPUT_DISK_RESERVE", "outcomeUnknown": False}],
        )
        self.assertEqual(proof["events"][0]["state"], "REVIEW_REQUIRED")
        self.assertNotIn(hidden, json.dumps(proof))

    def test_progress_is_counted_without_retaining_source_or_unknown_progress_fields(
        self,
    ):
        log = self.root / "progress.log"
        log.write_text(
            "".join(
                json.dumps({"event": "PROGRESS", "private": "do-not-publish"}) + "\n"
                for _ in range(3)
            )
        )
        proof = GATE.operator_projection(log)
        self.assertEqual(proof["progressEvents"], 3)
        self.assertEqual(proof["events"], [])
        self.assertNotIn("do-not-publish", json.dumps(proof))

    def test_whole_source_validation_refuses_a_different_source_or_incomplete_process(
        self,
    ):
        source = self.root / "original.xml"
        source.write_bytes(b"original bytes")
        valid = {
            "sourceSha256": GATE.digest(source),
            "sourceBytes": source.stat().st_size,
            "records": 1,
            "fields": 2,
            "decodedBinaryBytes": 3,
            "valuesBytes": 4,
        }

        def response(value, code=0):
            return SimpleNamespace(
                returncode=code,
                stdout="CDS_WORKLOAD_VALIDATED:" + json.dumps(value) + "\n",
                stderr="",
            )

        with patch.object(GATE.subprocess, "run", return_value=response(valid)) as run:
            proof = GATE.production_workload_validation(
                source, self.root / "spool", "java", "private-classpath"
            )
            self.assertEqual(proof["sourceSha256"], valid["sourceSha256"])
            self.assertEqual(run.call_args.args[0][1], "-Xmx64m")
        for changed in (
            {**valid, "sourceSha256": "0" * 64},
            {**valid, "sourceBytes": 1},
            {**valid, "records": 0},
            {**valid, "decodedBinaryBytes": 5},
            {**valid, "fields": True},
            {**valid, "unexpected": "source-content"},
        ):
            with self.subTest(changed=changed):
                with patch.object(
                    GATE.subprocess, "run", return_value=response(changed)
                ):
                    with self.assertRaises(RuntimeError):
                        GATE.production_workload_validation(
                            source, self.root / "spool", "java", "private-classpath"
                        )
        with patch.object(GATE.subprocess, "run", return_value=response(valid, 2)):
            with self.assertRaises(RuntimeError):
                GATE.production_workload_validation(
                    source, self.root / "spool", "java", "private-classpath"
                )

    def test_statement_digest_evidence_is_bounded_hashed_and_counts_actual_deltas(self):
        key = "a" * 32
        shape = "b" * 64
        other = "c" * 32
        before = GATE.statement_digest_snapshot(
            [[key, shape, "LEDGER_READ", "4", "100"]]
        )
        after = GATE.statement_digest_snapshot(
            [
                [key, shape, "LEDGER_READ", "9", "180"],
                [other, "d" * 64, "TRANSACTION_CONTROL", "3", "20"],
            ]
        )
        delta = GATE.statement_digest_delta(before, after)
        self.assertEqual(delta["statementCount"], 8)
        self.assertEqual(
            delta["countsByClass"], {"LEDGER_READ": 5, "TRANSACTION_CONTROL": 3}
        )
        self.assertEqual(delta["digests"][0]["timerPicoseconds"], 80)
        for bad in (
            [],
            [["OVERFLOW", shape, "OTHER", "1", "0"]],
            [[key, shape, "SELECT private", "1", "0"]],
            [[key, shape, "OTHER", "-1", "0"]],
            [[key, shape, "OTHER", "1", "0"]] * (GATE.SERVER_DIGESTS_SIZE + 1),
            [[key, shape, "OTHER", "1", "0"]] * 2,
        ):
            with self.subTest(bad=str(bad)[:100]):
                with self.assertRaises(RuntimeError):
                    GATE.statement_digest_snapshot(bad)
        for changed in (
            {},
            {key: {**after[key], "count": 3}},
            {key: {**after[key], "shapeSha256": "f" * 64}},
        ):
            with self.assertRaises(RuntimeError):
                GATE.statement_digest_delta(before, changed)

    def test_digest_inventory_is_accepted_at_the_size_the_server_was_started_with_and_refused_above(
        self,
    ):
        # A harness that reads fewer digests than its own server keeps refuses a complete
        # inventory; one that reads more would not notice that the server had dropped some.
        size = GATE.SERVER_DIGESTS_SIZE
        rows = [
            [f"{number:032x}", "b" * 64, "OTHER", "1", "0"] for number in range(size + 1)
        ]
        self.assertEqual(len(GATE.statement_digest_snapshot(rows[:size])), size)
        with self.assertRaisesRegex(RuntimeError, "inventory capacity exceeded"):
            GATE.statement_digest_snapshot(rows)
        self.assertTrue(
            GATE.STATEMENT_DIGEST_SQL.endswith(f" ORDER BY DIGEST LIMIT {size + 1}")
        )
        self.assertEqual(CI.SERVER_DIGESTS_SIZE, size)
        self.assertIn(
            '"--performance-schema-digests-size=" + str(SERVER_DIGESTS_SIZE)',
            Path(CI.__file__).read_text(),
        )

    def test_metric_client_output_bound_holds_a_full_inventory_of_the_longest_rows(self):
        longest = ["f" * 64, "f" * 64, max(GATE.STATEMENT_CLASSES, key=len), "9" * 20, "9" * 20]
        self.assertEqual(len(GATE.statement_digest_snapshot([longest])), 1)
        self.assertLessEqual(
            len("\t".join(longest) + "\n") * GATE.SERVER_DIGESTS_SIZE, GATE.METRIC_OUTPUT_BYTES
        )

    def test_only_finite_nonnegative_query_budget_comparison_may_defer_to_later_verified_cases(
        self,
    ):
        self.assertEqual(GATE.verified_query_budget_status(3000, 3000), "PASSED")
        self.assertEqual(
            GATE.verified_query_budget_status(3054, 3000), "FAILED_QUERY_BUDGET"
        )
        for actual, budget in (
            (-1, 3000),
            (3, 0),
            (None, 3000),
            (True, 3000),
            (3, "3000"),
        ):
            with self.subTest(actual=actual, budget=budget):
                with self.assertRaises(RuntimeError):
                    GATE.verified_query_budget_status(actual, budget)

    def test_budget_charges_the_import_but_not_harness_statements_inside_the_counter_window(
        self,
    ):
        self.assertEqual(GATE.budgeted_import_queries(2217, 208), 2009)
        self.assertEqual(GATE.budgeted_import_queries(7, 7), 0)
        self.assertEqual(GATE.budgeted_import_queries(0, 0), 0)
        for total, harness in (
            (-1, 0),
            (5, -1),
            (5, 6),
            (None, 0),
            (5, None),
            (True, 0),
            (5, False),
            (5.0, 1),
            ("5", 1),
        ):
            with self.subTest(total=total, harness=harness):
                with self.assertRaises(RuntimeError):
                    GATE.budgeted_import_queries(total, harness)

    def test_top_digest_projection_keeps_complete_totals_and_explicit_omitted_counts_within_artifact_bound(
        self,
    ):
        complete = GATE.statement_digest_snapshot(
            [
                [f"{number:032x}", "b" * 64, "LEDGER_READ", str(number + 1), "3"]
                for number in range(70)
            ]
        )
        delta = GATE.statement_digest_delta({}, complete)
        self.assertEqual(len(delta["digests"]), 64)
        self.assertEqual(delta["digestShapeCount"], 70)
        self.assertEqual(delta["omittedDigestShapeCount"], 6)
        self.assertEqual(delta["statementCount"], sum(range(1, 71)))
        self.assertEqual(delta["omittedStatementCount"], sum(range(1, 7)))
        self.assertEqual(delta["omittedTimerPicoseconds"], 18)
        self.assertEqual(
            delta["statementCount"],
            sum(row["count"] for row in delta["digests"])
            + delta["omittedStatementCount"],
        )
        self.assertEqual(delta["countsByClass"], {"LEDGER_READ": sum(range(1, 71))})
        self.assertRegex(delta["completeDigestSetSha256"], r"^[0-9a-f]{64}$")
        changed = {key: dict(value) for key, value in complete.items()}
        changed[f"{0:032x}"]["timerPicoseconds"] += 1
        self.assertNotEqual(
            delta["completeDigestSetSha256"],
            GATE.statement_digest_delta({}, changed)["completeDigestSetSha256"],
        )
        self.assertLess(len(json.dumps(delta)) * 3 * 9, 1 << 20)

    def test_all_nine_cases_and_startup_fit_actual_indented_public_proof_for_pass_and_query_failure(
        self,
    ):
        # Complete field shape from the actual owned 211 scaling artifact, with
        # run identifiers/hashes anonymized. Keep all native/report/resource
        # fields, not just the new digest projection, in this capacity check.
        fixture = (
            Path(__file__).resolve().parents[2]
            / "src/test/resources/demographic/cds-performance-proof-shape.json"
        )
        proof = json.loads(fixture.read_text())
        original = proof["cases"][0]
        digests = GATE.statement_digest_delta(
            {},
            GATE.statement_digest_snapshot(
                [
                    [
                        f"{number:064x}",
                        "f" * 64,
                        "TRANSACTION_CONTROL",
                        str(number + 1),
                        "9" * 20,
                    ]
                    for number in range(70)
                ]
            ),
        )
        proof["cases"] = []
        for number in range(9):
            case = copy.deepcopy(original)
            case["label"] = "case-" + str(number)
            case["statementDigests"] = digests
            for phase in ("SUBMISSION", "ACCEPTED"):
                case["observedMilestoneCounters"][phase][
                    "statementDigestsSinceCaseStart"
                ] = digests
            case["sourceValidation"] = [
                dict(
                    sourceSha256="f" * 64,
                    sourceBytes=89480052,
                    records=3,
                    fields=17,
                    decodedBinaryBytes=67109326,
                    valuesBytes=67109469,
                    validator="actual CdsXmlParser/pinned schema/default limits; no DB or clinical write",
                    heapMiB=64,
                    elapsedSeconds=4.6,
                )
            ]
            case.update(
                completedCgroupCounters=proof["initialCgroupCounters"],
                verificationElapsedSeconds=60.0,
                sourceBytesPerImportSecond=1000000.0,
                distinctDocumentDigests=2,
                remainingDiskBytes=999999999999999,
            )
            proof["cases"].append(case)
        proof["startupSqlControl"] = {
            "statementDigests": digests,
            "beforeCounters": original["beforeCounters"],
            "afterCounters": original["afterCounters"],
            "operatorEvidence": original["operatorEvidence"],
            "candidateSha256": "f" * 64,
            "configurationSha256": "f" * 64,
            "operation": "status of a fresh unknown submission; no import requested",
            "scope": "exclusive per-command global counter window; includes counter observer overhead; no automatic budget subtraction",
            "sameConfiguredNamespace": "synthetic-performance",
            "sameConfiguredProfile": "synthetic-performance",
            "elapsedSeconds": 30.0,
            "exitCode": 4,
            "observerSqlInvocationsDuringWindow": 10,
            "globalQueries": 1000,
            "status": "VERIFIED_READ_ONLY",
            "nativeAndLedgerUnchanged": True,
        }
        proof["finalCgroupCounters"] = proof["initialCgroupCounters"]
        proof["cgroupMemoryPeakIncludingFileCache"] = "999999999999999"
        for state in ("PASSED", "FAILED_QUERY_BUDGET"):
            with self.subTest(state=state):
                proof["status"] = "PASSED" if state == "PASSED" else "FAILED"
                proof["queryBudgetFailureCases"] = (
                    []
                    if state == "PASSED"
                    else [case["label"] for case in proof["cases"]]
                )
                for case in proof["cases"]:
                    case["status"] = state
                output = self.root / (state + ".json")
                GATE.private_json(output, proof, exclusive=True)
                self.assertEqual(len(json.loads(output.read_text())["cases"]), 9)
                self.assertLess(output.stat().st_size, 1 << 20)

    def test_an_oom_or_counter_reset_stops_before_any_query_only_failure_may_continue(
        self,
    ):
        initial = {
            "memory.events": {"oom": "0", "oom_kill": "0", "oom_group_kill": "0"}
        }
        GATE.require_no_cgroup_oom(initial, initial)
        for key in initial["memory.events"]:
            with self.subTest(key=key):
                with self.assertRaises(RuntimeError):
                    GATE.require_no_cgroup_oom(
                        initial,
                        {"memory.events": {**initial["memory.events"], key: "1"}},
                    )
        with self.assertRaises(RuntimeError):
            GATE.require_no_cgroup_oom({"memory.events": {"oom": "1"}}, initial)
        for key in initial["memory.events"]:
            missing = {
                "memory.events": {
                    name: value
                    for name, value in initial["memory.events"].items()
                    if name != key
                }
            }
            with self.assertRaises(RuntimeError):
                GATE.require_no_cgroup_oom(missing, missing)

    def test_unavailable_auxiliary_measurement_does_not_hide_actual_terminal_failure_codes(
        self,
    ):
        evidence = {}

        def missing():
            raise RuntimeError("private GC failure message")

        GATE.capture_evidence(evidence, "gc", missing)
        GATE.capture_evidence(
            evidence, "diagnosticCodes", lambda: ["CDS_SOURCE_SNAPSHOT_FAILED"]
        )
        self.assertEqual(evidence["diagnosticCodes"], ["CDS_SOURCE_SNAPSHOT_FAILED"])
        self.assertEqual(
            evidence["failureEvidenceErrors"]["gc"]["exceptionClass"], "RuntimeError"
        )
        self.assertNotIn("private GC failure message", json.dumps(evidence))

    def test_technical_operation_failure_keeps_reconciliation_state_and_code_locations_without_messages(
        self,
    ):
        hidden = "private-source-SQL-and-password"
        value = {
            "code": "CDS_OPERATION_FAILED",
            "clinicalAcceptance": "RECONCILE_DURABLE_STATE",
            "causes": [
                {
                    "type": "java.nio.file.FileSystemException",
                    "frames": ["package.Service#accept:42"],
                    "message": hidden,
                    "sqlState": "HY000",
                    "vendorCode": 28,
                }
            ],
            "privateDetail": hidden,
        }
        projected = GATE.technical_failure_projection(value)
        self.assertEqual(projected["clinicalAcceptance"], "RECONCILE_DURABLE_STATE")
        self.assertNotIn(hidden, json.dumps(projected))
        log = self.root / "stderr.log"
        log.write_text("CDS_TECHNICAL: " + json.dumps(value) + "\n")
        actual = GATE.operator_projection(log)
        self.assertEqual(
            actual["technicalFailureEvidence"][0]["causes"][0]["type"],
            "java.nio.file.FileSystemException",
        )
        self.assertNotIn(hidden, json.dumps(actual))
        empty = GATE.technical_failure_projection({**value, "causes": []})
        self.assertTrue(empty["technicalDetailsUnavailable"])
        self.assertEqual(empty["clinicalAcceptance"], "RECONCILE_DURABLE_STATE")
        for changed in (
            {**value, "clinicalAcceptance": "NOT_STARTED"},
            {
                **value,
                "causes": [
                    {"type": "java.io.IOException", "frames": ["message " + hidden]}
                ],
            },
            {
                **value,
                "causes": [
                    {"type": "java.io.IOException", "frames": ["a.B#method:1"] * 33}
                ],
            },
        ):
            with self.assertRaises(RuntimeError):
                GATE.technical_failure_projection(changed)

    def test_stopped_import_line_projects_its_cause_chain_beside_the_diagnostic_code(self):
        # The one-shot import CLI prints this after an unclean RESULT (CdsImportCli.technicalLine).
        value = {
            "code": "CDS_OPERATION_FAILED",
            "clinicalAcceptance": "RECONCILE_DURABLE_STATE",
            "diagnosticCode": "UNIT_DATABASE_WRITE_FAILED",
            "stage": "EXECUTION",
            "causes": [
                {
                    "type": "java.sql.SQLTransactionRollbackException",
                    "sqlState": "40001",
                    "vendorCode": 1213,
                    "frames": [
                        "org.mariadb.jdbc.ClientPreparedStatement#executeInternal:254"
                    ],
                }
            ],
        }
        log = self.root / "stopped.log"
        log.write_text("CDS_TECHNICAL: " + json.dumps(value) + "\n")
        actual = GATE.operator_projection(log)
        self.assertEqual(actual["technicalEvidenceErrors"], [])
        cause = actual["technicalFailureEvidence"][0]["causes"][0]
        self.assertEqual(cause["sqlState"], "40001")
        self.assertEqual(cause["vendorCode"], 1213)

    def test_startup_control_cannot_treat_an_acceptance_or_generic_error_as_readonly_baseline(
        self,
    ):
        good = {
            "events": [{"event": "INITIALIZING", "operation": "status"}],
            "reasonCodes": [
                {"code": "SUBMISSION_OUTCOME_NOT_YET_KNOWN", "outcomeUnknown": True}
            ],
        }
        GATE.require_startup_control(4, good)
        for code, evidence in (
            (0, good),
            (2, good),
            (4, {**good, "events": good["events"] + [{"event": "ACCEPTED"}]}),
            (
                4,
                {
                    **good,
                    "reasonCodes": [{"code": "CDS_RUNTIME", "outcomeUnknown": True}],
                },
            ),
            (
                4,
                {
                    **good,
                    "reasonCodes": [
                        {
                            "code": "SUBMISSION_OUTCOME_NOT_YET_KNOWN",
                            "outcomeUnknown": False,
                        }
                    ],
                },
            ),
        ):
            with self.subTest(code=code, evidence=evidence):
                with self.assertRaises(RuntimeError):
                    GATE.require_startup_control(code, evidence)

    def test_resource_samples_preserve_unknown_inventory_and_observed_peaks_after_completion(
        self,
    ):
        run = "12345678-1234-1234-1234-123456789abc"
        calls = []
        responses = iter(
            [
                [["12", "2", "3"]],
                [["0", "-1", "0"]],
                [["14", "3", "5"]],
                [["1", "514", "256"]],
                [["11", "1", "0"]],
                [["1", "514", "0"]],
            ]
        )

        def query(statement):
            calls.append(statement)
            return next(responses)

        summary = {"maxObservedPendingUnits": None}
        initial = GATE.resource_observation(query, self.root, run)
        self.assertIsNone(initial["pendingUnits"])
        self.assertIsNone(initial["expectedUnits"])
        GATE.retain_resource_observation(summary, initial)
        self.assertIsNone(summary["maxObservedPendingUnits"])
        GATE.retain_resource_observation(
            summary, GATE.resource_observation(query, self.root, run)
        )
        GATE.retain_resource_observation(
            summary, GATE.resource_observation(query, self.root, run)
        )
        self.assertEqual(summary["maxObservedPendingUnits"], 256)
        self.assertEqual(summary["last"]["pendingUnits"], 0)
        self.assertEqual(summary["maxObservedThreadsConnected"], 14)
        self.assertEqual(summary["maxObservedActiveTransactionAgeSeconds"], 5)
        self.assertEqual(summary["samples"], 3)
        self.assertEqual(summary["unsealedOrNotAcceptedSamples"], 1)
        self.assertEqual(summary["sealedInventorySamples"], 2)
        self.assertGreaterEqual(summary["minimumObservedFreeInodes"], 0)
        self.assertEqual(len(calls), 6)
        self.assertNotIn("trx_query", " ".join(calls).lower())

    def test_resource_samples_refuse_missing_live_metrics_and_impossible_sealed_backlog(
        self,
    ):
        run = "12345678-1234-1234-1234-123456789abc"
        for response in ([], [["1", "2"]], [["1", "NaN", "2"]]):
            with self.subTest(response=response):
                with self.assertRaises(RuntimeError):
                    GATE.resource_observation(lambda _: response, self.root, None)
        responses = iter([[["1", "1", "0"]], [["1", "4", "5"]]])
        with self.assertRaisesRegex(RuntimeError, "impossible backlog"):
            GATE.resource_observation(lambda _: next(responses), self.root, run)


if __name__ == "__main__":
    unittest.main()
