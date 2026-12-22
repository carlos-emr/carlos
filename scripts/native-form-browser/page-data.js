/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-only */
'use strict';

/**
 * Page data of a native form from an authoring directory (form.json, and what there is of layout.json, behaviour.json, reports.json, locale),
 * for the browser harness. It does what the server does for the browser part, without its checks. The result is held
 * against what the assembler of the server has written about its own (PageDataFixtureUnitTest), so that no test can pass
 * with data that the server never sends. A test that needs such data changes them after pageData().
 */
const fs = require('node:fs');
const path = require('node:path');

const read = (directory, name) => {
    const file = path.join(directory, name);
    return fs.existsSync(file) ? JSON.parse(fs.readFileSync(file, 'utf8')) : null;
};
const FIXTURE = JSON.parse(fs.readFileSync(path.join(__dirname, '../fixtures/native-form/page-data.json'), 'utf8'));
/** What the package or the record decides: the fixture says only that it is there. */
const FREE = /^(layout|behaviour|plots|messages|facts|parameters|types|initial|waiting|answers\.values|answers\.rows\.\*\[\]\.values|draft\.(set|rows)|results\.\*\.rows|chartRefresh\[\]\.answer)$/;
const NAMED = /^(questions|groups|reports|results|links|answers\.rows)$/;
const kindOf = value => value === null ? 'null' : Array.isArray(value) ? 'array' : typeof value;

/** Refuses a key that the server does not send, one that is missing, and a value of a kind that it never has there. */
function checkAgainstServer(data) {
    const known = FIXTURE[data.record.id === null ? 'new' : 'saved'];
    const inside = Map.groupBy(Object.keys(known).filter(place => /\.[^.*[\]]+$/.test(place)), place => place.slice(0, place.lastIndexOf('.')));
    const fail = (place, problem) => { throw new Error('Page data that the server never sends: ' + place + ' ' + problem); };
    const check = (value, place, name) => {
        const kinds = known[place] ?? fail(name, 'is unknown');
        if (kinds.includes('any')) return;
        if (!kinds.includes(kindOf(value))) fail(name, 'is ' + kindOf(value) + ' instead of ' + kinds.filter(kind => kind !== 'absent').join(' or '));
        if (FREE.test(place) || value === null || typeof value !== 'object') return;
        if (Array.isArray(value)) value.forEach((entry, index) => check(entry, place + '[]', name + '[' + index + ']'));
        else descend(value, place, name + '.');
    };
    const descend = (value, place, prefix) => {
        for (const [key, entry] of Object.entries(value)) if (entry !== undefined) check(entry, NAMED.test(place) ? place + '.*' : place ? place + '.' + key : key, prefix + key);
        const needed = place ? inside.get(place) ?? [] : Object.keys(known).filter(each => /^\w+$/.test(each));
        for (const each of needed) if (!known[each].includes('absent') && value[each.slice(each.lastIndexOf('.') + 1)] === undefined) fail(prefix + each.slice(each.lastIndexOf('.') + 1), 'is missing');
    };
    descend(data, '', '');
    return data;
}

const element = (tag, style, items) => ({kind: 'element', tag, ...style ? {classes: [style]} : {}, items});

/** Names of the operations that write, as the server knows them. */
const OPERATIONS = path.join(__dirname, '../../src/main/java/io/github/carlos_emr/carlos/form/engine/operation');
const WRITES = new Set(fs.readdirSync(OPERATIONS).flatMap(file => [...fs.readFileSync(path.join(OPERATIONS, file), 'utf8').matchAll(/\(Kind\.WRITE, "([^"]+)"/g)].map(([, name]) => name)));

/** The page that the server generates for a page without items (DefaultPages.java). */
function defaultPage(items, controls) {
    const text = words => ({kind: 'text', text: words});
    const controlOf = ({id, type}) => controls[id]?.control ?? (type === 'boolean' ? 'yesno' : '');
    // Without a text, the label of the control, which can have a translation.
    const wording = question => question.text !== undefined || controls[question.id]?.label === undefined ? question.text ?? question.id : text(controls[question.id].label);
    const buttons = question => question.type === 'boolean' ? [{kind: 'field', item: question.id}] : question.options.map(({code, display}) => {
        const words = controls[question.id]?.choices?.[code];
        return element('label', 'nf-option', [{kind: 'field', item: question.id, option: code}, ...words === undefined ? [' ' + display] : [' ', text(words)]]);
    });
    const single = question => {
        const control = controlOf(question);
        if (control === 'yesno' || control === 'radio' && question.type === 'choice')
            return element('fieldset', 'nf-question', [element('legend', 'nf-label', [wording(question)]), element('div', 'nf-options', buttons(question))]);
        const field = {kind: 'field', item: question.id};
        if (control === 'checkbox' || control === 'radio') return element('div', 'nf-question', [element('label', 'nf-option', [field, ' ', wording(question)])]);
        return element('div', 'nf-question', [...control === 'hidden' ? [] : [{...element('label', 'nf-label', [wording(question)]), for: question.id}], field]);
    };
    const button = (name, group) => ({kind: 'button', command: {name, with: {group}}});
    const table = group => [
        element('table', 'nf-rows', [
            element('caption', null, [group.text]),
            element('thead', null, [element('tr', null, [...group.items.map(question => element('th', null, [wording(question)])), element('td', null, [])])]),
            element('tbody', null, [{kind: 'repeat', group: group.id, items: [element('tr', null, [
                ...group.items.map(question => element('td', null, question.type === 'choice' && controlOf(question) === 'radio' ? buttons(question) : [{kind: 'field', item: question.id}])),
                element('td', 'nf-row-actions', ['rowUp', 'rowDown', 'rowRemove'].map(name => button(name, group.id)))])]}])
        ]),
        element('p', 'nf-row-add', [button('rowAdd', group.id)])
    ];
    return items.flatMap(item => item.type === 'group' ? table(item) : [single(item)]);
}

/**
 * A check as the compiler gives it to the page: without questions of its own it is about the whole form, and one that only the
 * completion makes looks at every answer (BehaviourCompiler.usualScope).
 */
const withScope = check => ({...check, scope: check.scope ?? (!check.items?.length || check.on?.includes('complete') && !check.on.includes('save') ? 'always' : 'edited')});

function pageData(directory, {facts = {}, results = {}, answers, record = {}, types = {}, editor = {}, clinic = {}, ...more} = {}) {
    const form = read(directory, 'form.json');
    // As pack.py does it: a form needs no design of its own.
    const layout = read(directory, 'layout.json') ?? {pages: form.pages.map(({text}, index) => ({id: 'page-' + (index + 1), label: text}))};
    const {prefill, effects, ...behaviour} = read(directory, 'behaviour.json') ?? {format: 1};
    // Of what a new record begins with, the page knows the constants of the package only.
    if (prefill) behaviour.prefill = prefill.filter(({value, when, record = 'always'}) => when === undefined && record === 'always' && value !== null && typeof value !== 'object').map(({item, value}) => ({item, value}));
    // The value itself stays on the server.
    if (behaviour.live) behaviour.live = behaviour.live.map(({item}) => ({item}));
    const {reports = {}, plots = {}} = read(directory, 'reports.json') ?? {};
    const questions = {};
    const groups = {};
    form.pages.forEach(({items = []}, index) => {
        const page = layout.pages[index].id;
        const add = (question, group) => {
            const {id, type, text = '', options = [], required = false, readOnly = false, maxLength = null} = question;
            questions[id] = {type, text, page, group, options, required, readOnly, maxLength};
        };
        for (const item of items) {
            if (item.type !== 'group') add(item, null);
            else {
                groups[item.id] = {text: item.text, page, items: item.items.map(({id}) => id), min: 0, max: item.max ?? 50};
                item.items.forEach(question => add(question, item.id));
            }
        }
        layout.pages[index].items ??= defaultPage(items, layout.controls ?? {});
    });
    // The page sends only what it knows better than the server: inputs made of answers, also through a derived value.
    const isOfAnswers = expression => {
        const text = JSON.stringify(expression);
        return /"(item|items|written|column|rows)":/.test(text) || [...text.matchAll(/"derived":"([^"]+)"/g)].some(([, name]) => isOfAnswers(behaviour.derived[name].value));
    };
    // The part of an operation that the compiler gives to the browser. The other words of it come with its results.
    behaviour.operations = Object.fromEntries(Object.entries(behaviour.operations ?? {}).map(([name, {operation, load = 'open', when, unavailable, input = {}}]) => [name, {load,
        ...load === 'open' && when !== undefined ? {when} : {}, ...WRITES.has(operation) ? {writes: true, unavailable} : {},
        input: Object.fromEntries(Object.entries(input).filter(([, value]) => isOfAnswers(value)))}]));
    // The compiled package says these always, also where the author has said nothing.
    if (behaviour.checks) behaviour.checks = behaviour.checks.map(withScope);
    behaviour.lifecycle = {...behaviour.lifecycle, autosave: {mode: 'draft', ...behaviour.lifecycle?.autosave}};
    const isSaved = Boolean(record.id);
    const urls = Object.fromEntries(['save', 'draft', 'invoke', 'report', 'window', 'asset', 'history', 'form', 'latest', 'export']
        .map(name => [name, name === 'export' && !isSaved ? null : '/carlos/form/native' + name[0].toUpperCase() + name.slice(1)]));
    return checkAgainstServer({
        contract: 1, view: 'edit',
        form: {id: form.id, edition: form.edition, release: form.release, title: form.title, language: form.language, manifest: '0'.repeat(64), entry: form.id},
        chart: {demographicNo: '1'},
        record: {...FIXTURE.newRecord, ...record},
        editor: {token: 'token-0', readingToken: null, ...editor}, urls, questions, groups, layout, behaviour, plots,
        reports: Object.fromEntries(Object.entries(reports).map(([id, {title, shows = 'saved', selections = {}}]) =>
            [id, {title, shows, selections: Object.entries(selections).map(([key, {label, when}]) => ({id: key, label, ...when ? {when} : {}}))}])),
        answers: answers ?? {values: {}, rows: {}}, initial: {}, waiting: {}, facts: {today: '2026-06-15', ...facts}, results, parameters: {},
        types: {facts: {today: 'date'}, results: {}, parameters: {}, ...types}, links: {}, chartRefresh: [], undisplayed: [], notices: [], draft: null,
        outdated: [], unavailable: [], unreadable: [], denied: [], messages: {...read(directory, 'locale/' + form.language + '.json')?.messages},
        clinic: {today: '2026-06-15', now: '2026-06-15T16:00:00Z', timeZone: 'America/Toronto', ...clinic}, ...more
    });
}

module.exports = {pageData, withScope};
