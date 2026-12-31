#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Choose Java checks for the tree checked out by the Maven jobs."""
import os
import re
import subprocess


def documentation(path):
    # Some guides are executable specifications or test fixtures.
    if path.startswith(('docs/native-forms/', 'docs/testing/', 'docs/security/',
                        'docs/cds-spec', 'docs/architecture/')) or path in {
            'docs/sig-parser.md', 'docs/ereferral-workqueue.md'}:
        return False
    if '/' not in path:
        return path.endswith('.md')
    return path.startswith('docs/') and path.lower().endswith(
        ('.md', '.mdx', '.txt', '.doc', '.docx', '.pdf', '.png', '.jpg', '.jpeg'))


def rendering(path):
    # Include the matrix harness, build environment, report templates, and the
    # three rendering engines exercised by scripts/check-report-fonts.sh.
    if path.startswith(('.devcontainer/', '.mvn/', 'local_repo/', 'scripts/fonts/',
                        '.github/actions/dev-container/', 'dependencies-lock',
                        'scripts/ci/select_maven_checks', 'scripts/ci/test_select_maven_checks')):
        return True
    if path in {'pom.xml', '.github/workflows/maven-project.yml',
                '.github/report-font-maven-settings.xml', 'scripts/check-report-fonts.sh',
                'scripts/check-rourke-fonts.sh'}:
        return True
    if not path.startswith('src/'):
        return False
    name = path.lower()
    return (name.endswith(('.jrxml', '.jasper', '.ttf', '.otf', '.ttc', '.woff', '.woff2',
                           '.css', 'label.xml', 'daysheet.xml'))
            or any(word in name for word in ('font', 'jasper', 'pdf', 'print', 'report',
                                             'rourke', 'patientendyearstatement', 'billinginvoice')))


def select(base, root='.'):
    # Compare the actual merge result with its first parent on PRs. Unlike
    # workflow path filters, this sees deletions, both sides of moves and the
    # entire diff. A new branch or an unavailable push base gets all checks.
    if not re.fullmatch('[0-9a-f]{40}', base) or base == '0' * 40:
        return True, True
    try:
        diff = subprocess.check_output(
            ['git', 'diff', '--no-renames', '--name-only', '-z', base, 'HEAD', '--'], cwd=root,
            stderr=subprocess.PIPE)
    except subprocess.CalledProcessError:
        print('::warning::Cannot compare the previous tree. Running all Maven checks.')
        return True, True
    paths = [os.fsdecode(p) for p in diff.split(b'\0') if p]
    java = not paths or not all(map(documentation, paths))
    fonts = java and (not paths or any(map(rendering, paths)))
    return java, fonts


if __name__ == '__main__':
    java, fonts = select(os.environ['BASE_SHA'])
    print(f'Java checks: {java}, report font matrix: {fonts}')
    with open(os.environ['GITHUB_OUTPUT'], 'a') as output:
        print(f'java={str(java).lower()}', file=output)
        print(f'fonts={str(fonts).lower()}', file=output)
