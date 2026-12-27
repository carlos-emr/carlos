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

/** Printed documents as words with positions, and pictures that put the programs side by side. */
const fs = require('node:fs');
const path = require('node:path');
const {execFileSync, spawnSync} = require('node:child_process');

const entities = text => text.replace(/&(amp|lt|gt|quot|apos|#39);/g, (all, n) => ({amp: '&', lt: '<', gt: '>', quot: '"', apos: "'", '#39': "'"})[n]);

/** Words of a pdftotext -bbox document: [{page, x, y, text}], points from the top left corner; `atEdge` if the word reaches the right edge of the paper. */
function parseWords(html) {
    return html.split('<page ').slice(1).flatMap((page, index) => {
        const width = Number(/width="([\d.]+)"/.exec(page)?.[1]);
        return [...page.matchAll(/<word xMin="([\d.-]+)" yMin="([\d.-]+)"(?: xMax="([\d.-]+)")?[^>]*>([\s\S]*?)<\/word>/g)]
            .map(([, x, y, end, text]) => ({page: index + 1, x: Math.round(x * 10) / 10, y: Math.round(y * 10) / 10, text: entities(text), ...end >= width - 1 && {atEdge: true}}));
    });
}

/** Pages and words of a PDF. A browser writes the words in the order of the page, which `inSequence` keeps; otherwise they come line by line. */
function readPdf(file, inSequence = false) {
    const html = execFileSync('pdftotext', [...inSequence ? ['-raw'] : [], '-bbox', file, '-'], {encoding: 'utf8', maxBuffer: 1 << 28});
    return {pages: html.split('<page ').length - 1, words: parseWords(html)};
}

function pictures(pdf, resolution = 70) {
    const stem = pdf.replace(/\.pdf$/, ''), folder = path.dirname(pdf);
    execFileSync('pdftoppm', ['-r', String(resolution), '-png', pdf, stem]);
    return fs.readdirSync(folder).filter(f => f.startsWith(path.basename(stem) + '-') && /-\d+\.png$/.test(f) && f.slice(path.basename(stem).length).split('-').length === 2)
        .sort().map(f => path.join(folder, f));
}

/** Runs of letters or digits, and every other character by itself: a browser may put "Name)" or "FAKE-ADA" down in one word or in two. */
const pieces = text => text.match(/\p{L}+|\d+|[^\p{L}\d]/gu) || [];

/**
 * What became of the words of the first document. `shifted` words stand up to 20 points beside their place, as another typeface causes it, and `moved`
 * ones farther away or on another page. A word is `cut` if the other document has only its beginning there, or more of it. The rest is `missing` or `extra`.
 * `flows`: a browser lays its page out anew, so the same word anywhere counts before a similar one that stands near, and what is left is compared in pieces.
 */
function compareWords(a, b, {tolerance = 3, near = 20, flows = false} = {}) {
    const result = {missing: [], extra: [], cut: [], shifted: [], moved: []};
    const distance = (p, q) => p.page !== q.page ? 1e4 * Math.abs(p.page - q.page) : Math.max(Math.abs(p.x - q.x), Math.abs(p.y - q.y));
    const to = (word, other) => ({...word, toPage: other.page, toX: other.x, toY: other.y});
    /** Pairs equal words, near ones first, so that one moved word does not displace every equal word after it. `similar` runs before words from far away are paired. */
    const match = (ours, theirs, similar) => {
        const waiting = new Map();
        for (const word of theirs) waiting.set(word.text, [...waiting.get(word.text) || [], word]);
        const nearest = word => (waiting.get(word.text) || []).reduce((best, c) => !best || distance(word, c) < distance(word, best) ? c : best, null);
        const take = word => { const list = waiting.get(word.text); return list.splice(list.indexOf(word), 1)[0]; };
        const pair = (words, isPair, found) => words.filter(word => { const other = nearest(word); if (!other || !isPair(distance(word, other))) return true; take(other); found(word, other); return false; });
        let rest = pair(ours, d => d <= tolerance, () => {});
        rest = pair(rest, d => d <= near, (word, other) => result.shifted.push(to(word, other)));
        if (similar) rest = cut(rest, waiting, take);
        rest = pair(rest, () => true, (word, other) => result.moved.push(to(word, other)));
        return [rest, [...waiting.values()].flat()];
    };
    const cut = (words, waiting, take) => words.filter(word => {
        const other = [...waiting.values()].flat().find(e => distance(word, e) <= (Math.min(word.text.length, e.text.length) > 2 ? near : 2 * tolerance) && (word.text.startsWith(e.text) || e.text.startsWith(word.text)));
        if (other) { take(other); result.cut.push({...word, toText: other.text, atEdge: other.atEdge}); }
        return !other;
    });
    let left = match(a.words, b.words, !flows);
    if (flows) {
        const split = words => words.flatMap(word => pieces(word.text).map(text => ({...word, text, of: word})));
        const [ours, theirs] = match(...left.map(split), false), waiting = new Map(theirs.map(word => [word, [word]]));
        left = [cut(ours, waiting, word => waiting.delete(word)), []]; left[1] = [...waiting.keys()];
    }
    [result.missing, result.extra] = left;
    return result;
}

/**
 * Text that the program, not the form, adds to every document: the clinic's confidentiality statement, "Page n of m" in the foot of a PDF and a
 * closing line under a browser print. OSCAR 19 and CARLOS word the closing line differently. OSCAR 19 also names itself in the foot of a PDF.
 * Returns the words of the form alone, and in one phrase what there was of the rest; "complete" is what COR-94 asks for.
 */
const CLOSING = ['END/FIN', 'END OF PRINTED DOCUMENT'], NUMBERS = /^Page \d+ of \d+$/, OWN_NAME = /^Created by: OSCAR .* \d{4}-\d\d-\d\d$/;
function hostText(words, {kind, pages, statement}) {
    const taken = new Set(), last = Math.max(0, ...words.map(w => w.page)), rows = new Map();
    // The foot of a PDF is often printed over text of the form, so its words are looked for along one line. A browser may wrap the statement.
    words.forEach((w, i) => { const key = kind === 'browser print' ? w.page : `${w.page} ${w.y}`; rows.set(key, [...rows.get(key) || [], i]); });
    if (kind !== 'browser print') for (const row of rows.values()) row.sort((a, b) => words[a].x - words[b].x);
    /** Takes the last such line of a page and says whether there was one. */
    const line = (page, wanted, matches, wrap = false) => {
        const samePage = [...rows.values()].filter(r => words[r[0]].page === page);
        for (const row of wrap ? [samePage.flat()] : samePage) for (let i = row.length - wanted; i >= 0; i--) {
            const part = row.slice(i, i + wanted);
            if (matches(part.map(n => words[n].text).join(' ')) && !part.some(n => taken.has(n))) { part.forEach(n => taken.add(n)); return true; }
        }
        return false;
    };
    const has = (page, text) => {
        if (!text) return false;
        const count = text.split(' ').length, exact = found => found === text;
        // Program PDFs can wrap the statement over several lines. It must still be complete on each page.
        return line(page, count, exact) || text === statement && kind !== 'browser print' && line(page, count, exact, true);
    };
    if (kind === 'browser print') {
        const closed = CLOSING.some(text => has(last, text)), stated = has(last, statement);
        return {words: words.filter((_, i) => !taken.has(i)), host: closed && stated ? 'complete' : [stated && 'statement', closed && 'closing line'].filter(Boolean).join(' and ') || 'none'};
    }
    const all = Array.from({length: pages}, (_, i) => i + 1), stated = all.filter(page => has(page, statement)).length, numbered = all.filter(page => line(page, 4, text => NUMBERS.test(text))).length;
    for (const page of all) for (let count = 4; count < 16; count++) if (line(page, count, text => OWN_NAME.test(text))) break;
    return {words: words.filter((_, i) => !taken.has(i)), host: stated === pages && numbered === pages ? 'complete' : stated + numbered ? `statement on ${stated} and number on ${numbered} of ${pages} pages` : 'none'};
}

const counted = words => words.reduce((all, word) => all.set(word, (all.get(word) || 0) + 1), new Map());

/**
 * Takes from the differing words of two browser prints those that already differ between the two pages on the screen: [words of the first, words of the
 * second page]. Such a print is the page once more, laid out anew, so where its words stand says nothing then. `asPage` is the number taken.
 */
function apartFromPage(result, page) {
    const all = [[...result.missing, ...result.cut].map(w => w.text), [...result.extra.map(w => w.text), ...result.cut.map(w => w.toText)]].map(words => counted(words.flatMap(pieces)));
    // Pieces that both sides have, as in "side" and "side,", are no difference.
    const both = [...all[0].keys()].flatMap(piece => Array(Math.min(all[0].get(piece), all[1].get(piece) || 0)).fill(piece)), bags = page.map(words => counted([...words.flatMap(pieces), ...both]));
    const isPage = (text, side) => { const bag = bags[side], own = counted(pieces(text)); if ([...own].some(([piece, n]) => (bag.get(piece) || 0) < n)) return false; own.forEach((n, piece) => bag.set(piece, bag.get(piece) - n)); return true; };
    const rest = {...result, cut: result.cut.filter(w => !(isPage(w.text, 0) && isPage(w.toText, 1))), missing: result.missing.filter(w => !isPage(w.text, 0)), extra: result.extra.filter(w => !isPage(w.text, 1))};
    const asPage = ['missing', 'extra', 'cut'].reduce((sum, kind) => sum + result[kind].length - rest[kind].length, 0);
    return asPage ? {...rest, shifted: [], moved: [], asPage} : {...result, asPage};
}

/** The whole words that differing pieces belong to, each once. Moved commas and brackets say nothing. */
function asWords(result) {
    const whole = list => [...new Set(list.map(piece => piece.of || piece))];
    return {missing: whole(result.missing), extra: whole(result.extra), cut: result.cut.map(({of, ...piece}) => piece), shifted: [], moved: whole(result.moved.filter(piece => /[\p{L}\d]/u.test(piece.text)))};
}

/**
 * First place where the words that both documents have come in another order, or null. Answers and printed wording are looked at separately,
 * because a page break beside a large box may put its text before or after the wording next to it.
 */
function otherOrder(a, b, answers = new Set()) {
    const wording = firstOther(a.filter(w => !answers.has(w.text)), b.filter(w => !answers.has(w.text)));
    return wording ? {...wording, wording: true} : firstOther(a.filter(w => answers.has(w.text)), b.filter(w => answers.has(w.text)));
}
function firstOther(a, b) {
    // A word that one document has more often is missing or extra, which is another finding; which of the equal words it is cannot be told.
    const [some, others] = [counted(a.map(w => w.text)), counted(b.map(w => w.text))], keep = words => words.map(w => w.text).filter(text => some.get(text) === others.get(text));
    const one = keep(a), two = keep(b), at = one.findIndex((word, i) => word !== two[i]);
    return at < 0 ? null : {at, first: one.slice(Math.max(0, at - 3), at + 6).join(' '), second: two.slice(Math.max(0, at - 3), at + 6).join(' ')};
}

const size = image => execFileSync('identify', ['-format', '%w %h', image + '[0]'], {encoding: 'utf8'}).split(' ').map(Number);

/**
 * One picture: each program's image under its own caption, then the pixels in which the first two differ in red.
 * @return {changedPixels, sizes}; a number of pixels is information for a reviewer, never a verdict
 */
function sideBySide(panels, target) {
    const sizes = panels.map(p => size(p.image)), height = Math.max(...sizes.map(s => s[1])), bar = 54;
    const args = [];
    const panel = (title, colour, input, width) => args.push('(', '-size', `${width}x${bar}`, '-background', colour, '-fill', 'white', '-font', 'DejaVu-Sans-Bold',
        '-gravity', 'center', `caption:${title}`, ...input, '-append', '-bordercolor', colour, '-border', '4', ')');
    panels.forEach((p, i) => panel(p.title.replace(/[%@\\]/g, ' '), ['#1f4e79', '#1b5e20', '#6a1b9a', '#8d4a00'][i], ['(', p.image, '-gravity', 'NorthWest', '-background', 'white', '-extent', `${sizes[i][0]}x${height}`, ')'], sizes[i][0]));
    let changedPixels = null;
    if (panels.length > 1) {
        const width = Math.max(sizes[0][0], sizes[1][0]), same = [0, 1].map(i => `${target}.${i}.png`), diff = `${target}.diff.png`;
        same.forEach((f, i) => execFileSync('convert', [panels[i].image, '-gravity', 'NorthWest', '-background', 'white', '-extent', `${width}x${height}`, f]));
        const run = spawnSync('compare', ['-metric', 'AE', '-fuzz', '3%', '-highlight-color', 'red', '-lowlight-color', '#f4f4f4', ...same, diff], {encoding: 'utf8'});
        changedPixels = Number.parseFloat(run.stderr);
        if (!Number.isFinite(changedPixels)) throw new Error(`compare failed: ${run.stderr.slice(0, 200)}`);
        panel(`DIFFERENCE in red - ${changedPixels} pixels`, '#7f0000', [diff], width);
        execFileSync('convert', [...args, '-gravity', 'NorthWest', '+append', target]);
        [...same, diff].forEach(f => fs.unlinkSync(f));
    } else execFileSync('convert', [...args, '+append', target]);
    return {changedPixels, sizes};
}

module.exports = {parseWords, readPdf, pictures, compareWords, apartFromPage, asWords, hostText, otherOrder, sideBySide};
