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
 * Made-up visits that once showed a fault, and what must come of them (visits.json). A clinician fills a page, saves, opens the record again and
 * goes on, so these faults only show after several steps.
 *   steps     one saved page each: {page, set: control -> tick or choice, one after the other, type: control -> text by keyboard}
 *   stored    column -> value of the last record. BC-AR 2020 keeps an answer as a row, named "page/name". true and false stand for a tick
 *   shown     page -> control -> value when the last record is opened again
 *   paper     words that must stand on the paper of the last record in this order, notOnPaper words that must not
 */
const VISITS = require('./visits.json');

const visitsFor = (workflow, region, all = VISITS) => all.filter(v => v.workflow === workflow.id && (!v.region || v.region === region));

const TICKED = new Set(['1', 'X', 'on', 'true']);
/** A stored value under its column name or, in a child table, under "page/name". */
const storedAs = ({row, children = []}, column) => row[column] ?? children.map(c => c.values[column]).find(v => v !== undefined) ?? null;
const same = (want, got) => typeof want === 'boolean' ? want === (got === true || TICKED.has(String(got ?? ''))) : want === String(got ?? '');

/** What is wrong with one observed visit, as findings. seen = {refusal, stored, shown: page -> control -> value, paper: words -> found} */
function judge(visit, seen) {
    const finding = (kind, control, expected, actual, page) => ({check: 'visit', kind, control, ...page && {page}, expected, actual: actual ?? null});
    if (seen.refusal) return [finding('not-saved', 'form', `a record after step ${seen.saves.length}`, seen.refusal)];
    const wrong = (kind, want = {}, got = {}, page) => Object.entries(want).filter(([c, value]) => !same(value, got[c])).map(([c, value]) => finding(kind, c, value, got[c], page));
    return [...wrong('stored', visit.stored, seen.stored), ...Object.entries(visit.shown || {}).flatMap(([page, want]) => wrong('shown', want, seen.shown[page], page)),
        ...(visit.paper || []).filter(words => !seen.paper[words]).map(words => finding('missing-on-paper', 'form', words, null)),
        ...(visit.notOnPaper || []).filter(words => seen.paper[words]).map(words => finding('still-on-paper', 'form', null, words))];
}

/** Fills one step into the record and saves it. */
async function save(program, workflow, patient, record, step) {
    const view = await program.open(workflow, patient, {record, page: step.page || null});
    try {
        // A tick can unlock the box beside it, so ticks come first and one at a time.
        for (const [control, value] of Object.entries(step.set || {})) await view.fill({[control]: value});
        for (const [control, text] of Object.entries(step.type || {})) await view.type(control, text);
        const saved = await view.save();
        return {page: step.page, id: saved.id, status: saved.status, reason: saved.reason, dialogs: saved.dialogs, messages: saved.messages};
    } finally { await view.close(); }
}

/** Fills a visit, then opens and prints its last record. print(view, name) returns {prints, documents: [words]}. */
async function observe(program, workflow, patient, visit, print) {
    const saves = [], shown = {}, prints = [], lines = [];
    for (const step of visit.steps) {
        const saved = await save(program, workflow, patient, saves.at(-1)?.id || 0, step);
        saves.push(saved);
        if (!saved.id) return {saves, refusal: [saved.reason, ...saved.dialogs || [], ...saved.messages || []].filter(Boolean).join(' | ') || 'nothing was stored'};
    }
    const last = saves.at(-1), kept = program.savedRow(workflow, last.id), wanted = [...visit.paper || [], ...visit.notOnPaper || []];
    for (const page of new Set([...Object.keys(visit.shown || {}), ...wanted.length ? [last.page || 'form'] : []])) {
        const view = await program.open(workflow, patient, {record: last.id, page: page === 'form' ? null : page});
        try {
            const state = await view.state();
            shown[page] = Object.fromEntries(Object.keys(visit.shown?.[page] || {}).map(c => [c, state[c]]));
            if (wanted.length && page === (last.page || 'form')) {
                const printed = await print(view, `visit-${visit.name}`);
                prints.push(...printed.prints);
                lines.push(...printed.documents.map(words => ` ${words.map(w => w.text).join(' ')} `));
            }
        } finally { await view.close(); }
    }
    if (wanted.length && !lines.length) return {saves, refusal: 'the record gave no paper'};
    return {saves, stored: Object.fromEntries(Object.keys(visit.stored || {}).map(c => [c, storedAs(kept, c)])), shown, prints,
        paper: Object.fromEntries(wanted.map(words => [words, lines.some(line => line.includes(` ${words} `))]))};
}

/** Runs one visit and returns {visit: what was observed, findings}. */
async function run(program, workflow, patient, visit, print) {
    const seen = await observe(program, workflow, patient, visit, print);
    return {visit: seen, findings: judge(visit, seen)};
}

/** Judges a kept observation again, after a change of visits.json. An expectation that was never looked at cannot be judged. */
function judgeAgain({workflow, scenario, visit: seen}, all = VISITS) {
    const visit = seen && all.find(v => v.workflow === workflow && scenario === `visit-${v.name}`);
    if (!visit) return null;
    const looked = [...Object.keys(visit.stored || {}).map(c => seen.refusal || c in seen.stored), ...[...visit.paper || [], ...visit.notOnPaper || []].map(w => seen.refusal || w in seen.paper),
        ...Object.entries(visit.shown || {}).flatMap(([page, want]) => Object.keys(want).map(c => seen.refusal || c in (seen.shown[page] || {})))];
    return looked.every(Boolean) ? judge(visit, seen) : null;
}

module.exports = {visitsFor, judge, judgeAgain, run};
