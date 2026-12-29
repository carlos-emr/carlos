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
 * Entries a person makes with the keyboard and the exact result that is right, whatever the original programs did (typed.json).
 *   stored   column -> value the new record must hold
 *   whole    every typed text is stored as it stood in its box at Save; a box that takes less shows that while typing
 *   refused  nothing is stored and the page says why
 * A page that puts another text in place of the typed one before Save, so that no check ever sees it, is reported as changed-on-leaving.
 * With stored or whole, an entry counts only when it was saved, except that `whole` allows a refusal with a message.
 * `first` names a button to press before saving and `save` another button than Save. With `again` the record is also reopened and printed,
 * and both must show the text; a record that gives no paper is reported as not-printed. `again` belongs to `whole`: a stored value, such as
 * a date, can stand in another writing on the page and on paper, so that nothing says which text is right there.
 */
const ENTRIES = require('./typed.json');

/** The entries of one form. An entry that asks for more than judge() compares is refused, because it would pass unseen. */
function entriesFor(workflow, region, all = ENTRIES) {
    const unseen = all.find(e => e.cases.some(expected => expected.again && !expected.whole));
    if (unseen) throw new Error(`typed.json, ${unseen.workflow} ${unseen.name}: "again" is compared only together with "whole"`);
    return all.filter(e => e.workflow === workflow.id && (!e.region || e.region === region));
}

/** What is wrong with one observed entry, as findings. seen = {id, message, shown: control -> text at Save, row: column -> value, reopened, prints, printed} */
function judge(expected, seen) {
    const typed = JSON.stringify(expected.type), finding = (kind, control, want, got) => ({check: 'typed', control, kind, typed, expected: want, actual: got ?? null});
    const all = Object.keys(expected.type).join(' ');
    const replaced = c => c in expected.type && seen.shown?.[c] !== undefined && seen.shown[c] !== expected.type[c];
    const changed = expected.refused ? Object.keys(expected.type).filter(replaced) : [];
    if (changed.length) return changed.map(c => finding('changed-on-leaving', c, expected.type[c], seen.shown[c]));
    if (!seen.id) {
        if (expected.stored) return [finding('refused', all, JSON.stringify(expected.stored), seen.message)];
        return seen.message ? [] : [finding('refused-without-a-message', all, 'a message', null)];
    }
    if (expected.refused) return [finding('stored-anyway', all, 'a message and no new record', JSON.stringify(Object.fromEntries(Object.keys(expected.type).map(c => [c, seen.row[c] ?? null]))))];
    if (expected.whole) {
        const cut = [['cut', seen.row], ['cut-on-reopening', seen.reopened], ['cut-in-print', seen.printed]].filter(([, place]) => place)
            .flatMap(([kind, place]) => Object.entries(seen.shown).filter(([c, text]) => text !== (place[c] ?? '')).map(([c, text]) => finding(kind, c, text, place[c])));
        if (!expected.again || seen.printed) return cut;
        const reasons = (seen.prints || []).map(p => [p.button, p.reason || p.kind].filter(Boolean).join(': ')).join('; ');
        return [...cut, finding('not-printed', all, 'a printed document', reasons || 'no print button')];
    }
    return Object.entries(expected.stored).filter(([c, value]) => value !== (seen.row[c] ?? null)).map(([c, value]) => finding(replaced(c) ? 'changed-on-leaving' : 'another-value', c, value, seen.row[c]));
}

/** The longest beginning of a text that a print shows as a word of its own or as a line. */
function printedPart(text, documents) {
    const lines = documents.map(words => ` ${words.map(w => w.text).join(' ')} `);
    for (let length = text.length; length > 0; length--) if (lines.some(line => line.includes(` ${text.slice(0, length).trim()} `))) return text.slice(0, length);
    return null;
}

/** Types one entry into a new form and saves it. */
async function enter(program, workflow, patient, page, expected) {
    const view = await program.open(workflow, patient, {record: 0, page}), message = saved => saved.id ? null : [...saved.dialogs || [], ...saved.messages || []].findLast(text => /^(alert|message): /.test(text)) || null;
    try {
        for (const [control, text] of Object.entries(expected.type)) await view.type(control, text);
        const state = await view.state(), shown = Object.fromEntries(Object.keys(expected.type).map(c => [c, state[c]]));
        if (expected.first) await view.use(expected.first);
        const saved = await view.save(expected.save);
        const row = saved.id ? program.savedRow(workflow, saved.id).row : {};
        return {type: expected.type, shown, id: saved.id, status: saved.status, message: message(saved), reason: saved.reason, dialogs: saved.dialogs, elsewhere: saved.elsewhere, stillOpen: saved.id ? undefined : !view.page.isClosed(), row: Object.fromEntries([...Object.keys(expected.type), ...Object.keys(expected.stored || {})].map(c => [c, row[c] ?? null]))};
    } finally { await view.close(); }
}

/** Opens the new record once more and prints it. print(view, name) returns {prints, documents: [words]}. */
async function lookAgain(program, workflow, patient, page, seen, name, print) {
    const view = await program.open(workflow, patient, {record: seen.id, page}), pick = value => Object.fromEntries(Object.keys(seen.type).map(c => [c, value(c)]));
    try {
        const state = await view.state(), {prints, documents} = await print(view, name);
        return {reopened: pick(c => state[c]), prints, printed: documents.length ? pick(c => printedPart(seen.shown[c], documents)) : undefined};
    } finally { await view.close(); }
}

/** Runs one entry of typed.json and returns {typed: observations, findings}. */
async function run(program, workflow, patient, entry, print) {
    const typed = [], findings = [], page = entry.page || null;
    for (const [n, expected] of entry.cases.entries()) {
        const seen = await enter(program, workflow, patient, page, expected);
        if (expected.again && seen.id) Object.assign(seen, await lookAgain(program, workflow, patient, page, seen, `typed-${entry.name}-${n + 1}`, print));
        typed.push(seen);
        findings.push(...judge(expected, seen));
    }
    return {typed, findings};
}

/** Judges kept observations again, after a change of the rules above. */
const judgeAgain = ({workflow, scenario, typed}, all = ENTRIES) => {
    const entry = all.find(e => e.workflow === workflow && scenario === `typed-${e.name}`);
    return entry && typed?.length === entry.cases.length ? entry.cases.flatMap((expected, n) => judge(expected, typed[n])) : null;
};

module.exports = {entriesFor, judge, judgeAgain, printedPart, run};
