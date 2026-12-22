/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-only */
'use strict';

/**
 * Page data of a native form from an authoring directory (form.json, layout.json, behaviour.json, reports.json, locale),
 * for the browser harness. It does what the server does for the browser part, without its checks.
 */
const fs = require('node:fs');
const path = require('node:path');

const read = (directory, name) => {
    const file = path.join(directory, name);
    return fs.existsSync(file) ? JSON.parse(fs.readFileSync(file, 'utf8')) : null;
};
const element = (tag, style, items) => ({kind: 'element', tag, ...style ? {classes: [style]} : {}, items});

/** Names of the operations that write, as the server knows them. */
const OPERATIONS = path.join(__dirname, '../../src/main/java/io/github/carlos_emr/carlos/form/engine/operation');
const WRITES = new Set(fs.readdirSync(OPERATIONS).flatMap(file => [...fs.readFileSync(path.join(OPERATIONS, file), 'utf8').matchAll(/\(Kind\.WRITE, "([^"]+)"/g)].map(([, name]) => name)));

/** The page that the server generates for a page without items. */
function defaultPage(items, controls) {
    const buttons = question => question.type === 'boolean' ? [{kind: 'field', item: question.id}]
        : question.options.map(({code, display}) => element('label', 'nf-option', [{kind: 'field', item: question.id, option: code}, ' ' + display]));
    const single = question => {
        const control = controls[question.id]?.control ?? (question.type === 'boolean' ? 'yesno' : '');
        if (control === 'yesno' || control === 'radio' && question.type === 'choice')
            return element('fieldset', 'nf-question', [element('legend', 'nf-label', [question.text]), element('div', 'nf-options', buttons(question))]);
        const field = {kind: 'field', item: question.id};
        if (control === 'checkbox' || control === 'radio') return element('div', 'nf-question', [element('label', 'nf-option', [field, ' ' + question.text])]);
        return element('div', 'nf-question', [{...element('label', 'nf-label', [question.text]), for: question.id}, field]);
    };
    const button = (name, group) => ({kind: 'button', command: {name, with: {group}}});
    const table = group => [
        element('table', 'nf-rows', [
            element('caption', null, [group.text]),
            element('thead', null, [element('tr', null, [...group.items.map(question => element('th', null, [question.text])), element('td', null, [])])]),
            element('tbody', null, [{kind: 'repeat', group: group.id, items: [element('tr', null, [
                ...group.items.map(question => element('td', null, [{kind: 'field', item: question.id}])),
                element('td', 'nf-row-actions', ['rowUp', 'rowDown', 'rowRemove'].map(name => button(name, group.id)))])]}])
        ]),
        element('p', 'nf-row-add', [button('rowAdd', group.id)])
    ];
    return items.flatMap(item => item.type === 'group' ? table(item) : [single(item)]);
}

function pageData(directory, {facts = {}, results = {}, answers, record = {}, types = {}, ...more} = {}) {
    const form = read(directory, 'form.json');
    const layout = read(directory, 'layout.json');
    const {prefill, effects, ...behaviour} = read(directory, 'behaviour.json') ?? {format: 1};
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
    return {
        contract: 1, view: 'edit',
        form: {id: form.id, edition: form.edition, release: form.release, title: form.title, language: form.language, manifest: '0'.repeat(64), entry: form.id},
        chart: {demographicNo: '1'},
        record: {id: null, isNew: true, isReadOnly: false, isLatest: true, created: null, edited: null, author: null, origin: 'carlos', complete: null, page: null, ...record},
        editor: {token: 'token-0'}, questions, groups, layout, behaviour, plots,
        reports: Object.fromEntries(Object.entries(reports).map(([id, {title, shows = 'saved', selections = {}}]) =>
            [id, {title, shows, selections: Object.entries(selections).map(([key, {label, when}]) => ({id: key, label, ...when ? {when} : {}}))}])),
        answers: answers ?? {values: {}, rows: {}}, initial: {}, waiting: {}, facts: {today: '2026-06-15', ...facts}, results, parameters: {},
        types: {facts: {today: 'date'}, results: {}, parameters: {}, ...types}, links: {}, chartRefresh: [], undisplayed: [], notices: [], draft: null,
        messages: {...read(directory, 'locale/' + form.language + '.json')?.messages}, clinic: {today: '2026-06-15', timeZone: 'America/Toronto'}, ...more
    };
}

module.exports = {pageData};
