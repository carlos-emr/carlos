#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-only
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU Affero General Public License as
# published by the Free Software Foundation, version 3 of the License.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
# GNU Affero General Public License for more details.
#
# You should have received a copy of the GNU Affero General Public License
# along with this program. If not, see <https://www.gnu.org/licenses/>.
#
# CARLOS EMR Project
# https://github.com/carlos-emr/carlos
"""Inventory native JSP interactions against reviewed, data-only form packages."""
import argparse
from collections import Counter
from dataclasses import dataclass, field
import hashlib
from html.parser import HTMLParser
import io
import json
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[1]
DOCS = ROOT / 'docs/native-forms'
BASE = 'd09ece3dacb5cb3c127aa31cbb79ed88452aeb0c'
WEB = 'src/main/webapp/'
HEAD = 'WEB-INF/jsp/includes/global-head.jspf'
MODAL = 'WEB-INF/jsp/form/demographicMeasurementModal.jsp'
SHARED = {
    'js/global.js': 'global',
    'share/javascript/Oscar.js': 'Oscar',
    'share/javascript/carlos-ajax.js': 'ajax',
    'library/jquery/jquery-3.7.1.min.js': 'jQuery',
    'library/jquery/jquery-compat.js': 'compat',
    'library/bootstrap/5.3.8/js/bootstrap.bundle.min.js': 'Bootstrap',
    'csrfguard': 'CSRF',
}
OPTIONAL = {
    'js/carlosTextCounter.js': 'counter',
    'js/multiselect-dropdown.js': 'multi',
    'library/jquery/jquery-ui-1.14.2.min.js': 'UI',
    'share/javascript/forms/forms-timed-autosave.js': 'timer',
    'share/calendar/calendar.js': 'dates',
    'share/calendar/calendar-setup.js': 'setup',
    'share/calendar/lang/{locale}': 'locale',
    'share/calendar/lang/calendar-en.js': 'English',
}
RETIRE = {
    'form/formScripts.js': 'study',
    'js/formBCAR2020Record.js': 'antenatal',
    'js/jquery.are-you-sure.js': 'dirty',
    'share/javascript/mouseover.js': 'hover',
}
ALIASES = SHARED | OPTIONAL | RETIRE
# Markers for manual verification. Neither an AST nor a count of runtime calls.
SIGNALS = {
    'eval': r'\beval\s*\(|\bnew\s+Function\s*\(',
    'index': r"\.elements\s*\[\s*(?:\d+|[a-zA-Z_$])",
    'popup': r'\b(?:window\.open|pop\w*|showModalDialog)\s*\(',
    'request': r'\b(?:fetch|ajax|XMLHttpRequest|sendBeacon)\s*\(',
    'dialog': r'\b(?:alert|confirm|prompt)\s*\(',
    'calculate': r'\b(?:cal[A-Z]\w*|calc\w*|[a-zA-Z]*[Ss]core)\s*\(',
    'print': r'\b\w*[Pp]rint\w*\s*\(',
    'timer': r'\b(?:setTimeout|setInterval|FormsTimedAutosave)\s*\(',
}
CODE = re.compile(r'<script\b|javascript\s*:|\bon(?:click|load|change|blur)\s*=|\beval\s*\(', re.I)


def require(condition, message):
    if not condition:
        raise ValueError(message)


def sources():
    """Use reviewed JSP sets, including alternative entry points and subpages."""
    forms = {}
    for line in (DOCS / 'capabilities.md').read_text().splitlines():
        if not line.startswith('| `'):
            continue
        key, label, behavior, test, links = [part.strip() for part in line.strip('|').split('|')]
        key = key.strip('`')
        pages = re.findall(r'/blob/' + BASE + '/' + WEB + r'([\w./-]+\.jsp)\)', links)
        require(key not in forms and pages and len(pages) == len(set(pages)), f'Invalid references for {key}')
        forms[key] = (pages, test.partition('. ')[0].rstrip('.') + '.')
    require(len(forms) == 61, 'Reconcile the full native form inventory before refreshing the audit')
    return forms


def baseline(paths):
    ordered = sorted(paths)
    specs = ''.join(f'{BASE}:{WEB}{name}\n' for name in ordered)
    output = subprocess.check_output(['git', 'cat-file', '--batch'], input=specs.encode(), cwd=ROOT)
    stream = io.BytesIO(output)
    files = {}
    for name in ordered:
        header = stream.readline().split()
        require(len(header) == 3 and header[1] == b'blob', f'Missing baseline source {name}')
        data = stream.read(int(header[2]))
        require(stream.read(1) == b'\n', 'Invalid git batch response')
        files[name] = data.decode('utf-8', errors='replace')
    return files


def package(directory):
    key = directory.name
    manifest = json.loads((directory / 'manifest.json').read_text())
    paths = list(directory.rglob('*'))
    require(not any(path.is_symlink() for path in paths), f'Unexpected symlink in {key}')
    files = {path.relative_to(directory).as_posix(): path for path in paths if path.is_file()}
    require(set(files) == set(manifest['sha256']) | {'manifest.json'}, f'File inventory mismatch in {key}')
    payloads = {}
    for name, digest in manifest['sha256'].items():
        path = files[name]
        require(path.suffix in ('.json', '.png', '.pdf', '.md'), f'Unexpected file type in {key}')
        data = path.read_bytes()
        require(hashlib.sha256(data).hexdigest() == digest, f'Digest mismatch for {key}/{name}')
        if path.suffix == '.json':
            value = json.loads(data)
            require(not CODE.search(json.dumps(value)), f'Inspect potential script content in {key}/{name}')
            payloads[name] = value
    form = payloads['form.json']
    route = payloads['assets/routes.json']
    require(manifest['id'] == form['id'] == route['id'] == key, f'Package identity mismatch in {key}')
    return form, route, payloads['assets/workflow.json'], set(files)


def normalize(source):
    """Mask server expressions before parsing attributes, without expanding JSP loops."""
    source = re.sub(r'<%--.*?--%>', '', source, flags=re.S)
    source = re.sub(r'<%=\s*request\.getContextPath\(\)\s*%>|\$\{pageContext.request.contextPath}', '', source)
    source = re.sub(r'<%@\s*include\s+file="demographicMeasurementModal.jsp"\s*%>', '<measurement-modal>', source)
    source = re.sub(r'<%.*?%>|\$\{[^}]+}', '{dynamic}', source, flags=re.S)
    source = re.sub(r'<fmt:message\b[^>]*>', '{locale}', source, flags=re.S)
    return re.sub(r'<carlos:encode\b[^>]*>', '{value}', source, flags=re.S)


@dataclass
class Counts:
    scripts: Counter = field(default_factory=Counter)
    events: Counter = field(default_factory=Counter)
    inline: int = 0
    functions: int = 0
    registrations: int = 0
    code: list = field(default_factory=list)


class Scanner(HTMLParser):
    def __init__(self, counts):
        super().__init__()
        self.result = counts
        self.inline = False

    def handle_starttag(self, tag, attrs):
        if tag == 'script':
            src = dict(attrs).get('src')
            self.inline = not src
            if src:
                name = src.strip().removeprefix('{dynamic}').lstrip('/')
                require(name in ALIASES, f'Classify additional script {name}')
                self.result.scripts[name] += 1
        if tag == 'measurement-modal':
            self.result.scripts[MODAL] += 1
        for name, value in attrs:
            if not value:
                continue
            if re.fullmatch(r'on[a-z]+', name):
                self.result.events[name] += 1
                self.result.code.append(value)
            elif name == 'href' and value.strip().lower().startswith('javascript:'):
                self.result.events['javascript link'] += 1
                self.result.code.append(value)

    def handle_endtag(self, tag):
        if tag == 'script':
            self.inline = False

    def handle_data(self, data):
        if not self.inline or not data.strip():
            return
        self.result.inline += 1
        code = re.sub(r'/\*.*?\*/|(?m:^\s*//.*?$)', '', data, flags=re.S)
        self.result.functions += len(re.findall(r'\bfunction\s+[\w$]+\s*\(', code))
        self.result.registrations += len(re.findall(
            r'\.(?:addEventListener|on|bind)\s*\(|\.on[a-z]+\s*=(?!=)', code))
        self.result.code.append(code)


def scan(files, names):
    counts = Counts()
    for name in names:
        parser = Scanner(counts)
        parser.feed(normalize(files[name]))
        parser.close()
    return counts


def stats(counts):
    return f'{counts.inline}/{counts.functions}/{sum(counts.events.values())}/{counts.registrations}'


def names(counts, aliases):
    return ', '.join(value for path, value in aliases.items() if counts.scripts[path]) or '–'


def review(forms, packages, files):
    totals = Counter()
    refs = Counter()
    events = Counter()
    rows = []
    for key, (pages, regression) in forms.items():
        form, route, workflow, assets = package(packages[key])
        counts = scan(files, pages)
        totals.update(pages=len(pages), registered=int(bool(route['aliases'])), inline=counts.inline,
                      functions=counts.functions, events=sum(counts.events.values()),
                      registrations=counts.registrations, fields=len(form['fields']))
        refs.update(counts.scripts)
        totals.update({f'uses-{path}': 1 for path in counts.scripts})
        events.update(counts.events)
        code = '\n'.join(counts.code)
        signals = [name for name, pattern in SIGNALS.items() if re.search(pattern, code)]
        totals.update({f'signal-{name}': 1 for name in signals})
        optional = names(counts, OPTIONAL)
        if counts.scripts[MODAL]:
            optional = (optional + ', ' if optional != '–' else '') + 'modal'
        evidence = [str(len(form['fields']))]
        if 'assets/presentation.json' in assets:
            evidence.append('layout')
        if 'assets/rules.json' in assets:
            evidence.append('rules')
        if 'assets/print.json' in assets:
            evidence.append('report')
        if form.get('actions') == ['exit']:
            evidence.append('exit only')
        if not form.get('actions'):
            evidence.append('no action list')
        pending = workflow.get('pendingHostCapabilities', [])
        if pending:
            totals.update({f'pending-{name}': 1 for name in set(pending)})
            evidence.append(f'{len(pending)} pending')
        cells = [f'`{key}`', str(len(pages)), stats(counts), names(counts, SHARED), optional,
                 names(counts, RETIRE), ', '.join(signals) or '–', ', '.join(evidence), regression]
        rows.append('| ' + ' | '.join(cells) + ' |')
    require(totals['registered'] == 55, 'Registry and direct route count changed')
    return totals, refs, events, rows


def report(forms, packages, files):
    head = scan(files, [HEAD])
    require(set(head.scripts) == set(SHARED), 'Review the baseline global head script inventory')
    current = scan({HEAD: (ROOT / WEB / HEAD).read_text()}, [HEAD])
    require(current.scripts == head.scripts, 'Reconcile current and original shared head scripts')
    modal = scan(files, [MODAL])
    totals, refs, events, rows = review(forms, packages, files)
    active = set(ALIASES) - {'csrfguard', 'share/calendar/lang/{locale}'}
    require(active <= set(files), 'Missing source for a script dependency')
    documents = len({name for pages, _ in forms.values() for name in pages})
    output = [
        '# Native form JavaScript dependency review',
        '',
        f'The review covers **{len(forms)} workflows** from the [capability review](capabilities.md), '
        f'including {totals["registered"]} registered and {len(forms) - totals["registered"]} direct. '
        f'It inspects {documents} distinct original JSP files and {totals["fields"]:,} declared fields '
        'in the primary package definitions. The field count excludes alternate historical layouts. '
        'The audit checked package file inventories, manifest digests, allowed file extensions and '
        'common script markers in JSON. It found no executable script files in the packages.',
        '',
        '## What to keep in CARLOS',
        '',
        '- **Shared head.** Load [global-head.jspf](../../src/main/webapp/WEB-INF/jsp/includes/global-head.jspf) '
        'once. It already supplies the Bootstrap 5.3.8 bundle, jQuery 3.7.1, compatibility helpers, '
        'Oscar.js, global.js, CSRF guard and the shared AJAX helper. Bootstrap styling, Font Awesome '
        'and jQuery UI CSS also come from this head. The UI JavaScript widget library is optional. '
        'Check requests, initialization order and duplicate bindings in the actual browser.',
        '- **Optional components.** Use the host date picker for reviewed date formats, locale and '
        'keyboard behavior. The calendar files already adapt Calendar.setup to Flatpickr 4.6.13. '
        'Prefer the supported Flatpickr API for new controls. Test text counters, multiselect and '
        'dialog focus with the historical control limits. Timed autosave needs an explicit adapter '
        'contract for validation, stale edits, in-flight changes, recovery and record identity.',
        f'- **Measurement modal.** The shared [JSP fragment](../../{WEB}{MODAL}) occurs in '
        f'{totals[f"uses-{MODAL}"]} source sets. Its own counts are {stats(modal)} and it loads jQuery. '
        'Avoid loading another copy in the host. Authorize and reconcile each measurement separately.',
        '',
        '## What to replace before retirement',
        '',
        '- **Study helper.** Replace positional form indexes in formScripts.js with named groups, '
        'field limits and explicit per-action completion rules. Support page navigation, focus, '
        'missing answers, escape handling and the original print states.',
        '- **Antenatal script.** Convert the BCAR 2020 dependencies between fields, bulk choices, '
        'disabled controls and conditional prompts into validated configuration. Keep clinical import, '
        'attachments, saved page coordinates and print operations in the authorized host adapter.',
        '- **Unsaved edits and hover layers.** Replace the 2014 are-you-sure plugin with host-owned '
        'dirty state and tested navigation guards. Replace mouseover.js with focusable, dismissible '
        'help that preserves the clinical wording and timing. Keep compatibility bridges only for '
        'pages that still depend on them.',
        f'- **Dynamic evaluation.** {totals["signal-eval"]} source sets contain evaluation markers. '
        'Use typed date handling, bounded decimal calculations and explicit line counting. '
        'Reproduce validated behavior with boundary fixtures. Never execute a submitted value, '
        'a supplied JavaScript expression or a package-provided URL.',
        '- **Privileges and side effects.** Keep authorization, ownership checks, stamp allocation, '
        'report creation and clinical writes on the server. A declared action or a successful script '
        'load provides no evidence that the corresponding save or print is correct.',
        '',
        '## Script references in baseline pages',
        '',
        'Counts cover literal includes in the original pages. A shared file can already be supplied by '
        'the new head even where its baseline count is zero. Each measured dependency requires a '
        'decision before cutover. This inventory does not assess library vulnerabilities.',
        '',
        '| Key | Source path | Decision | Forms | Tags |',
        '|---|---|---|---:|---:|',
    ]
    for family, decision in [(SHARED, 'Load once'), (OPTIONAL, 'Use where required'), (RETIRE, 'Replace')]:
        for path, label in family.items():
            output.append(f'| {label} | `{path}` | {decision} | {totals[f"uses-{path}"]} | {refs[path]} |')
    output += [
        '',
        '## Per-form findings',
        '',
        f'**Counts** give inline script blocks / named functions / event attributes and JavaScript links / '
        f'code registrations. Totals across source sets are {totals["inline"]:,} / {totals["functions"]:,} / '
        f'{totals["events"]:,} / {totals["registrations"]:,}. The separate **JSPs** column counts the '
        'reviewed pages and alternative routes. Each original file is counted once per workflow.',
        '',
        'The event and link breakdown is ' + ', '.join(f'`{name}` {n:,}' for name, n in events.most_common()) + '.',
        '',
        '**Signals** are manual review prompts in inline code and handlers. '
        '`index` includes numeric and variable element lookups, `request` includes explicit AJAX calls, '
        '`calculate` identifies likely formulas and `timer` includes delayed callbacks. '
        'The scanner excludes external library bodies and counts the shared measurement modal separately. '
        'It masks JSP expressions and counts literal tags, named functions and listener patterns without '
        'executing loops, evaluating generated markup or tracing runtime calls. A dash means no match. '
        'Use the original source links in the capability review and a browser trace to resolve false '
        'positives, generated controls, duplicate listeners, dynamic loads and transitive dependencies.',
        '',
        '**Package** starts with primary field count. Layout, rules and report indicate the presence of '
        '`presentation.json`, `rules.json` and `print.json` respectively. Pending counts reflect '
        '`workflow.json` declarations at review time. Absence of a pending list does not qualify a form. '
        'Exit-only or unspecified actions require explicit verification against the host. The last '
        'column gives one focused check per workflow. Run the complete [acceptance plan](capabilities.md) '
        'against CARLOS and each available OSCAR source before removing the legacy route.',
        '',
        '| Package ID | JSPs | Counts | Shared | Optional | Replace | Signals | Package | Retirement check |',
        '|---|---:|---|---|---|---|---|---|---|',
        *rows,
        '',
        '## Declared behavior still requiring verification',
        '',
        '| Package capability | Workflows reporting it pending |',
        '|---|---:|',
    ]
    output.extend(f'| `{key.removeprefix("pending-")}` | {count} |' for key, count in sorted(totals.items())
                  if key.startswith('pending-'))
    output += [
        '',
        '## Reproduce',
        '',
        f'The script reads baseline `{BASE}` from local Git without checking it out and verifies the '
        'two data repositories. From the CARLOS checkout, adjust the two sibling paths as needed. '
        'Omit `--check` to regenerate this document after reviewing package or source changes.',
        '',
        '```sh',
        'python3 scripts/native-form-dependencies.py --forms ../carlos-forms --rourke ../carlos-forms-rourke --check',
        '```',
        '',
    ]
    return '\n'.join(output)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--forms', type=Path, default=ROOT.parent / 'carlos-forms')
    parser.add_argument('--rourke', type=Path, default=ROOT.parent / 'carlos-forms-rourke')
    parser.add_argument('--report', type=Path, default=DOCS / 'dependencies.md')
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    forms = sources()
    packages = {}
    for repo, licensed in [(args.forms, False), (args.rourke, True)]:
        for manifest in sorted(repo.glob('*/manifest.json')):
            key = manifest.parent.name
            require(key not in packages and key.startswith('rourke-') == licensed, f'Misplaced package {key}')
            packages[key] = manifest.parent
    require(packages.keys() == forms.keys(), f'Package mismatch {sorted(packages.keys() ^ forms.keys())}')
    paths = {page for pages, _ in forms.values() for page in pages}
    paths |= set(ALIASES) - {'csrfguard', 'share/calendar/lang/{locale}'}
    files = baseline(paths | {HEAD, MODAL})
    data = report(forms, packages, files)
    if args.check:
        require(args.report.read_text() == data, 'Dependency report is stale')
    else:
        args.report.write_text(data)
    print(f'Verified {len(forms)} native forms and {len(packages)} data packages.')


if __name__ == '__main__':
    main()
