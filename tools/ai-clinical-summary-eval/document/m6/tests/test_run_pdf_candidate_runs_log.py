# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""The PDF runner logs only to the --runs-log it is given, and refuses one it cannot write before anything is read or sent
(supervisor, 4 Dec: no tool reaches the real run log by default). No model is called: every case stops at the log check."""
import contextlib
import io
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import run_pdf_candidate as runner  # noqa: E402

REQUIRED = ["--manifest", "missing-manifest.json", "--plan", "missing-plan.json", "--model", "m", "--provider", "p",
            "--name", "FAKE-test", "--out", "out.jsonl"]


class RunsLog(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.dir = Path(self.temp.name)

    def run_main(self, *extra):
        with mock.patch.object(sys, "argv", ["run_pdf_candidate.py", *REQUIRED, *extra]), \
                contextlib.redirect_stderr(io.StringIO()) as err, self.assertRaises(SystemExit) as stop:
            runner.main()
        return stop.exception.code, err.getvalue()

    def test_the_runs_log_is_required(self):
        code, err = self.run_main()
        self.assertEqual(2, code)
        self.assertIn("--runs-log", err)

    def test_a_log_in_a_missing_folder_is_refused_before_the_manifest_is_read(self):
        code, _ = self.run_main("--runs-log", str(self.dir / "absent" / "runs.log"))
        self.assertIn("--runs-log", str(code))
        self.assertIn("nothing was read or sent", str(code))
        self.assertFalse((self.dir / "absent").exists())

    def test_a_log_that_cannot_be_opened_is_refused(self):
        code, _ = self.run_main("--runs-log", str(self.dir))  # a directory cannot be opened for append
        self.assertIn("cannot be opened for append", str(code))

    def test_the_check_writes_nothing_to_a_writable_log(self):
        log = self.dir / "runs.log"
        log.write_text("earlier line\n", encoding="utf-8")
        self.assertEqual(log, runner.runs_log_ready(log))
        self.assertEqual("earlier line\n", log.read_text(encoding="utf-8"))

    def test_the_runner_never_opens_the_default_log(self):
        squeezed = "".join(Path(runner.__file__).read_text(encoding="utf-8").split())
        self.assertNotIn("RUNS_LOG.open(", squeezed)
        self.assertNotIn("open(RUNS_LOG", squeezed)


if __name__ == "__main__":
    unittest.main()
