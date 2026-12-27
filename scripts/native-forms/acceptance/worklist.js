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

/** Expected cases and the differences that reviewers accepted, both read from the documents that define them. */
const fs = require('node:fs');
const path = require('node:path');
const {createHash} = require('node:crypto');

const DOCS = path.join(__dirname, '../../../docs/native-forms');
const read = name => fs.readFileSync(path.join(DOCS, name), 'utf8');

/** The rows F01 to F61 of the worklist, with the details of the original pages that the worklist leaves to the tester. */
function workflows(markdown = read('engine-workflows.md'), details = require('./workflows.json')) {
    const rows = [];
    let wave = null;
    for (const line of markdown.split('\n')) {
        const heading = /^## Wave ([A-Z])\b/.exec(line);
        if (heading) wave = heading[1];
        const row = wave && /^\| (F\d\d) \| ([^|]+) \| `([^`]+)` \| (\d+) \| (\d+) \|/.exec(line);
        if (row) rows.push({id: row[1], wave, label: row[2].trim(), package: row[3], pageItems: Number(row[4]), bindings: Number(row[5]), ...details[row[1]]});
    }
    for (const id of Object.keys(details)) if (!rows.some(r => r.id === id)) throw new Error(`workflows.json describes ${id}, which is not in the worklist`);
    return rows;
}

const kept = {documents: [], rules: []};   // what belongs to forms whose wording is licensed and may not stand in this repository
/** Adds the register of such forms: documents with their ids and one file of rules like intended.json. */
function addRegister({documents = [], rules = null} = {}) {
    kept.documents.push(...documents.map(file => fs.readFileSync(file, 'utf8')));
    if (rules) kept.rules.push(...JSON.parse(fs.readFileSync(rules, 'utf8')));
}

/** IDs of registered differences and corrections. An open question (Q, RQ) is no permission to differ. */
function differenceIds(...texts) {
    const all = texts.length ? texts : [read('stable-2026-differences.md'), read('corrections-for-review.md'), ...kept.documents];
    return new Set(all.flatMap(text => [...text.matchAll(/^\| ((?:[A-PR-Z]\d\d)|(?:R?COR-\d{2,3}))\b/gm)].map(m => m[1])));
}

const fingerprint = ({expected, actual}) => createHash('sha256').update(JSON.stringify([expected, actual])).digest('hex').slice(0, 16);

/** Every word that a finding lists, or an empty list if it lists none or only some of them. */
function listedWords({expected, actual}) {
    const lists = [expected, actual].map(v => v?.first && [v.first, v.only] || v?.words && [v.words.map(w => w.toText?.length > w.text.length ? w.toText : w.text), v.count]).filter(Boolean);
    return lists.every(([words, count]) => words.length === count) ? lists.flatMap(([words]) => words) : [];
}

/**
 * Gives a finding the id of the registered difference that covers it, if one does. A rule names the programs and may name workflows and may
 * narrow the kind of evidence (run or comparison), checks, kinds, pages, controls, the type of box and the values, so that the opposite mistake stays a failure.
 * `words` is the pattern of each single word that a finding lists. A pattern over the whole list would take minutes to fail.
 * `pins` accepts only differences that a reviewer has read in full, by their fingerprint: another word or another count is a new difference.
 * In a comparison, `becomes: "typed"` asks that the second program holds exactly the answer that was given; other expected values stand in `actual`.
 * `was: "typed"` asks it of the first program, for a mistake that only the second of two originals makes. Such a rule names the pair as its program.
 * `carried` asks that at least in one program the case did not answer the question itself, so that the difference comes from the record it began with.
 * `at` names places on paper as [page, x from, x to, y from, y to] in points. The words that stand there become a finding of their own, so that the
 * rest of the paper is judged without them, and `atEdge` names the texts that the second program breaks off at the right edge of the paper. `texts` does the same for the words of a page: [words of the first, words of the second program]. All of
 * them must be among the differing words.
 */
function applyIntended(findings, {workflow, programs, kind}, rules = [...require('./intended.json'), ...kept.rules]) {
    const matches = (pattern, value) => !pattern || new RegExp(`^(?:${pattern})$`).test(value && typeof value === 'object' ? JSON.stringify(value) : String(value));
    const applies = (r, finding, words) => (!r.workflows || r.workflows.includes(workflow)) && programs.some(p => r.programs.includes(p)) && (!r.evidence || r.evidence === kind) &&
            matches(r.expected, finding.expected) && matches(r.actual, finding.actual) &&
            (!r.words || words.length > 0 && words.every(word => matches(r.words, word))) && (!r.pins || r.pins.includes(fingerprint(finding))) && (!r.checks || r.checks.includes(finding.check)) && (!r.kinds || r.kinds.includes(finding.kind)) &&
            matches(r.controls, finding.control || finding.column) && matches(r.pages, finding.page) && (!r.box || r.box === finding.box) && (!r.printedWith || r.printedWith === finding.printedWith) && (!r.carried || finding.carried === true) && (r.becomes !== 'typed' || finding.asTyped === true) && (r.was !== 'typed' || finding.wasTyped === true);
    const placed = rules.filter(r => r.at || r.atEdge), captions = rules.filter(r => r.texts), others = rules.filter(r => !r.at && !r.atEdge && !r.texts), inside = (r, w) => r.atEdge ? w.atEdge === true : r.at.some(([page, left, right, top, bottom]) => w.page === page && w.x >= left && w.x <= right && w.y >= top && w.y <= bottom);
    return findings.flatMap(finding => {
        const list = finding.actual?.words, near = list && list.length === finding.actual.count ? placed.filter(r => applies(r, finding, [])) : [], parts = new Map();
        if (near.length) for (const word of list) { const rule = near.find(r => inside(r, word)); parts.set(rule, [...parts.get(rule) || [], word]); }
        return parts.size ? [...parts].map(([rule, words]) => ({...finding, actual: {count: words.length, words}, ...rule && {differenceId: rule.id}})) : [finding];
    }).flatMap(finding => {
        const sides = [finding.expected, finding.actual], found = [];
        if (finding.check !== 'page' || !sides.every(s => s?.first && s.first.length === s.only)) return [finding];
        const side = (words, i) => ({...sides[i], only: words.length, first: words});
        let left = sides.map(s => s.first);
        for (const rule of captions.filter(r => applies(r, finding, []))) {
            const rest = left.map((words, i) => { const some = [...words]; return rule.texts[i].every(w => { const at = some.indexOf(w); if (at >= 0) some.splice(at, 1); return at >= 0; }) && some; });
            if (rest.every(Boolean)) { left = rest; found.push({...finding, expected: side(rule.texts[0], 0), actual: side(rule.texts[1], 1), differenceId: rule.id}); }
        }
        const [first, second] = left.map(side);
        return !found.length ? [finding] : first.only || second.only ? [...found, {...finding, expected: first, actual: second}] : found;
    }).map(finding => {
        const words = listedWords(finding), rule = !finding.differenceId && others.find(r => applies(r, finding, words));
        return rule ? {...finding, differenceId: rule.id} : finding;
    }).map((finding, _, all) => {
        // What a browser prints of the page has the id of the page, once every differing word of that page has one.
        const page = finding.asPage && !finding.differenceId ? all.filter(f => f.check === 'page' && f.page === finding.asPage && f.control !== 'questions') : [];
        return page.length && page.every(f => f.differenceId) ? {...finding, differenceId: (page.find(f => f.control === 'words') || page[0]).differenceId} : finding;
    });
}

module.exports = {workflows, addRegister, differenceIds, applyIntended, fingerprint};
