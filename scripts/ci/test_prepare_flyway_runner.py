# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Regression checks for locked dependency downloads in disposable database jobs."""
import importlib.util
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

SPEC = importlib.util.spec_from_file_location("runner", Path(__file__).with_name("prepare-flyway-runner.py"))
runner = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(runner)


class FlywayDownloadTest(unittest.TestCase):
    def test_only_rate_limiting_uses_mirror(self):
        for rc, status in ((0, "200"), (22, "404"), (28, "000"), (22, "429")):
            with self.subTest(status=status), patch.object(runner.subprocess, "run") as run:
                run.return_value = subprocess.CompletedProcess(["curl"], rc, stdout=status)
                if rc and status != "429":
                    with self.assertRaises(subprocess.CalledProcessError):
                        runner.download("group/lib.jar", Path("out.jar"))
                else:
                    runner.download("group/lib.jar", Path("out.jar"))
                self.assertEqual(run.call_count, 2 if status == "429" else 1)
                self.assertEqual(run.call_args_list[0].args[0][-1], "https://repo.maven.apache.org/maven2/group/lib.jar")
                if status == "429":
                    self.assertEqual(run.call_args.args[0][-1], "https://storage.googleapis.com/maven-central/maven2/group/lib.jar")
                    self.assertTrue(run.call_args.kwargs["check"])

    def test_bad_mirror_bytes_still_fail_the_dependency_lock(self):
        def fetch(command, **kwargs):
            if "--write-out" in command:
                return subprocess.CompletedProcess(command, 22, stdout="429")
            Path(command[command.index("--output") + 1]).write_bytes(b"incorrect dependency")

        with tempfile.TemporaryDirectory() as work, patch.object(runner.subprocess, "run", side_effect=fetch):
            with self.assertRaisesRegex(ValueError, "checksum mismatch"):
                runner.libraries(Path(work) / "lib", None)
