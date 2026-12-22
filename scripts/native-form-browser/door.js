/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-only */
'use strict';

/*
 * What the engine refuses because of the request alone, so that a test cannot pass with a page that CARLOS would send away.
 * The rules are those of JsonBody, AnswerCodec, Editors, EditResolver, SaveService, DraftService, InvocationService and
 * ReportService, and each one names its class. The rules of a package (required answers, checks, results) are not repeated:
 * the shared case files compare those.
 */
const FIELDS = {
    nativeSave: ['token', 'receipt', 'submission', 'page', 'set', 'rows', 'accepted', 'refresh', 'timed', 'keepDraft'],
    nativeDraft: ['token', 'action', 'page', 'set', 'rows'],
    nativeInvoke: ['token', 'receipt', 'operation', 'input'],
    nativeReport: ['token', 'record', 'report', 'selection', 'set', 'rows', 'refresh'],
    nativeWindow: ['token', 'open']
};
const LINK_ID = /^[A-Za-z_][A-Za-z0-9_.-]{0,190}$/;
const ROW_KEY = /^[A-Za-z0-9][A-Za-z0-9_.-]{0,63}$/;
const UUID = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/;
const CHANGING_STEPS = new Set(['assign', 'clear', 'calculate', 'rows']);

/** A refusal with the status and code of the engine. The reason is for the reader of a failed test. */
class Refused extends Error {
    constructor(status, code, reason, items = []) {
        super(reason);
        this.status = status;
        this.code = code;
        this.items = items;
    }
}
const invalid = reason => new Refused(400, 'invalid', reason);
const need = (isRight, reason) => { if (!isRight) throw invalid(reason); };
const isObject = value => typeof value === 'object' && value !== null && !Array.isArray(value);
const recorded = answer => answer?.[0] === 'VALUE' || answer?.[0] === 'UNREPRESENTED' ? answer[1] : null;
const plain = text => text?.replace(/\r\n?/g, '\n') ?? null;

/** JsonBody and AnswerCodec: the form of a request, before anybody looks at what it is about. */
function form(kind, type, body) {
    if (!/^application\/json\s*(;\s*charset=utf-8)?$/i.test(type ?? '')) throw new Refused(415, 'invalid', 'content type');
    need(isObject(body), 'one object');
    for (const name of Object.keys(body)) need(FIELDS[kind].includes(name), 'unknown field ' + name);
    const text = (name, length, isNeeded) => {
        const value = body[name] ?? null;
        need(value === null ? !isNeeded : typeof value === 'string' && value.length <= length && (!isNeeded || value.trim()), 'field ' + name);
    };
    const names = (name, count) => {
        const list = body[name] ?? [];
        need(Array.isArray(list) && list.length <= count && new Set(list).size === list.length && list.every(each => typeof each === 'string' && each.length <= 255), 'field ' + name);
    };
    const flag = (name, isNeeded) => need(typeof body[name] === 'boolean' || !isNeeded && (body[name] ?? null) === null, 'field ' + name);
    const exact = value => need(value.isWellFormed() && !value.includes('\0'), 'a character that cannot be stored');
    const set = (values, place) => {
        need(isObject(values), place);
        for (const [item, value] of Object.entries(values)) {
            need(LINK_ID.test(item), 'question ' + item);
            need(value === null || ['boolean', 'string'].includes(typeof value), 'answer of ' + item);
            if (typeof value === 'string') exact(value);
        }
    };
    if (kind !== 'nativeReport') text('token', 200, true);
    if (FIELDS[kind].includes('receipt')) need(UUID.test(body.receipt), 'receipt');
    if (FIELDS[kind].includes('set')) {
        set(body.set ?? {}, 'field set');
        need(isObject(body.rows ?? {}), 'field rows');
        for (const [group, rows] of Object.entries(body.rows ?? {})) {
            need(LINK_ID.test(group) && Array.isArray(rows), 'rows of ' + group);
            for (const row of rows) {
                need(isObject(row) && Object.keys(row).every(name => ['key', 'set'].includes(name)) && ROW_KEY.test(row.key), 'row of ' + group);
                set(row.set ?? {}, 'row of ' + group);
            }
            need(new Set(rows.map(({key}) => key)).size === rows.length, 'row keys of ' + group);
        }
    }
    switch (kind) {
        case 'nativeSave':
            text('submission', 128, true);
            text('page', 128);
            names('accepted', 5000);
            names('refresh', 200);
            flag('timed');
            flag('keepDraft');
            break;
        case 'nativeDraft':
            need(['keep', 'discard'].includes(body.action), 'field action');
            break;
        case 'nativeInvoke':
            text('operation', 128, true);
            need(isObject(body.input ?? {}), 'field input');
            break;
        case 'nativeReport':
            text('token', 200);
            text('record', 10);
            text('report', 128, true);
            text('selection', 64 * 129);
            names('refresh', 200);
            need((body.token ?? null) === null !== ((body.record ?? null) === null), 'either a saved record or an open editor');
            need((body.record ?? null) === null || /^[1-9][0-9]{0,9}$/.test(body.record), 'field record');
            need((body.token ?? null) !== null || [body.set, body.rows, body.refresh].every(part => !Object.keys(part ?? {}).length), 'a saved record is printed as it is stored');
            break;
        default:
            flag('open', true);
    }
}

/** Questions that a rule or a command of the package can change, so that a new answer to one that is read-only can be right. */
function targets({behaviour, layout}) {
    const found = new Set([...(behaviour.calculations ?? []).map(({item}) => item), ...(behaviour.copies ?? []).map(({to}) => to),
        ...(behaviour.dependencies ?? []).flatMap(({items}) => items), ...(behaviour.choices ?? []).flatMap(({members}) => members)]);
    const texts = value => {
        if (typeof value === 'string') found.add(value);
        else if (value && typeof value === 'object') for (const [key, each] of Object.entries(value)) {
            found.add(key);
            texts(each);
        }
    };
    const visit = node => {
        if (!node || typeof node !== 'object') return;
        if (CHANGING_STEPS.has(node.do) || node.name && isObject(node.with)) texts(node);
        Object.values(node).forEach(visit);
    };
    visit(behaviour);
    visit(layout);
    return found;
}

/** AnswerValues: whether the text is an answer to its question at all. */
function isAnswer({type, options, maxLength}, text) {
    if (maxLength && [...text].length > maxLength) return false;
    switch (type) {
        case 'boolean': return text === 'true' || text === 'false';
        case 'choice': return options.some(({code}) => code === text);
        case 'date': return /^\d{4}-\d\d-\d\d$/.test(text) && new Date(text + 'T00:00:00Z').toJSON()?.startsWith(text);
        case 'decimal': return /^[+-]?\d{1,40}([.]\d{1,40})?$/.test(text);
        // eslint-disable-next-line no-control-regex
        default: return !/[\0-\x08\x0b\x0c\x0e-\x1f\x7f\ufffe\uffff]/.test(text);
    }
}

/**
 * EditResolver and PlanEvaluator: the answers of a request in the opened form {data, answers, offered, waiting}.
 *
 * @return {wrong, isEdited, pages}: answers that are refused, whether anything is different from the opened ones, and the
 *     pages with an answer that is
 */
function answers({data, answers: saved, offered, waiting}, {set = {}, rows = {}, refresh = []}) {
    const {questions, groups} = data;
    const free = targets(data);
    const wrong = [];
    const pages = new Set();
    let isEdited = refresh.length > 0;
    const edit = (item, value, before) => {
        const text = value === null || value === '' ? null : String(value);
        if (plain(text) === plain(recorded(before))) return;
        isEdited = true;
        const question = questions[item];
        pages.add(question.page);
        if (question.readOnly && !free.has(item)) wrong.push({item, message: 'FAKE ' + item + ' is read-only.'});
        else if (text !== null && !isAnswer(question, text)) wrong.push({item, message: 'FAKE This is no answer to ' + item + '.'});
    };
    for (const [item, value] of Object.entries(set)) {
        need(questions[item] && !questions[item].group, 'question ' + item);
        // To send a suggested answer is to confirm it.
        if (item in waiting) {
            isEdited = true;
            pages.add(questions[item].page);
        }
        edit(item, value, saved.values[item]);
    }
    for (const [group, lines] of Object.entries(rows)) {
        need(groups[group], 'group ' + group);
        const known = new Map(saved.rows[group].map(({key, values}) => [key, values]));
        for (const {key, set: values = {}} of lines) {
            need(known.has(key) || key.startsWith('new-'), 'row ' + key + ' of ' + group);
            for (const [item, value] of Object.entries(values)) {
                need(groups[group].items.includes(item), 'question ' + item + ' of ' + group);
                edit(item, value, known.get(key)?.[item]);
            }
        }
        if (lines.length !== known.size || lines.some(({key}, index) => [...known.keys()][index] !== key)) {
            isEdited = true;
            pages.add(groups[group].page);
        }
        if (groups[group].max > 0 && lines.length > groups[group].max && lines.length > known.size) wrong.push({item: group, message: 'FAKE Too many rows.'});
    }
    for (const item of refresh) need(offered.has(item), 'chart value of ' + item + ' is not offered');
    return {wrong, isEdited, pages};
}

/** The answers of the next revision: {answers, offered} of the form after a save. */
function store(form, {set, rows, refresh}, nextKey) {
    const {values} = form.answers;
    const pair = value => value === null ? ['NULL', null] : value === '' ? ['BLANK', null] : ['VALUE', String(value)];
    const changed = (old, changes) => ({...old, ...Object.fromEntries(Object.entries(changes ?? {}).map(([item, value]) => [item, pair(value)]))});
    for (const item of refresh) {
        // What was typed after the chart value was taken over is newer.
        if (!(item in set)) values[item] = form.offered.get(item);
        form.offered.delete(item);
    }
    form.answers.values = changed(values, set);
    for (const [group, lines] of Object.entries(rows)) {
        const known = new Map(form.answers.rows[group].map(row => [row.key, row.values]));
        form.answers.rows[group] = lines.map(({key, set: changes}) => ({key: known.has(key) ? key : nextKey(), values: changed(known.get(key), changes)}));
    }
}

module.exports = {Refused, answers, form, invalid, store};
