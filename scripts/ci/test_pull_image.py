#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Exercise the real image-pull script without contacting a container registry."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

SCRIPT = Path(__file__).resolve().parents[2] / '.github/actions/dev-container/pull-image.sh'


class PullImageTest(unittest.TestCase):
    def classify(self, scenario, expected_pulls=1, *, diagnostic=None):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / 'pom.xml').write_text('<project><release>25</release></project>\n')
            docker = root / 'docker'
            docker.write_text('''#!/bin/bash
case "$1" in
 pull)
  echo pull >> "$PULL_ATTEMPTS"
  case "$SCENARIO" in
   missing) echo 'manifest unknown' >&2; exit 1;;
   denied) echo 'access denied' >&2; exit 1;;
   eof-once|http-429-once|rate-limit-once)
    if [ "$(wc -l < "$PULL_ATTEMPTS")" -eq 1 ]; then
     case "$SCENARIO" in
      eof-once) echo 'Error response from daemon: Get "https://ghcr.io/v2/example/blobs/sha256:abcd?signature=fixture-signature": EOF' >&2;;
      http-429-once) echo 'Error response from daemon: received unexpected HTTP status: 429' >&2;;
      rate-limit-once) echo 'Error response from daemon: 429 Too Many Requests' >&2;;
     esac
     exit 1
    fi;;
   unavailable)
    echo 'Error response from daemon: received unexpected HTTP status: 503 Service Unavailable' >&2
    exit 1;;
  esac;;
 tag) if [ "$SCENARIO" = tag-failure ]; then exit 1; fi;;
 run)
  case "$SCENARIO" in
   old-jdk) echo 'openjdk version "21.0.8"' >&2;;
   unknown-jdk) exit 1;;
   *) echo 'openjdk version "25.0.1"' >&2;;
  esac;;
esac
''')
            docker.chmod(0o700)
            sleep = root / 'sleep'
            sleep.write_text('#!/bin/sh\nexit 0\n')
            sleep.chmod(0o700)
            output = root / 'output'
            pull_attempts = root / 'pull-attempts'
            env = {**os.environ, 'PATH': str(root) + os.pathsep + os.environ['PATH'],
                   'SCENARIO': scenario, 'IMAGE': 'fixture/dev:latest', 'GITHUB_OUTPUT': str(output),
                   'PULL_ATTEMPTS': str(pull_attempts)}
            result = subprocess.run(['bash', str(SCRIPT)], cwd=root, env=env, check=True,
                                    capture_output=True, text=True)
            self.assertEqual(len(pull_attempts.read_text().splitlines()), expected_pulls)
            self.assertNotIn('fixture-signature', result.stdout)
            if diagnostic is not None:
                self.assertIn(diagnostic, result.stdout)
            return dict(line.split('=', 1) for line in output.read_text().splitlines())

    def test_matching_jdk_uses_pulled_image(self):
        self.assertEqual(self.classify('matching'), {'pulled': 'true', 'reason': 'success'})

    def test_old_jdk_builds_current_toolchain(self):
        self.assertEqual(self.classify('old-jdk'), {'pulled': 'false', 'reason': 'not-found'})

    def test_unreadable_jdk_builds_current_toolchain(self):
        self.assertEqual(self.classify('unknown-jdk'), {'pulled': 'false', 'reason': 'not-found'})

    def test_missing_image_builds_locally(self):
        self.assertEqual(self.classify('missing'), {'pulled': 'false', 'reason': 'not-found'})

    def test_registry_denial_fails(self):
        self.assertEqual(self.classify('denied'), {'pulled': 'false', 'reason': 'error'})

    def test_registry_eof_retries_the_pull(self):
        self.assertEqual(self.classify('eof-once', expected_pulls=2, diagnostic='?[redacted]": EOF'),
                         {'pulled': 'true', 'reason': 'success'})

    def test_registry_rate_limit_retries_the_pull(self):
        for scenario, diagnostic in [('http-429-once', 'HTTP status: 429'),
                                     ('rate-limit-once', '429 Too Many Requests')]:
            with self.subTest(scenario=scenario):
                self.assertEqual(self.classify(scenario, expected_pulls=2, diagnostic=diagnostic),
                                 {'pulled': 'true', 'reason': 'success'})

    def test_registry_unavailable_exhausts_retries(self):
        self.assertEqual(self.classify('unavailable', expected_pulls=3), {'pulled': 'false', 'reason': 'error'})

    def test_failed_tag_fails(self):
        self.assertEqual(self.classify('tag-failure'), {'pulled': 'false', 'reason': 'error'})

    def test_missing_required_inputs_fail_without_reporting_fallback(self):
        for variable in ('IMAGE', 'GITHUB_OUTPUT'):
            with self.subTest(variable=variable), tempfile.TemporaryDirectory() as directory:
                output = Path(directory) / 'output'
                env = {**os.environ, 'IMAGE': 'fixture/dev:latest',
                       'GITHUB_OUTPUT': str(output)}
                del env[variable]
                result = subprocess.run(['bash', str(SCRIPT)], cwd=directory, env=env,
                                        capture_output=True, text=True)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn(variable, result.stderr)
                self.assertFalse(output.exists())


if __name__ == '__main__':
    unittest.main()
