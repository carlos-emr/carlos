/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';

/**
 * Evidence about a program that cannot be run: which of its page and record sources differ from a program that can.
 * It shows what the source says, not what a clinician sees, so its status is always "blocked".
 */
const fs = require('node:fs');
const path = require('node:path');
const {spawnSync} = require('node:child_process');
const evidence = require('./evidence');

const NAMES = /\bname\s*=\s*["']([A-Za-z_][\w.-]*)["']/g;
const FORM_CLASS = /(?:formClass\s*=\s*|factory\(\s*)"(\w+)"/;

/** Files of a source tree by lower case name, because the old menus do not always use the file's case. The form folders win. */
function index(folder, found = new Map()) {
    for (const entry of fs.readdirSync(folder, {withFileTypes: true})) {
        const at = path.join(folder, entry.name), name = entry.name.toLowerCase();
        if (entry.isDirectory()) index(at, found);
        else if (!found.has(name) || path.basename(folder) === 'form') found.set(name, at);
    }
    return found;
}

/** The page of the menu, the pages it forwards to or includes, and the class that reads and writes the record. */
function sources(root, starts) {
    const files = index(path.join(root, 'src/main/webapp'), index(path.join(root, 'src/main/java'))), found = new Map(), waiting = [...starts];
    while (waiting.length) {
        const name = waiting.pop().toLowerCase(), file = files.get(name);
        if (!file || found.has(name)) continue;
        const text = fs.readFileSync(file, 'utf8');
        found.set(name, {file, text});
        if (!name.endsWith('.jsp')) continue;
        for (const [, next] of text.matchAll(/(?:forward\(|include\s+(?:file|page)\s*=\s*)["']([\w.-]+\.jspf?)/g)) waiting.push(next);
        const record = FORM_CLASS.exec(text);
        if (record) waiting.push(`Frm${record[1]}Record.java`);
    }
    return found;
}

function changedLines(a, b) {
    const run = spawnSync('diff', ['-bB', '--speed-large-files', a, b], {encoding: 'utf8', maxBuffer: 1 << 28});
    const count = mark => run.stdout.split('\n').filter(line => line.startsWith(mark)).length;
    return {removed: count('<'), added: count('>')};
}

function sourceEvidence({root, workflow, region, variant, starts, first, second, reason, harness}) {
    const started = new Date().toISOString(), [a, b] = [first, second].map(p => sources(p.source, starts)), files = [], findings = [];
    for (const name of new Set([...a.keys(), ...b.keys()])) {
        const x = a.get(name), y = b.get(name);
        if (!x || !y) { files.push({name, only: x ? 'first' : 'second'}); findings.push({check: 'source', control: name, kind: x ? 'only-first' : 'only-second', expected: x ? 'present' : null, actual: y ? 'present' : null}); continue; }
        const same = x.text === y.text, change = same ? {removed: 0, added: 0} : changedLines(x.file, y.file);
        files.push({name, sha256: [x, y].map(f => evidence.sha256(f.text)), ...change});
        if (change.removed || change.added) findings.push({check: 'source', control: name, kind: 'different', expected: `${change.removed} lines`, actual: `${change.added} lines`});
        const [left, right] = [x, y].map(f => new Set([...f.text.matchAll(NAMES)].map(m => m[1])));
        for (const control of left) if (!right.has(control)) findings.push({check: 'source-control', page: name, control, kind: 'only-first', expected: control, actual: null});
        for (const control of right) if (!left.has(control)) findings.push({check: 'source-control', page: name, control, kind: 'only-second', expected: null, actual: control});
    }
    return evidence.write(root, workflow, {workflow: workflow.id, label: workflow.label, wave: workflow.wave, region, variant, program: second.id, build: second.version, sourceMode: 'source', scenario: 'source',
        started, harness, comparedWith: first.version, status: 'blocked', reason: `source evidence only: ${reason}${b.size ? '' : `; no file named ${starts.join(', ')} was found`}`, sources: files, findings, finished: new Date().toISOString()});
}

module.exports = {sources, sourceEvidence};
