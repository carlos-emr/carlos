#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Qualify the source-rendered Portal booking panel for one province."""
import argparse
import os
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
import uuid

import defusedxml.ElementTree as ET

import release_verification as gate
from command_evidence import relative_file
from git_environment import separate_checkout_environment
from junit_evidence import EvidenceError
from package_lifecycle import require_checkout_playwright
from process_group import run_process_group


CHECK = 'portal-booking-prompt-rendered'
JASPER_TEST = 'PortalBookingPromptJspIntegrationTest'
JASPER_CLASS = 'io.github.carlos_emr.carlos.integration.patientportal.web.' + JASPER_TEST
JASPER_METHOD = 'shouldOmitBookingRequests_whenPortalIsOffAndPreserveAuthorizedEnabledPanel'
JASPER_REPORT = f'reports/TEST-{JASPER_CLASS}.xml'
ASSERTIONS = ('candidate-and-province-bound', 'fresh-jasper-renders', 'strict-browser-result', 'portal-request-counts')


def captures(directory, province, invocation):
    hashes = {}
    for mode in ('off', 'enabled'):
        path = relative_file(directory, f'portal-{mode}.html')
        marker = f'<!-- portal-booking-render {invocation} {province} {mode} -->\n'.encode()
        with path.open('rb') as stream:
            if stream.read(len(marker)) != marker or not stream.read(1):
                raise EvidenceError('Jasper render is empty or belongs to another invocation')
        hashes[mode] = gate.digest(path)
    return hashes


def require_browser_proof(directory, province, invocation, expected_captures):
    proof = gate.read_json(relative_file(directory, 'portal-browser.json'))
    counts = {'disabledRequests': 0, 'enabledRequests': 1, 'enabledValidPosts': 1}
    if (proof != dict(invocation=invocation, province=province, captures=expected_captures, **counts)
            or any(type(proof[key]) is not int for key in counts)):
        raise EvidenceError('Browser verdict does not match this province, invocation, or fresh Jasper renders')


def require_jasper_report(directory):
    with relative_file(directory, JASPER_REPORT).open('rb') as stream:
        report = ET.parse(stream, forbid_dtd=True).getroot()
    cases = report.findall('testcase')
    if (report.tag != 'testsuite' or report.get('name') != JASPER_CLASS
            or report.get('tests') != '1' or any(report.get(key) != '0' for key in ('failures', 'errors', 'skipped'))
            or len(cases) != 1 or cases[0].get('classname') != JASPER_CLASS
            or cases[0].get('name') != JASPER_METHOD
            or any(child.tag not in ('system-out', 'system-err') for child in cases[0])):
        raise EvidenceError('The exact Jasper render test did not pass exactly once')


def render(root, source, build, directory, environment):
    git = {'cwd': root, 'env': separate_checkout_environment(), 'check': True, 'timeout': 120}
    try:
        subprocess.run(['git', 'worktree', 'add', '--detach', str(build), source['commit']], **git)
        maven = ['mvn', '-B', '-ntp', '-Dgroups=', f'-Dtest={JASPER_TEST}#{JASPER_METHOD}', '-Dtest.forkCount=1',
                 f'-Dtest.reportsDirectory={directory / "reports"}', 'test']
        if run_process_group(maven, cwd=build, env=environment, timeout=1800, grace=15,
                             track_descendants=True).returncode:
            raise EvidenceError('The selected Jasper render test failed')
        if source != gate.source_identity(build):
            raise EvidenceError('Jasper candidate changed during rendering')
        require_jasper_report(directory)
    finally:
        # Remove only the detached checkout created inside this invocation.
        if (build / '.git').is_file():
            subprocess.run(['git', 'worktree', 'remove', '--force', str(build)], **git)


def qualify(profile, output):
    root = gate.ROOT
    directory = output.parent
    prerequisites = ('browser.xml', 'portal-browser.json', 'portal-render-source.json', JASPER_REPORT)
    if directory.stat().st_mode & 0o077 or any((directory / name).exists() for name in (output.name, *prerequisites)):
        raise EvidenceError('Portal render evidence needs a fresh private run directory')
    require_checkout_playwright(root, gate.read_json)
    source = gate.source_identity(root)
    if not source['clean']:
        raise EvidenceError('Portal render qualification needs committed candidate source')
    invocation = uuid.uuid4().hex
    with TemporaryDirectory(prefix='render-', dir=directory) as scratch:
        capture_dir = Path(scratch) / 'captures'
        environment = {**separate_checkout_environment(), 'CARLOS_PORTAL_PROMPT_RENDER_DIR': str(capture_dir),
                       'CARLOS_PORTAL_PROMPT_RENDER_PROVINCE': profile,
                       'CARLOS_PORTAL_PROMPT_RENDER_INVOCATION': invocation, 'PORTAL_OFF_REQUESTS': '0',
                       'CARLOS_PORTAL_PROMPT_BROWSER_PROOF': str(directory / 'portal-browser.json')}
        render(root, source, Path(scratch) / 'candidate', directory, environment)
        hashes = captures(capture_dir, profile, invocation)
        argv = ['node', 'scripts/run-playwright-suite.js', '--strict-release', '--only', CHECK, '--province', profile,
                '--junit', str(directory / 'browser.xml')]
        if run_process_group(argv, cwd=root, env=environment, timeout=180, grace=15,
                             track_descendants=True).returncode:
            raise EvidenceError('The named Portal Chromium check failed')
        result = gate.browser_results(relative_file(directory, 'browser.xml'),
                                      {'selectedProfile': profile, 'selection': [CHECK], 'requireLockedChromium': True},
                                      root, require_all_selected=True)
        if not result['ready'] or source != gate.source_identity(root) or hashes != captures(capture_dir, profile, invocation):
            raise EvidenceError('Candidate, render inputs, or browser outcome changed during qualification')
        require_browser_proof(directory, profile, invocation, hashes)

    gate.write_json(directory / 'portal-render-source.json',
                    dict(source=source, province=profile, invocation=invocation, captures=hashes))
    gate.write_json(output, {'schemaVersion': 1, 'assertions': dict.fromkeys(ASSERTIONS, True),
                            'inputs': [{'path': name, 'sha256': gate.digest(relative_file(directory, name))}
                                       for name in prerequisites]})


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--profile', choices=('ON', 'BC'), required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    qualify(args.profile, args.output.absolute())
