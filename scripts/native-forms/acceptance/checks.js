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
 * Comparisons of what a page showed with what the database holds. Every function is pure and returns findings
 * {check, control|column, kind, expected, actual}; an empty list is the only success.
 */
const ON = new Set(['1', 'on', 'true', 'checked', "checked='checked'", 'x', 'yes']);
const OFF = new Set(['', '0', 'off', 'false', 'no']);
const NUMERIC = /^(tinyint|smallint|mediumint|int|bigint|decimal|float|double)\b/;
const TEMPORAL = /^(date|datetime|timestamp)\b/;
/** Columns that a new revision must change by itself. */
const REVISION_COLUMNS = /^(id|formedited|field_edited)$/i;

const lines = text => text.replace(/\r\n?/g, '\n');
/** Two texts, or a text and nothing, that differ only in the white space at their ends. */
const onlySpaces = (a, b) => [a, b].every(v => typeof v === 'string' || v == null) && (a ?? '') !== (b ?? '') && lines(a ?? '').trim() === lines(b ?? '').trim();
const blanks = text => lines(text).length - lines(text).trim().length;
/** White space before a text that fills its column pushes as many letters off its end. */
const pushedOff = (a, b) => typeof a === 'string' && typeof b === 'string' && [[a, b], [b, a]].some(([x, y]) => {
    const lost = lines(y).trim().length - lines(x).trim().length;
    return lost > 0 && lost <= blanks(x) && lines(y).trim().startsWith(lines(x).trim());
});
/** The kind of a difference that comes from white space at the ends of a text, or undefined. */
const spacesKind = (a, b) => onlySpaces(a, b) ? 'spaces' : pushedOff(a, b) ? 'pushed-off' : undefined;

const PLAIN_NUMBER = /^([+-])?(?:(\d+)(?:\.(\d*))?|\.(\d+))$/;

/** Canonical decimal representation of a plain number string, or null for non-numeric / whitespace / NaN / Infinity inputs. */
function canonicalNumber(value) {
    if (typeof value === 'number') return Number.isFinite(value) ? canonicalNumber(String(value)) : null;
    if (typeof value !== 'string') return null;
    const match = PLAIN_NUMBER.exec(value.trim());
    if (!match) return null;
    const sign = match[1] === '-' ? '-' : '';
    const intPart = (match[2] || '0').replace(/^0+(?=\d)/, '');
    const fracPart = (match[3] || match[4] || '').replace(/0+$/, '');
    if (intPart === '0' && fracPart === '') return '0';
    return sign + intPart + (fracPart ? '.' + fracPart : '');
}
const isZero = value => canonicalNumber(value) === '0';
const sameNumber = (a, b) => {
    const ca = canonicalNumber(a), cb = canonicalNumber(b);
    return ca !== null && ca === cb;
};

/** yyyy-mm-dd of a typed or stored date, or null without a valid calendar date and 4-digit year. With the year last, the format says which part is the month. */
function isoDate(text, format) {
    const parts = /^(\d{1,4})[/-](\d{1,2})[/-](\d{1,4})(?:[ T][\d:.]+)?$/.exec(typeof text === 'string' ? text.trim() : '');
    if (!parts) return null;
    const [, a, b, c] = parts;
    if ((a.length === 4) === (c.length === 4)) return null;
    const [y, m, d] = a.length === 4 ? [a, b, c] : /^%m/.test(format || '') ? [c, a, b] : [c, b, a];
    const [year, month, day] = [Number(y), Number(m), Number(d)];
    if (month < 1 || month > 12 || day < 1 || day > 31) return null;
    const check = new Date(Date.UTC(2000, 0, 1));
    check.setUTCFullYear(year, month - 1, day);
    if (check.getUTCFullYear() !== year || check.getUTCMonth() + 1 !== month || check.getUTCDate() !== day) return null;
    return `${y}-${m.padStart(2, '0')}-${d.padStart(2, '0')}`;
}

/** How a stored value differs from the answer that was on the screen, or null if it is the same answer. */
function difference(control, shown, type, stored) {
    const empty = stored === null || stored === '';
    if (control.type === 'checkbox') {
        const text = empty ? '' : String(stored).toLowerCase();
        const ticked = !empty && (ON.has(text) || stored === control.value) && !OFF.has(text);
        if (ticked === shown) return empty || ticked || OFF.has(text) ? null : 'unknown-code';
        return shown ? 'lost' : 'appeared';
    }
    if (shown === null || shown === '') return empty ? null : isZero(stored) ? 'blank-became-zero' : 'appeared';
    if (empty) return isZero(shown) ? 'zero-became-blank' : 'lost';
    if (TEMPORAL.test(type)) return isoDate(shown, control.dateFormat) === isoDate(stored) && isoDate(stored) ? null : 'changed';
    if (NUMERIC.test(type) && sameNumber(shown, stored)) return null;
    const want = lines(shown), got = lines(stored);
    if (want === got) return null;
    return want.startsWith(got) ? 'truncated' : 'changed';
}

/** Names under which a form may keep an answer of its page 1, 2...: by the page, on page 0 for what all pages share, or without a page. */
const placesOf = (name, page) => [...page ? [`${page}/${name}`, `0/${name}`] : [], name];

/** Where the answers of a control name are kept: a column of the form's row or a row of its child relations. */
function storedValue(control, record, page) {
    const name = record.aliases && record.aliases[control] || control;
    if (name in record.columns) return {type: record.columns[name], value: record.row[name]};
    for (const place of placesOf(name, page)) {
        for (const child of record.children || []) if (place in child.values) return {type: child.type, value: child.values[place]};
    }
    return record.children && record.children.length ? {type: record.children[0].type, value: null, child: true} : null;
}

/** Every answer on the screen at the moment of saving is in the saved record, under its own name, and nothing else is. */
function checkStored(controls, shown, record, page) {
    const findings = [], first = new Map();
    for (const control of controls) {
        if (control.type === 'hidden' || !(control.key in shown) || control.disabled) continue;
        const value = shown[control.key], place = storedValue(control.name, record, page);
        if (first.has(control.name)) {
            if (first.get(control.name) !== value) findings.push({check: 'stored', control: control.key, kind: 'shadowed', expected: value, actual: first.get(control.name)});
            continue;
        }
        first.set(control.name, value);
        if (!place) {
            if (value !== null && value !== '' && value !== false) findings.push({check: 'stored', control: control.key, kind: 'no-column', expected: value, actual: null});
            continue;
        }
        const kind = difference(control, value, place.type, place.value);
        if (kind) findings.push({check: 'stored', control: control.key, kind, ...kind === 'truncated' && {box: control.type}, expected: value, actual: place.value});
    }
    // A tick that is missing in its own column and present in another one is the same mistake seen twice.
    const lost = findings.filter(f => f.kind === 'lost' && f.expected === true), appeared = findings.filter(f => f.kind === 'appeared' && f.expected === false);
    if (lost.length && lost.length === appeared.length) {
        lost.forEach((finding, i) => { finding.kind = 'swapped'; finding.column = appeared[i].control; appeared[i].kind = 'swapped'; appeared[i].column = finding.control; });
    }
    return findings;
}

/** The reopened page shows the answers that were on the screen when it was saved. */
function checkShown(check, controls, before, after) {
    const findings = [], notes = [];
    for (const control of controls) {
        if (control.type === 'hidden' || !(control.key in before)) continue;
        const want = before[control.key], got = after[control.key];
        if (want === got || typeof want === 'string' && typeof got === 'string' && lines(want) === lines(got)) continue;
        const finding = {check, control: control.key, ...typeof want === 'string' && {box: control.type}, expected: want, actual: got === undefined ? null : got};
        if (got === undefined) findings.push({...finding, kind: 'control-missing'});
        else if (isoDate(want, control.dateFormat) && isoDate(want, control.dateFormat) === isoDate(got, control.dateFormat)) notes.push({...finding, kind: 'date-format'});
        else findings.push({...finding, kind: spacesKind(want, got) || (want === true || want && !got ? 'lost' : !want ? 'appeared' : lines(want).startsWith(lines(String(got))) ? 'truncated' : 'changed')});
    }
    return {findings, notes};
}

const flat = record => ({...record.row, ...Object.fromEntries((record.children || []).flatMap(c => Object.entries(c.values).map(([k, v]) => [`${c.table}.${k}`, v])))});

/** Two revisions hold the same values. With only, just those columns are compared, for example the ones that were not posted. */
function checkSame(check, older, newer, only = () => true) {
    const a = flat(older), b = flat(newer), findings = [];
    for (const column of new Set([...Object.keys(a), ...Object.keys(b)])) {
        if (REVISION_COLUMNS.test(column) || !only(column)) continue;
        const want = column in a ? a[column] : undefined, got = column in b ? b[column] : undefined;
        if (want !== got) findings.push({check, column, kind: want === undefined ? 'appeared' : got === undefined ? 'lost' : spacesKind(want, got) || (want && got && want.startsWith(got) ? 'truncated' : 'changed'), expected: want ?? null, actual: got ?? null});
    }
    return findings;
}

/** Answers that a save gave to questions which nobody was asked. Nothing and an empty text, or no tick and 0, are the same. */
function checkUntouched(older, newer, touched) {
    const before = flat(older), after = flat(newer), findings = [];
    for (const [column, got] of Object.entries(after)) {
        const type = newer.columns[column] || newer.children?.find(c => column.startsWith(c.table + '.'))?.type || '', want = before[column] ?? null;
        if (REVISION_COLUMNS.test(column) || touched(column)) continue;
        const none = value => value === null || value === '' || /^tinyint\(1\)/.test(type) && OFF.has(String(value));
        if (want === got || none(want) && none(got)) continue;
        findings.push({check: 'untouched', column, kind: !none(want) ? 'changed' : Number(got) === 0 ? 'blank-became-zero' : 'appeared', expected: want, actual: got});
    }
    return findings;
}

/**
 * Whether a program stored (check row) or showed again (check reopened) exactly the answer that stood on its screen at Save.
 * On a page that nobody opened before the save, the stored value takes the place of the screen. apart: kinds of findings that do not count.
 */
function heldAsTyped({pages = {}, findings = [], record}, check, name, apart = []) {
    const control = name.replace(/^[^.]*\.(?:\d+\/)?/, ''), own = check === 'row' ? 'stored' : check, all = Object.values(pages);
    if (findings.some(f => f.check === own && (f.control || f.column) === control && !apart.includes(f.kind))) return false;
    if (all.some(p => p.shown && control in p.shown)) return true;
    const again = all.find(p => p.reopened && control in p.reopened), stored = record?.row?.[control];
    return check === 'reopened' && !!again && typeof stored === 'string' && (again.reopened[control] === stored || isoDate(stored) !== null && isoDate(again.reopened[control]) === isoDate(stored));
}

/** Whether this case itself gave the answer, under the name of the control or of its column. A page can undo an answer, for example an empty radio group. */
function isAnswered({pages = {}}, name) {
    const control = name.replace(/^[^.]*\.(?:\d+\/)?/, '');
    return Object.values(pages).some(p => p.inputs && control in p.inputs && !(p.notApplied && control in p.notApplied));
}

/** Same answers for the same inputs in two programs. Names that only one program has are findings of their own. */
function checkPrograms(a, b) {
    const findings = [];
    const compare = (check, left, right, ignore = () => false) => {
        for (const name of new Set([...Object.keys(left || {}), ...Object.keys(right || {})])) {
            if (ignore(name)) continue;
            const x = left?.[name], y = right?.[name];
            if (x === undefined || y === undefined) findings.push({check, control: name, kind: x === undefined ? 'only-second' : 'only-first', expected: x ?? null, actual: y ?? null});
            else if (x !== y && !(typeof x === 'string' && typeof y === 'string' && lines(x) === lines(y))) {
                const texts = typeof x === 'string' && typeof y === 'string' && x && y, [p, q] = texts ? [x, y].map(v => lines(v).trim()) : [];
                const kind = isoDate(x) && isoDate(x) === isoDate(y) ? 'date-format' : spacesKind(x, y) || (texts && p.startsWith(q) ? 'shorter' : texts && q.startsWith(p) ? 'longer' : 'different');
                findings.push({check, control: name, kind, expected: x, actual: y});
                // A text can be shorter and have other white space around it. These are two differences.
                if (/^(shorter|longer)$/.test(kind) && !x.startsWith(y) && !y.startsWith(x)) findings.push({check, control: name, kind: 'spaces', expected: x, actual: y});
            }
        }
    };
    compare('shown-at-save', a.shown, b.shown);
    compare('row', a.record && flat(a.record), b.record && flat(b.record), name => REVISION_COLUMNS.test(name) || name === 'demographic_no');
    compare('reopened', a.reopened, b.reopened);
    return findings;
}

/** Text answers that the paper lacks or shows only in part. The words of an answer may stand in several lines, and a date may be written in another order. */
function checkPaper(shown, words) {
    const plain = text => text.replace(/\s+/g, ''), paper = plain(words.join(' ')), known = new Set(words);
    const asDate = text => { const [, a, b, c] = /^(\d{4}|\d{1,2})[-/](\d{1,2})[-/](\d{4}|\d{1,2})$/.exec(text) || []; return a ? [[a, b, c], [c, b, a], [b, c, a], [b, a, c]].flatMap(parts => [parts.join('/'), parts.join('-')]) : []; };
    const isWhole = text => paper.includes(plain(text)) || text.split(/\s+/).filter(Boolean).every(word => known.has(word)) || asDate(text).some(date => known.has(date));
    return Object.entries(shown).filter(([, text]) => typeof text === 'string' && text.trim() && !isWhole(text)).map(([control, text]) => ({check: 'print', control, kind: 'not-on-paper', expected: text,
        actual: text.split(/\s+/).filter(word => known.has(word)).join(' ') || null}));
}

module.exports = {checkPaper, placesOf, spacesKind, heldAsTyped, isAnswered, REVISION_COLUMNS, isoDate, difference, storedValue, checkStored, checkShown, checkSame, checkUntouched, checkPrograms};
