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
 * Evidence schema 1: one JSON file per case, where a case is
 *   workflow / region / variant / program / scenario          kind "run"
 *   workflow / region / variant / first-vs-second / scenario  kind "comparison"
 * Files that a case names are stored beside it with their SHA-256. The validator trusts nothing it can calculate again.
 */
const fs = require('node:fs');
const path = require('node:path');
const {createHash} = require('node:crypto');
const {spacesKind} = require('./checks');
const typed = require('./typed');
const visits = require('./visits');

const SCHEMA = 'carlos-native-forms-acceptance/1';
const STATUSES = ['pending', 'pass', 'fail', 'blocked', 'absent'];
const sha256 = data => createHash('sha256').update(data).digest('hex');

/** Digest of a value that does not depend on the order in which its members were written. */
function digest(value) {
    const ordered = v => Array.isArray(v) ? v.map(ordered) : v && typeof v === 'object' ? Object.fromEntries(Object.keys(v).sort().map(k => [k, ordered(v[k])])) : v;
    return sha256(JSON.stringify(ordered(value)) ?? 'null');
}

/** Digest of the harness itself, so that evidence of an older one is recognisable. */
function harnessDigest(folder = __dirname) {
    return digest(Object.fromEntries(fs.readdirSync(folder).filter(f => /\.(js|json)$/.test(f)).sort().map(f => [f, sha256(fs.readFileSync(path.join(folder, f)))])));
}

/** pass needs an observation and no unexplained finding; anything else says what is missing. */
const statusOf = (findings, observed) => !observed ? 'blocked' : findings.some(f => !f.differenceId) ? 'fail' : 'pass';

const caseKey = c => [c.workflow, c.region, c.variant, c.program, c.scenario].join('/');
const folderOf = (root, workflow, region, variant, program) => path.join(root, workflow.package, region, variant, program);

function write(root, workflow, evidence, files = []) {
    const folder = folderOf(root, workflow, evidence.region, evidence.variant, evidence.program);
    fs.mkdirSync(folder, {recursive: true});
    const record = {schema: SCHEMA, kind: 'run', ...evidence, files: files.map(f => ({path: path.relative(folder, f), sha256: sha256(fs.readFileSync(f))}))};
    fs.writeFileSync(path.join(folder, `${evidence.scenario}.json`), JSON.stringify(record, null, 1) + '\n');
    return record;
}

const RESERVED = new Set(['inputs.json']);
function readAll(root) {
    const found = [];
    const walk = folder => {
        for (const entry of fs.readdirSync(folder, {withFileTypes: true})) {
            const at = path.join(folder, entry.name);
            if (entry.isDirectory()) walk(at);
            else if (entry.name.endsWith('.json') && !RESERVED.has(entry.name) && !/\.(words|look)\.json$/.test(entry.name)) {
                try { found.push({at, evidence: JSON.parse(fs.readFileSync(at, 'utf8'))}); } catch (error) { found.push({at, evidence: null, error: error.message}); }
            }
        }
    };
    if (fs.existsSync(root)) walk(root);
    return found;
}

/**
 * Gives the findings on file the ids that the documents list by now, and the status that follows. What was observed stays.
 * @param identify (findings, {workflow, programs, kind}) -> findings
 * @return number of changed files
 */
function classify(root, identify) {
    let changed = 0;
    for (const {at, evidence: e} of readAll(root)) {
        if (!e || e.schema !== SCHEMA || !['pass', 'fail'].includes(e.status)) continue;
        // Evidence written before "spaces", "pushed-off" and "empty-text" were kinds of their own.
        const seen = (typed.judgeAgain(e) || visits.judgeAgain(e) || e.findings).filter(f => f.check !== 'carried' || f.expected || f.actual)
            .map(f => f.kind !== 'spaces' && ['reopened', 'resaved', 'carried', 'row'].includes(f.check) && spacesKind(f.expected, f.actual) ? {...f, kind: spacesKind(f.expected, f.actual)} : f);
        if (!seen.length && !e.findings.length) continue;
        const findings = identify(seen.map(({differenceId, ...finding}) => finding), {workflow: e.workflow, programs: [...e.program.split('-vs-'), e.program], kind: e.kind});
        const next = {...e, findings, status: statusOf(findings, true)};
        if (digest(next) === digest(e)) continue;
        fs.writeFileSync(at, JSON.stringify(next, null, 1) + '\n');
        changed++;
    }
    return changed;
}

/** Problems of one evidence file, each a sentence that names the rule it breaks. */
function problemsOf({at, evidence: e, error}, {differenceIds, verifyFiles = true}) {
    if (!e || typeof e !== 'object') return [`not readable: ${error || 'not an object'}`];
    const problems = [], need = (ok, text) => { if (!ok) problems.push(text); };
    need(e.schema === SCHEMA, 'wrong evidence schema');
    need(['run', 'comparison'].includes(e.kind), 'unknown kind');
    for (const name of ['workflow', 'region', 'variant', 'program', 'scenario', 'started', 'finished', 'harness']) need(typeof e[name] === 'string' && e[name], `${name} is missing`);
    need(STATUSES.includes(e.status), `unknown status ${e.status}`);
    need(Array.isArray(e.findings), 'findings are missing');
    const findings = Array.isArray(e.findings) ? e.findings : [];
    for (const f of findings) {
        if (f.differenceId) need(differenceIds.has(f.differenceId), `difference ${f.differenceId} is in neither document`);
        if (f.intended || f.explained) need(f.differenceId, `${f.control || f.column}: marked as intended without a difference id`);
    }
    const open = findings.filter(f => !f.differenceId);
    if (e.status === 'pass') {
        need(!open.length, `status is pass with ${open.length} unexplained findings`);
        if (e.kind === 'run') {
            need(e.build && e.build.version, 'pass without the program build');
            need(e.settings && Object.keys(e.settings).length, 'pass without the settings of the installation');
            need(e.visit ? e.visit.saves?.length : e.typed ? e.typed.length : e.pages && Object.keys(e.pages).length, 'pass without an observation');
            need(e.scenario === 'inventory' || e.typed || e.visit?.stored || e.refusal || e.record && e.record.row, 'pass without the saved row');
        } else need(e.compared > 0, 'pass without anything compared');
    }
    if (e.status === 'fail') need(open.length, 'status is fail without a finding');
    if (['blocked', 'absent', 'pending'].includes(e.status)) need(e.reason, `${e.status} without a reason`);
    if (e.status === 'absent') need(e.kind !== 'run' || e.proof, 'absent without the check that shows it');
    if (e.record && e.record.row) need(e.record.digest === digest({row: e.record.row, children: e.record.children || []}), 'the saved row does not match its digest');
    if (verifyFiles) {
        for (const f of e.files || []) {
            const target = path.resolve(path.dirname(at), f.path);
            need(fs.existsSync(target) && sha256(fs.readFileSync(target)) === f.sha256, `file ${f.path} is missing or changed`);
        }
    }
    return problems;
}

/**
 * Validates everything below a folder against the cases that must exist.
 * @param expected [{workflow, region, variant, program, scenario}], derived from the worklist and never from the evidence
 */
function validate(root, expected, options) {
    const found = readAll(root), problems = [], seen = new Map(), builds = new Map();
    for (const item of found) {
        for (const text of problemsOf(item, options)) problems.push({at: path.relative(root, item.at), problem: text});
        const e = item.evidence;
        if (!e) continue;
        const key = caseKey(e);
        if (seen.has(key)) problems.push({at: path.relative(root, item.at), problem: `duplicate of ${seen.get(key).at}`});
        else seen.set(key, {at: path.relative(root, item.at), status: e.status});
        if (e.kind === 'run' && e.build && e.build.version) {
            builds.set(e.program, (builds.get(e.program) || new Set()).add(e.build.version));
        }
    }
    for (const [program, versions] of builds) if (versions.size > 1) problems.push({at: program, problem: `evidence of several builds: ${[...versions].sort().join(', ')}`});
    const missing = expected.filter(c => !seen.has(caseKey(c)));
    for (const c of missing) problems.push({at: caseKey(c), problem: 'required case is missing'});
    const totals = {expected: expected.length, missing: missing.length};
    for (const {status} of seen.values()) totals[status] = (totals[status] || 0) + 1;
    return {problems, totals, seen};
}

module.exports = {SCHEMA, sha256, digest, harnessDigest, statusOf, caseKey, folderOf, write, readAll, classify, problemsOf, validate};
