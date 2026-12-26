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
'use strict';

/**
 * What a page is and how it looks. measure and compareMeasures are the functions with which the converter compares its
 * packages; the original pages are measured with the same ones, so that the numbers of both can be put side by side.
 */
const STYLES = ['font-family', 'font-size', 'font-weight', 'font-style', 'text-align', 'color', 'background-color'];

function measure(root, styles) {
    const isShown = node => node.getClientRects().length > 0 && getComputedStyle(node).visibility !== 'hidden';
    const entry = node => {
        const style = getComputedStyle(node), box = node.getBoundingClientRect();
        return {width: box.width, height: box.height, ...Object.fromEntries(styles.map(name => [name, style.getPropertyValue(name)]))};
    };
    const controls = [...root.querySelectorAll('input,select,textarea')].filter(isShown)
        .map(node => ({name: node.dataset.item || node.dataset.binding || node.name || node.id || '', kind: node.localName + (node.type ? ':' + node.type : ''), ...entry(node)}));
    const cells = [...root.querySelectorAll('td,th')].filter(isShown).map(node => ({name: node.textContent.trim().replace(/\s+/g, ' ').slice(0, 40), ...entry(node)}));
    return {controls, cells};
}

/** Differences in words. Controls are matched by question and place among the controls of that question, cells by their order. */
function compareMeasures(before, after, link = name => name) {
    const problems = [], count = {controls: 0, cells: 0};
    const keyed = (list, named) => {
        const seen = new Map();
        return new Map(list.map(entry => { const name = named(entry.name), n = (seen.get(name) ?? 0) + 1; seen.set(name, n); return [`${name}#${n}`, entry]; }));
    };
    const differs = (a, b) => [...['width', 'height'].filter(name => Math.abs(a[name] - b[name]) > 0.3).map(name => `${name} ${Math.round(a[name] * 10) / 10} -> ${Math.round(b[name] * 10) / 10}`),
        ...STYLES.filter(name => a[name] !== b[name]).map(name => `${name} ${a[name]} -> ${b[name]}`)];
    const [one, two] = [keyed(before.controls.filter(entry => entry.name), link), keyed(after.controls.filter(entry => entry.name), name => name)];
    for (const [key, a] of one) {
        const b = two.get(key);
        const found = b ? differs(a, b) : ['is missing'];
        if (found.length) { count.controls++; problems.push(`${key} (${a.kind}): ${found.join('; ')}`); }
    }
    const extra = [...two.keys()].filter(key => !one.has(key));
    if (extra.length) { count.controls += extra.length; problems.push(`only now: ${extra.slice(0, 6).join(', ')}`); }
    if (before.cells.length !== after.cells.length) { count.cells++; problems.push(`${before.cells.length} cells are now ${after.cells.length}`); }
    else before.cells.forEach((a, index) => {
        const found = differs(a, after.cells[index]);
        if (found.length) { count.cells++; problems.push(`cell ${index} "${a.name}": ${found.join('; ')}`); }
    });
    return {of: [one.size, before.cells.length], ...count, problems};
}

/** What identifies a page to a person: its questions and its words, in their order. Answers and buttons are left out. Runs inside the page. */
function identity(root) {
    const isShown = node => node.getClientRects().length > 0 && getComputedStyle(node).visibility !== 'hidden';
    const questions = [...root.querySelectorAll('input:not([type=button],[type=submit],[type=reset],[type=image]),select,textarea')].filter(isShown).map(node => node.dataset.item || node.name).filter(Boolean);
    const words = [], walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
    for (let node = walker.nextNode(); node; node = walker.nextNode()) {
        if (node.data.trim() && !node.parentElement.closest('option,textarea,button,script,style,noscript') && isShown(node.parentElement)) words.push(...node.data.trim().split(/\s+/));
    }
    return {questions: [...new Set(questions)], words};
}

/** Members of a list that the other one does not have, counted as often as they occur. */
function without(list, other, key = word => word) {
    const left = new Map();
    for (const word of other) left.set(key(word), (left.get(key(word)) || 0) + 1);
    return list.filter(word => { const n = left.get(key(word)) || 0; left.set(key(word), n - 1); return n <= 0; });
}

/** Parts of a word: "Part1" and "Part 1", "Abn./Delayed" and "Abn./ Delayed" or a comma in its own piece of markup are the same words. */
const parts = words => words.flatMap(word => word.match(/[,<>≥≤]|\d+[.):]*|[^\d,<>≥≤/]+\/?|\//gu) || []);

/** Misspelled words of the pages of OSCAR 19 that original CARLOS had corrected. Only other spellings of one word belong here. */
const CORRECTED = {abormalities: 'abnormalities', childern: 'children', developemnt: 'development', dialated: 'dilated', erthromycin: 'erythromycin', evalution: 'evaluation',
    infact: 'infant', lacertation: 'laceration', sigature: 'signature', specifiy: 'specify', trail: 'trial', unbilical: 'umbilical', yyy: 'yyyy'};
/** A word without capitals, hyphens and the marks around it, in the corrected spelling. */
const sameWord = word => word.toLowerCase().replace(/^[\s:.,;?()]+|[\s:.,;?()]+$/g, '').replace(/-/g, '').replace(/[a-z]+/g, part => Object.hasOwn(CORRECTED, part) ? CORRECTED[part] : part);
/** A word that the page breaks at a hyphen is one word. */
const joined = words => words.reduce((all, word) => /[a-z]-$/i.test(all.at(-1) || '') && /^[a-z]/.test(word) ? [...all.slice(0, -1), all.at(-1) + word] : [...all, word], []);

/** Words that are listed one by one, enough to read a whole form of another edition; the total is always given. */
const LISTED = 400;

/**
 * Compares heading, questions and words of two pages. No answer, picture or print may be compared before this, because a
 * wrong page can look plausible. isOther: too little is shared for these to be two versions of one page.
 */
function comparePages(one, other) {
    // An answer with a double quote ends the original markup early; what follows it stands on the page as text. A word that the other page has too,
    // for example the ">" of "HR > 100", belongs to the page.
    const isMarkup = word => /^(?:(?:@oscar\.formDB|[^\s"a-z]*")?(?:\/?>\)?)?)$/i.test(word);
    const [before, after] = [[one, other], [other, one]].map(([{questions, words}, {words: theirs}]) => {
        const broken = words.some(word => word.startsWith('/>') || /["B]\/?>\)?$/.test(word) && isMarkup(word)), markup = broken ? without(words.filter(isMarkup), theirs) : [];
        const text = broken ? without(words, markup).map(word => word.replace(/^\/>/, '')).filter(Boolean) : words;
        return {questions, words: joined(parts(text)), markup};
    });
    const findings = [], add = (kind, expected, actual) => findings.push({check: 'page', control: kind, kind: 'different', expected, actual});
    const heading = side => side.words.slice(0, 4).join(' ');
    if (heading(before) !== heading(after)) add('heading', heading(before), heading(after));
    let isOther = false;
    for (const kind of ['questions', 'words']) {
        const lost = without(before[kind], after[kind]), added = without(after[kind], before[kind]);
        const list = (name, a, b) => {
            if (a.length || b.length) add(name, {only: a.length, of: before[kind].length, first: a.slice(0, LISTED)}, {only: b.length, of: after[kind].length, first: b.slice(0, LISTED)});
        };
        if (kind === 'words') {
            // Another spelling of the same word is listed apart, so that it cannot hide a word with another meaning.
            const [other, others] = [without(lost, added, sameWord), without(added, lost, sameWord)].map(words => words.filter(sameWord));
            list('spelling', without(lost, other), without(added, others));
            list('markup', before.markup, after.markup);
            list('words', other, others);
        } else list(kind, lost, added);
        const smaller = Math.min(before[kind].length, after[kind].length), larger = Math.max(before[kind].length, after[kind].length);
        isOther ||= larger > 0 && (before[kind].length - lost.length) * 2 < (smaller || larger);
    }
    return {findings, isOther};
}

module.exports = {STYLES, measure, compareMeasures, identity, comparePages};
