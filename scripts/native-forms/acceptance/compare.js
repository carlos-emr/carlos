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

/** Compares the evidence of two programs without running either, and puts their pictures side by side. */
const fs = require('node:fs');
const path = require('node:path');
const checks = require('./checks');
const outputs = require('./outputs');
const evidence = require('./evidence');
const {columnLength} = require('./inputs');
const {applyIntended} = require('./worklist');
const {comparePages, compareMeasures} = require('./measure');

const LISTED = 400;   // words of a report that are listed one by one; the total is always given
const load = file => fs.existsSync(file) ? JSON.parse(fs.readFileSync(file, 'utf8')) : null;
const titleOf = (e, what) => `${e.build && e.build.name || e.program} - ${e.region} - ${e.label} - ${what}`;

/** Two builds of the same product are only comparable under the same settings, except for one that is itself being tested. */
function settingsUnderTest(a, b) {
    if (!a?.settings || !b?.settings || a.build?.product !== b.build?.product) return [];
    return [...new Set([...Object.keys(a.settings), ...Object.keys(b.settings)])].filter(name => a.settings[name] !== b.settings[name]);
}

/** Controls that were given another answer in the second program, which says nothing about the programs. */
function otherInputs(a, b) {
    return Object.entries(a.pages || {}).flatMap(([page, {inputs: x = {}}]) => {
        const y = b.pages?.[page]?.inputs || {};
        return Object.keys(x).filter(key => key in y && x[key] !== y[key]).map(key => page === 'form' ? key : `${page}.${key}`);
    });
}

const plain = text => (text || '').toLowerCase().replace(/\s+/g, ' ').trim();

/** Findings of two inventories: controls, types, options and starting values that differ. */
function compareInventories(a, b) {
    const findings = [];
    for (const page of new Set([...Object.keys(a.pages), ...Object.keys(b.pages)])) {
        const [left, right] = [a, b].map(e => new Map(((e.pages[page] || {}).controls || []).filter(c => c.type !== 'hidden').map(c => [c.key, c])));
        for (const key of new Set([...left.keys(), ...right.keys()])) {
            const x = left.get(key), y = right.get(key), add = (kind, expected, actual) => findings.push({check: 'controls', page, control: key, kind, expected, actual});
            if (!x || !y) { add(x ? 'only-first' : 'only-second', x ? x.type : null, y ? y.type : null); continue; }
            if (x.type !== y.type) add('type', x.type, y.type);
            if (x.options && y.options && JSON.stringify(x.options.map(o => o.value)) !== JSON.stringify(y.options.map(o => o.value))) add('options', x.options.map(o => o.value), y.options.map(o => o.value));
            // The words of the page are counted without their place, so only this sees two choices of a list that changed their words.
            const pairs = x.type === 'select' && y.type === 'select' ? x.options.map(o => [o.text, y.options.find(p => p.value === o.value)?.text]) : [];
            const others = pairs.filter(([p, q]) => q !== undefined && plain(p) !== plain(q));
            if (others.length) add('option-words', others.map(p => p[0]), others.map(p => p[1]));
            if ((x.maxLength || null) !== (y.maxLength || null)) {
                const holds = Math.min(...[a, b].map(e => columnLength((e.columnTypes || {})[x.name])).filter(Boolean));
                add((y.maxLength || Infinity) < Math.min(holds, x.maxLength || Infinity) ? 'length-too-short' : 'length', x.maxLength || null, y.maxLength || null);
            }
            const [was, is] = [a, b].map(e => e.pages[page].defaults[key]);
            if (was !== is) add('default', was ?? null, is ?? null);
        }
    }
    return findings;
}

function comparePrints(a, b, folders, pages = []) {
    /** The words that differ on the page itself: [words of the first, words of the second program]. */
    const onPage = look => ['expected', 'actual'].map(side => pages.filter(f => f.check === 'page' && f.page === look && f[side]?.first && f.control !== 'questions').flatMap(f => f[side].first));
    const findings = [], prints = [], host = [], answers = new Set([a, b].flatMap(e => Object.values(e.pages || {}).flatMap(p => Object.values(p.shown || {}))).filter(v => typeof v === 'string').flatMap(v => v.split(/\s+/)));
    // Evidence made before the text was recorded names only the version of the statement.
    const statement = [a, b].map(e => e.settings?.confidentialityStatement).find(text => / /.test(text || ''));
    const list = e => new Map((e.prints || []).map(p => [`${p.page} ${p.button} ${(e.prints || []).filter(q => q.page === p.page && q.button === p.button).indexOf(p)}`, p]));
    const [left, right] = [list(a), list(b)];
    for (const key of new Set([...left.keys(), ...right.keys()])) {
        const x = left.get(key), y = right.get(key), styles = [x, y].map(p => p && p.kind === 'browser print' && (p.styles || []).some(s => s.endsWith('/form/print.css')));
        const add = (kind, expected, actual) => findings.push({check: 'print', page: (x || y).page, control: (x || y).button, kind, expected, actual, ...styles[0] && styles[1] && {printedWith: 'form/print.css'}});
        if (!x || !y) { add(x ? 'only-first' : 'only-second', x ? x.kind : null, y ? y.kind : null); continue; }
        if (!x.wordFile || !y.wordFile) { if (x.kind !== y.kind) add('kind', x.kind, y.kind); continue; }
        prints.push([x, y]);
        const [p, q] = [x, y].map((e, i) => outputs.hostText(outputs.readPdf(path.join(folders[i], e.file), e.kind === 'browser print').words, {kind: e.kind, pages: e.pageCount, statement}));
        host.push({page: x.page, control: x.button, text: [p.host, q.host]});
        if (p.host !== q.host) add('host-text', p.host, q.host);
        // A last page with nothing but the host's own lines is part of that difference.
        const [some, others] = p.host !== q.host ? [p, q].map(({words}) => new Set(words.map(w => w.page)).size) : [x.pageCount, y.pageCount];
        if (some !== others) add('pages', x.pageCount, y.pageCount);
        // The words of a program's PDF have their fixed place, which `moved` compares; a browser lays the page out anew.
        const flows = x.kind === 'browser print', order = flows && outputs.otherOrder(p.words, q.words, answers), look = `${a.scenario}-${x.page}`;
        const compared = outputs.compareWords(p, q, {flows}), {asPage, ...rest} = flows ? outputs.apartFromPage(compared, onPage(look)) : compared, words = flows ? outputs.asWords(rest) : rest;
        if (asPage) findings.push({check: 'print', page: x.page, control: x.button, kind: 'wording', expected: `${p.words.length} words`, actual: `${asPage} as on the page`, asPage: look});
        if (order) { add('words-order', order.first, order.second); if (asPage && order.wording) findings.at(-1).asPage = look; }
        for (const kind of Object.keys(words)) {
            if (words[kind].length) add(`words-${kind}`, `${p.words.length} words`, {count: words[kind].length, words: words[kind].slice(0, LISTED)});
        }
    }
    return {findings, prints, host};
}

/** Whether every opened page is the same page in both programs, and how its controls and cells differ in size and style. */
function compareLooks(a, b, folders) {
    const findings = [], looks = [], others = [];
    const list = (e, folder) => new Map((e.files || []).map(f => f.path).filter(f => f.endsWith('.look.json')).map(f => [f, load(path.join(folder, f))]));
    const [left, right] = [list(a, folders[0]), list(b, folders[1])];
    for (const name of new Set([...left.keys(), ...right.keys()])) {
        const x = left.get(name), y = right.get(name), page = name.replace('.look.json', '');
        if (!x || !y) { findings.push({check: 'page', page, control: 'page', kind: x ? 'only-first' : 'only-second', expected: x ? x.url : null, actual: y ? y.url : null}); continue; }
        const same = comparePages(x, y);
        findings.push(...same.findings.map(f => ({...f, page})));
        if (same.isOther) others.push(page);
        const look = {page, urls: [x.url, y.url], questions: x.questions.length, words: x.words.length};
        if (x.controls && y.controls) {
            const {of, problems, ...count} = compareMeasures(x, y);
            Object.assign(look, {controlsMeasured: of[0], cellsMeasured: of[1], ...count, problems});
            if (problems.length) findings.push({check: 'layout', page, control: 'size and style', kind: 'different', expected: `${of[0]} controls, ${of[1]} cells`, actual: {...count, first: problems.slice(0, LISTED)}});
        }
        looks.push(look);
    }
    return {findings, looks, others};
}

/** Writes one comparison per scenario and returns them. The first program is the reference of the second. */
function compare(root, workflow, region, variant, first, second, {harness, allowed = [], log = console.log}) {
    const folders = [first, second].map(p => evidence.folderOf(root, workflow, region, variant, p)), pair = `${first}-vs-${second}`;
    const target = evidence.folderOf(root, workflow, region, variant, pair), results = [];
    const names = new Set(folders.flatMap(f => fs.existsSync(f) ? fs.readdirSync(f).filter(n => /^(?!typed-)[^.]+\.json$/.test(n)) : []));
    // The entries of typed.json have an exact result of their own and are not compared.
    fs.mkdirSync(target, {recursive: true});
    for (const name of [...names].sort()) {
        const started = new Date().toISOString(), scenario = name.slice(0, -5), [a, b] = folders.map(f => load(path.join(f, name))), files = [];
        let result;
        const absent = [[first, a], [second, b]].find(([, e]) => e && e.status === 'absent');
        const unusable = [[first, a], [second, b]].find(([, e]) => !e || e.status === 'blocked' && !Object.values(e.pages || {}).some(p => p.reopened || p.controls && p.controls.length));
        const settings = [a, b].map(e => e && e.settings), under = settingsUnderTest(a, b), look = !absent && !unusable && compareLooks(a, b, folders);
        const others = absent || unusable ? [] : otherInputs(a, b);
        const refused = [a, b].filter(e => e && e.refusal);
        if (refused.length && a && b) result = {compared: 1, findings: refused.length === 1 || a.refusal !== b.refusal ?
            [{check: 'saved', control: scenario, kind: refused.length === 1 ? 'refused-by-one' : 'other-message', expected: a.refusal || a.status, actual: b.refusal || b.status}] : []};
        else if (absent) result = {status: 'absent', reason: `${absent[0]} has no counterpart: ${absent[1].reason}`, findings: []};
        else if (unusable) result = {status: 'blocked', reason: `${unusable[0]}: ${unusable[1] ? unusable[1].reason : 'no evidence'}`, findings: []};
        else if (under.length && !under.every(name => allowed.includes(name))) result = {status: 'blocked', reason: `the installations differ in ${under.join(', ')}`, findings: []};
        else if (look.others.length) result = {status: 'blocked', reason: `not the same page in both programs: ${look.others.join(', ')}`, findings: look.findings, looks: look.looks};
        else if (others.length) result = {status: 'blocked', reason: `not the same answers in both programs, run ${first} again: ${others.slice(0, 5).join(', ')}${others.length > 5 ? ` and ${others.length - 5} more` : ''}`, findings: []};
        else {
            let findings, compared = 0;
            if (scenario === 'inventory') { findings = compareInventories(a, b); compared = Object.values(a.pages).flatMap(p => p.controls).length; }
            else {
                findings = [];
                for (const page of new Set([...Object.keys(a.pages), ...Object.keys(b.pages)])) {
                    const [x, y] = [a, b].map(e => ({shown: e.pages[page]?.shown, reopened: e.pages[page]?.reopened}));
                    findings.push(...checks.checkPrograms(x, y).map(f => ({...f, page})));
                    compared += Object.keys(x.shown || x.reopened || {}).length;
                }
                if (a.record && b.record) { findings.push(...checks.checkPrograms({record: a.record}, {record: b.record})); compared += Object.keys(a.record.row).length; }
                if (a.status === 'blocked' || b.status === 'blocked') findings.push({check: 'saved', control: scenario, kind: 'blocked', expected: a.reason || a.status, actual: b.reason || b.status});
            }
            const reports = comparePrints(a, b, folders, look.findings);
            findings.push(...look.findings, ...reports.findings);
            const screens = [a, b].map(e => (e.files || []).map(f => f.path).filter(f => f.endsWith('.png') && !f.includes('-print-')));
            const views = [];
            const earlier = (load(path.join(target, name))?.pictures || []), changed = file => fs.statSync(file).mtimeMs;
            const picture = (image, other, what) => {
                const at = path.join(target, `${image.replace(/\.png$/, '')}-side-by-side.png`), done = earlier.find(p => p.file === path.basename(at));
                // Joining two pictures takes longer than all other checks; one that is younger than its two parts is still right.
                const fresh = done && fs.existsSync(at) && changed(at) > Math.max(changed(path.join(folders[0], image)), changed(path.join(folders[1], other)));
                views.push(fresh ? done : {what, ...outputs.sideBySide([{title: titleOf(a, what), image: path.join(folders[0], image)}, {title: titleOf(b, what), image: path.join(folders[1], other)}], at), file: path.basename(at)});
                files.push(at);
            };
            for (const image of screens[0]) if (screens[1].includes(image)) picture(image, image, image.replace(/\.png$/, ''));
            for (const [x, y] of reports.prints) x.images.forEach((image, i) => { if (y.images[i]) picture(image, y.images[i], `print "${x.button}" page ${i + 1}`); });
            result = {findings, compared, looks: look.looks, hostText: reports.host, pictures: views};
        }
        // A correction excuses a difference only if the right program holds the answer itself, not just something else than the other.
        // The case "history" opens an earlier record; what was typed into it stands in the case that saved it.
        const typedInto = (side, e) => scenario === 'history' && e?.record && [...names].map(n => load(path.join(folders[side], n))).find(o => o?.scenario !== 'history' && o?.record?.id === e.record.id) || e;
        const sources = [a, b].map((e, side) => typedInto(side, e));
        for (const f of result.findings) if (f.check === 'row' || f.check === 'reopened') [f.wasTyped, f.asTyped] = sources.map((e, side) => checks.heldAsTyped(e, f.check, f.control, side ? [] : ['spaces']));
        // What a case did not answer, or what its page undid, was shown by the page itself and comes from the record that the case began with.
        for (const f of result.findings) if ((f.check === 'row' || f.check === 'shown-at-save') && [a, b].some(e => e && !checks.isAnswered(e, f.control))) f.carried = true;
        const findings = applyIntended(result.findings, {workflow: workflow.id, programs: [first, second, pair], kind: 'comparison'});
        const record = evidence.write(root, workflow, {kind: 'comparison', workflow: workflow.id, label: workflow.label, wave: workflow.wave, region, variant, program: pair, scenario,
            builds: [a, b].map(e => e && e.build), settings, settingsUnderTest: under, started, harness, ...result, status: result.status || evidence.statusOf(findings, result.compared > 0), findings, finished: new Date().toISOString()}, files);
        log(`${record.status.padEnd(7)} ${evidence.caseKey(record)}${record.reason ? ' - ' + record.reason : ''} ${Object.entries(Object.groupBy(findings, f => `${f.check}/${f.kind}`)).map(([k, v]) => `${k} ${v.length}`).join(', ')}`);
        results.push(record);
    }
    return results;
}

module.exports = {compare, settingsUnderTest, compareInventories, compareLooks, comparePrints};
