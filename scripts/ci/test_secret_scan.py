# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Check the secret scan's actual Git patch stream on a local merge."""
import os
from pathlib import Path
import subprocess
import tempfile
import textwrap
import unittest


WORKFLOW = Path(__file__).resolve().parents[2] / ".github/workflows/secret-scan.yml"


class SecretScanTest(unittest.TestCase):
    def test_merge_edits_and_intermediate_side_branch_changes_are_scanned(self):
        step = WORKFLOW.read_text().split("      - name: Scan commit range for secrets\n", 1)[1]
        script = textwrap.dedent(step.split("        run: |\n", 1)[1].split("\n      - name:", 1)[0])
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            repo = root / "repo"
            repo.mkdir()

            def git(*args):
                return subprocess.check_output(["git", *args], cwd=repo, text=True).strip()

            git("init", "-q", "-b", "base")
            git("config", "user.name", "CI Fixture")
            git("config", "user.email", "fixture@example.test")
            git("config", "commit.gpgSign", "false")
            (repo / "base.txt").write_text("outside-range\n")
            git("add", "base.txt")
            git("commit", "-qm", "base")
            base = git("rev-parse", "HEAD")
            git("checkout", "-qb", "topic")
            (repo / "topic.txt").write_text("intermediate-change\n")
            git("add", "topic.txt")
            git("commit", "-qm", "topic")
            (repo / "topic.txt").write_text("final-change\n")
            git("commit", "-qam", "replace intermediate change")
            git("checkout", "-q", "base")
            git("merge", "--no-ff", "--no-commit", "topic")
            (repo / "resolution.txt").write_text("merge-only-change\n")
            git("add", "resolution.txt")
            git("commit", "-qm", "merge")

            # Mirror Gitleaks 8.30.1's git log invocation without downloading a binary.
            scanner = root / "gitleaks/gitleaks"
            scanner.parent.mkdir()
            scanner.write_text("""#!/usr/bin/env bash
set -euo pipefail
[[ "$1" == git && "$2" == --log-opts=* ]]
read -ra opts <<< "${2#--log-opts=}"
exec git log -p -U0 "${opts[@]}"
""")
            scanner.chmod(0o700)
            for event in ("pull_request", "workflow_dispatch"):
                with self.subTest(event=event):
                    env = dict(os.environ, RUNNER_TEMP=folder, EVENT_NAME=event, INPUT_BASE_SHA="",
                               PR_BASE_SHA=base, PR_HEAD_SHA=git("rev-parse", "HEAD"))
                    patches = subprocess.check_output(["bash", "-c", script], cwd=repo, env=env, text=True)
                    self.assertIn("+merge-only-change", patches)
                    self.assertIn("+intermediate-change", patches)
                    self.assertNotIn("+outside-range", patches)
