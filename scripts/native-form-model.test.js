/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const path = require('node:path');
const {afterEach, before, describe, it} = require('node:test');

const {withScope} = require('./native-form-browser/page-data.js');

const MODULES = path.join(__dirname, '../src/main/webapp/js/native-form/');
let model;
let plot;
let messages;
before(async () => { [model, plot, messages] = await Promise.all(['model', 'plot', 'messages'].map(name => import(MODULES + name + '.js'))); });

/** Page data of an invented form; questions are given as {id: type} or {id: {type, …}}. */
function open({questions = {}, groups = {}, values = {}, rows = {}, initial, controls = {}, pages = [{id: 'p'}], behaviour = {}, results = {}, record, facts = {}, types = {}, waiting, unavailable, outdated, clinic = {}, token = 'token-0'}) {
    const all = {};
    const add = (id, question, group = null) => { all[id] = {text: 'Question ' + id, page: 'p', options: [], maxLength: null, group, ...typeof question === 'string' ? {type: question} : question}; };
    for (const [id, question] of Object.entries(questions)) add(id, question);
    const made = Object.fromEntries(Object.entries(groups).map(([id, {items, ...more}]) => {
        for (const [item, question] of Object.entries(items)) add(item, question, id);
        return [id, {text: id, page: 'p', items: Object.keys(items), min: 0, max: 3, ...more}];
    }));
    return new model.FormModel({view: 'edit', form: {language: 'en'}, record: {id: '9', isNew: false, isReadOnly: false, ...record}, editor: {token}, questions: all, groups: made,
        layout: {controls, pages}, answers: {values, rows}, initial, waiting, behaviour: {...behaviour, checks: behaviour.checks?.map(withScope)}, results, facts, types, unavailable, outdated, parameters: {}, clinic: {timeZone: 'America/Toronto', ...clinic}});
}

const VALUE = text => ['VALUE', text];
/** The part of a save response that concerns the answers, for a form without repeating groups and suggestions. */
const SAVED = {rowKeys: {}, waiting: {}};
const enter = (form, id, text, row) => form.edit([[form.cell(id, row), model.answer(text)]]);
const shown = (form, id, row) => form.cell(id, row).answer.text;
const kinds = (form, events, options) => form.findings(events, options).map(({kind, id, cells}) => [kind, id ?? cells[0]?.id].join(' '));

describe('an expression', () => {
    it('can be made of the answers of the record, whatever was entered since', () => {
        const form = open({questions: {a: 'decimal', word: 'string'}, groups: {list: {items: {n: 'decimal'}}}, values: {a: VALUE('1'), word: VALUE('FAKE old')},
            rows: {list: [{key: '1', values: {n: VALUE('5')}}, {key: '2', values: {n: VALUE('6')}}]}, behaviour: {derived: {twice: {value: {mul: [{item: 'a'}, 2]}}}}});
        const expressions = [{item: 'a'}, {written: 'word'}, {derived: 'twice'}, {sum: [{column: 'n'}]}, {countRows: [{rows: 'list'}, {gt: [{item: 'n'}, 5]}]}];
        const values = scope => expressions.map(json => { const value = form.value(json, scope); return typeof value === 'string' ? value : Number(String(value)); });
        enter(form, 'a', '3');
        enter(form, 'word', 'FAKE new');
        enter(form, 'n', '9', form.rows('list')[0]);
        form.removeRow(form.rows('list')[1]);
        assert.deepEqual([values(), values({isUntouched: true})], [[3, 'FAKE new', 6, 9, 1], [1, 'FAKE old', 2, 11, 1]]);
        assert.deepEqual(values({recorded: new Map()}), [1, 'FAKE old', 2, 11, 1]);
        const pending = form.snapshot();
        enter(form, 'a', '7');
        form.saved(pending, {rowKeys: {list: ['1']}, waiting: {}});
        assert.deepEqual(values({recorded: new Map()}), [3, 'FAKE new', 6, 9, 1]);
        assert.equal(shown(form, 'a'), '7');
    });
});

describe('a question whose answer is one line', () => {
    const questions = {use: 'boolean', from: 'text', copy: 'text', result: 'text', pressed: 'text', note: 'text'};
    const one = {newline: 'blank'};
    const behaviour = {copies: [{from: 'from', to: 'copy'}], dependencies: [{items: ['note'], when: {item: 'use'}, effect: 'show', otherwise: 'clear'}],
        calculations: [{item: 'result', value: {item: 'from'}}, {item: 'pressed', mode: 'command', override: 'allowed', value: {item: 'from'}}]};
    const make = values => open({questions, controls: {copy: one, result: one, pressed: one, note: one}, behaviour, values: Object.fromEntries(Object.entries(values).map(([id, text]) => [id, VALUE(text)]))});

    it('takes results, copies and answers of commands without their line breaks', () => {
        const form = make({use: 'true'});
        enter(form, 'from', 'a\r\nb\nc');
        form.calculate(['pressed']);
        assert.deepEqual(form.patch().set, {from: 'a\r\nb\nc', copy: 'a b c', result: 'a b c', pressed: 'a b c'});
    });

    it('keeps the line breaks that are recorded until somebody edits them', () => {
        const old = 'a\r\nb';
        const form = make({use: 'true', from: 'x', copy: old, result: old, pressed: old, note: old});
        for (const cell of form.everyCell()) form.leave(cell);
        assert.deepEqual([form.patch().set, shown(form, 'note')], [{}, old]);
        // What a rule has cleared comes back as it is recorded.
        enter(form, 'use', 'false');
        enter(form, 'use', 'true');
        assert.deepEqual([form.patch().set, shown(form, 'note')], [{}, old]);
        enter(form, 'note', 'a\nb.');
        assert.deepEqual(form.patch().set, {note: 'a b.'});
        for (const again of [old, 'a\nb']) {
            enter(form, 'note', 'FAKE');
            enter(form, 'note', again);
            assert.deepEqual([form.patch().set, shown(form, 'note')], [{}, old]);
        }
    });
});

describe('answers in the browser and on the server', () => {
    const {cases, saves, suggestions} = JSON.parse(readFileSync(path.join(__dirname, '../src/test/resources/native-forms/answer-cases.json'), 'utf8'));
    const texts = values => Object.fromEntries(Object.entries(values ?? {}).map(([id, text]) => [id, Array.isArray(text) ? text : VALUE(text)]));
    const put = (form, edits) => form.edit(Object.entries(edits).map(([id, text]) => [form.cell(id), model.answer(text)]));
    for (const {name, items, controls, behaviour, stored, edits, sent, answers, locked = [], refused = [], asks = [], calculated, kept = []} of cases) it(name, () => {
        const form = open({questions: Object.fromEntries(items.map(({id, ...question}) => [id, question])), controls, behaviour, record: {isNew: !stored}, values: texts(stored)});
        for (const edit of edits) put(form, edit);
        if (calculated) assert.deepEqual(form.calculate(calculated).locked.map(({id}) => id), kept);
        const found = form.findings(['save']);
        const of = wanted => found.filter(({severity}) => severity === wanted);
        assert.deepEqual(of('error').flatMap(({cells}) => cells.map(({id}) => id)), refused);
        if (refused.length) return;
        assert.deepEqual(of('confirm').map(({id}) => id), asks);
        assert.deepEqual(form.patch().set, sent);
        const recorded = items.map(({id}) => form.cell(id)).filter(cell => model.isRecorded(cell.answer));
        assert.deepEqual(Object.fromEntries(recorded.map(cell => [cell.id, cell.answer.text])), answers);
        assert.deepEqual(items.map(({id}) => id).filter(id => form.gate(form.cell(id)).locked), locked);
    });

    const placeOf = text => { const [item, row = null] = text.split(' '); return {item, row}; };
    const marked = form => [...form.everyCell()].filter(({isStale}) => isStale).map(({id, row}) => [id, ...row ? [row.key] : []].join(' '));

    /** The part of a save response that concerns the answers: what the record holds for the questions without one, and what it marks. */
    const reply = (form, stores, untouched, outdated) => {
        const texts = cells => Object.fromEntries([...cells].filter(({id, answer}) => id in stores && !model.isRecorded(answer)).map(({id}) => [id, VALUE(stores[id])]));
        const rows = [...form.groups.keys()].map(id => [id, form.rows(id)]);
        const changed = rows.map(([id, list]) => [id, list.map(row => ({key: row.key, values: texts(row.cells.values())})).filter(({values}) => Object.keys(values).length)]);
        // The page has sent its results, so the reply names only the places of the columns.
        const places = untouched.map(placeOf).filter(({item}) => item in stores);
        return {rowKeys: Object.fromEntries(rows.map(([id, list]) => [id, list.map(({key}) => key)])), waiting: {},
            stored: {values: texts(form.single.values()), rows: Object.fromEntries(changed.filter(([, list]) => list.length))}, untouched: places, outdated: outdated?.map(placeOf)};
    };

    /** Adds, removes and moves rows until these are there in this order. */
    const arrange = (form, id, keys) => {
        for (const row of form.rows(id).filter(({key}) => !keys.includes(key))) form.removeRow(row);
        for (let more = keys.length - form.rows(id).length; more > 0; more--) form.addRow(id);
        keys.forEach((key, place) => {
            while (form.rows(id)[place].key !== key) form.moveRow(form.rows(id).find(row => row.key === key), -1);
        });
    };

    const dose = (form, operation, gives) => form.typedResult(operation, gives ? {state: 'ok', rows: [{dose: gives}]} : {state: 'failed', rows: [], message: null});

    for (const {name, pages, behaviour, stored, storedRows = {}, stores = {}, unavailable = [], outdated, steps} of saves) it(name, () => {
        const results = Object.fromEntries(Object.keys(behaviour.operations ?? {}).map(id => [id, {state: unavailable.includes(id) ? 'failed' : 'ok', rows: []}]));
        const all = pages.flatMap(({id: page = 'p', items}) => items.map(({id, ...question}) => [id, {page, ...question}]));
        const groups = Object.fromEntries(all.filter(([, {type}]) => type === 'group').map(([id, {items, page}]) => [id, {page, items: Object.fromEntries(items.map(({id: item, ...question}) => [item, question]))}]));
        const rows = Object.fromEntries(Object.entries(storedRows).map(([id, list]) => [id, list.map((values, index) => ({key: String(index + 1), values: texts(values)}))]));
        const form = open({questions: Object.fromEntries(all.filter(([, {type}]) => type !== 'group')), groups, rows,
            pages: pages.map(({id = 'p', when}) => ({id, when})), behaviour, results, types: {results: Object.fromEntries(Object.keys(results).map(id => [id, {dose: 'decimal'}]))}, record: {isNew: !stored}, values: texts(stored), outdated: outdated?.map(placeOf)});
        steps.forEach(({edits = {}, rows: order = {}, lookups = [], submission = 'save', refused = [], asks = [], sent, during = {}, shown: expected = {}, renewed: again = {}, untouched = [], outdated: marks}, index) => {
            for (const {operation, gives, renewed} of lookups) form.setResult(operation, dose(form, operation, gives), renewed);
            for (const [id, keys] of Object.entries(order)) arrange(form, id, keys);
            for (const [id, given] of Object.entries(edits)) {
                if (!groups[id]) enter(form, id, given);
                else for (const [key, values] of Object.entries(given)) for (const [item, text] of Object.entries(values)) enter(form, item, text, form.rows(id).find(row => row.key === key));
            }
            const found = form.findings(submission === 'save' ? ['save'] : ['save', 'complete'], {submission});
            const of = severity => found.filter(finding => finding.severity === severity);
            assert.deepEqual(of('error').map(({cells}) => cells[0].id), refused, 'refused in step ' + index);
            assert.deepEqual(of('confirm').map(({id}) => id), refused.length ? [] : asks, 'asked in step ' + index);
            if (refused.length) return;
            if (sent) assert.deepEqual(form.patch(), {set: {}, rows: {}, ...sent}, 'sent in step ' + index);
            if (outdated) assert.deepEqual(marked(form), marks, 'marked before the save of step ' + index);
            const [snapshot, answer] = [form.snapshot(), reply(form, stores, untouched, marks)];
            for (const [id, text] of Object.entries(during)) enter(form, id, text);
            form.saved(snapshot, answer);
            if (outdated) assert.deepEqual(marked(form), marks, 'marked after the save of step ' + index);
            for (const [id, value] of Object.entries(expected)) {
                if (!groups[id]) assert.equal(shown(form, id) ?? null, value, id + ' after step ' + index);
                else for (const [number, values] of Object.entries(value)) for (const [item, text] of Object.entries(values)) assert.equal(shown(form, item, form.rows(id)[number - 1]), text, item + ' of row ' + number);
            }
            for (const [operation, {gives}] of Object.entries(again)) form.setResult(operation, dose(form, operation, gives));
        });
    });

    for (const {name, pages, behaviour, stored, initial, waiting, page, accepted = [], edits, left} of suggestions) it(name, () => {
        const [questions, groups] = [{}, {}];
        for (const {id: place, items} of pages) for (const {id, type, items: inside} of items) {
            if (type !== 'group') questions[id] = {type, page: place};
            else groups[id] = {page: place, items: Object.fromEntries(inside.map(item => [item.id, {type: item.type, page: place}]))};
        }
        const form = open({questions, groups, pages: pages.map(({id}) => ({id})), behaviour, record: {isNew: !stored}, values: texts(stored), initial: texts(initial), waiting});
        form.setPage(page);
        for (const id of accepted) form.confirm(form.cell(id));
        for (const edit of edits) for (const [id, given] of Object.entries(edit)) {
            if (!Array.isArray(given)) enter(form, id, given);
            else for (const values of given) {
                const row = form.addRow(id);
                for (const [item, text] of Object.entries(values)) enter(form, item, text, row);
            }
        }
        assert.deepEqual(form.suggested.filter(cell => form.isHeld(cell)).map(({id}) => id).sort(), left);
    });

    const several = JSON.parse(readFileSync(path.join(__dirname, '../src/test/resources/native-forms/copy-cases.json'), 'utf8'));
    for (const {name, answers, mail, locked} of several.cases) it('several copies to one question: ' + name, () => {
        const form = open({questions: several.questions, behaviour: {copies: several.copies}});
        for (const [id, text] of Object.entries(answers)) enter(form, id, text);
        assert.deepEqual([shown(form, 'mail') ?? null, Boolean(form.gate(form.cell('mail')).locked)], [mail, locked]);
    });

    it('make a check once that names an answer outside of the rows and one inside, however many rows there are', () => {
        for (const count of [0, 1, 3]) {
            const form = open({questions: {home: 'string'}, groups: {visits: {items: {count: 'decimal'}}}, values: {home: VALUE('x')},
                rows: {visits: Array.from({length: count}, (_, index) => ({key: String(index + 1), values: {count: VALUE('1')}}))},
                behaviour: {checks: [{id: 'both', items: ['home', 'count'], valid: {missing: {item: 'home'}}, on: ['save'], scope: 'always', message: 'm'}]}});
            assert.deepEqual(kinds(form, ['save']), ['check both'], count + ' rows');
        }
    });

    it('tells what an answer would replace, and counts an answer that stands in two mirrored choices once', () => {
        const YES = VALUE('true');
        const form = open({questions: {a1: 'boolean', a2: 'boolean', a3: 'boolean', b1: 'boolean', b2: 'boolean', b3: 'boolean', note: 'string'}, values: {a2: YES, b2: YES, note: VALUE('x')},
            behaviour: {choices: [{members: ['a1', 'a2', 'a3']}, {members: ['b1', 'b2', 'b3']}, ...['1', '2', '3'].map(number => ({members: ['a' + number, 'b' + number], relation: 'mirror'}))]}});
        const replacedBy = (id, text) => form.effectOf(form.cell(id), model.answer(text)).replaced.map(cell => cell.id);
        assert.deepEqual([replacedBy('a1', 'true'), replacedBy('b3', 'true'), replacedBy('a2', 'true'), replacedBy('a1', 'false'), replacedBy('a2', 'false'), replacedBy('note', 'x'), replacedBy('note', 'y')],
            [['a2'], ['b2'], [], [], ['a2'], [], ['note']]);
        const mixed = open({questions: {a1: 'boolean', a2: 'boolean', a3: 'boolean'}, values: {a1: YES, a2: YES, a3: YES}, behaviour: {choices: [{members: ['a1', 'a2', 'a3']}]}});
        assert.deepEqual(mixed.effectOf(mixed.cell('a1'), model.answer('true')).replaced.map(({id}) => id), ['a2', 'a3'], 'to choose one of several stored answers takes the others away');
    });

    it('knows an answer with which every new record begins, whoever has given it, and its copy in a mirrored choice', () => {
        const form = open({questions: {a: 'boolean', b: 'boolean', aAgain: 'boolean', unit: 'string', size: 'decimal', free: 'string'}, groups: {lines: {items: {word: 'string'}}},
            values: {a: VALUE('true'), aAgain: VALUE('true'), unit: VALUE('kg'), size: VALUE('2.0'), free: VALUE('kg')}, rows: {lines: [{key: '1', values: {word: VALUE('kg')}}]},
            behaviour: {prefill: [{item: 'a', value: true}, {item: 'unit', value: 'kg'}, {item: 'size', value: 2}, {item: 'b', value: true}], choices: [{members: ['a', 'aAgain'], relation: 'mirror'}, {members: ['a', 'b']}]}});
        const defaults = () => [...form.everyCell()].filter(cell => form.isDefault(cell)).map(({id}) => id);
        assert.deepEqual(defaults(), ['a', 'aAgain', 'unit', 'size']);
        enter(form, 'b', 'true');
        enter(form, 'unit', 'lb');
        enter(form, 'size', '2.5');
        assert.deepEqual(defaults(), ['b']);
        enter(form, 'unit', null);
        assert.deepEqual(defaults(), ['b'], 'an empty box is no answer of anybody');
    });

    it('still checks a row that was added in this window after a save gave it another key', () => {
        const checks = [{id: 'high', items: ['weight'], valid: {le: [{item: 'weight'}, 10]}, on: ['complete'], scope: 'edited', message: 'm'},
            {id: 'few', items: ['weight', 'size'], valid: {gt: [{countRows: ['visits']}, 5]}, on: ['complete'], scope: 'edited', message: 'm'}];
        const form = open({questions: {other: 'string'}, groups: {visits: {items: {weight: 'decimal'}}, boxes: {items: {size: 'decimal'}}}, rows: {visits: [{key: '1', values: {weight: VALUE('30')}}, {key: '2', values: {weight: VALUE('5')}}]}, behaviour: {checks}});
        enter(form, 'other', 'x');
        assert.deepEqual(kinds(form, ['complete']), [], 'an old row prevents nothing');
        enter(form, 'weight', '20', form.addRow('visits'));
        form.saved(form.snapshot(), {rowKeys: {visits: ['7', '8', '9'], boxes: []}, waiting: {}});
        assert.deepEqual(form.findings(['complete']).map(({id, row}) => [id, row?.key]), [['high', '9'], ['few', undefined]]);
        form.removeRow(form.rows('visits')[2]);
        form.saved(form.snapshot(), {rowKeys: {visits: ['7', '8'], boxes: []}, waiting: {}});
        assert.deepEqual(kinds(form, ['complete']), []);
        form.removeRow(form.rows('visits')[0]);
        form.saved(form.snapshot(), {rowKeys: {visits: ['8'], boxes: []}, waiting: {}});
        assert.deepEqual(kinds(form, ['complete']), ['check few'], 'a row of the opening is missing');
    });

    it('marks what was made of the rows of an earlier question, and says what the rows lack', () => {
        const last = {result: 'last', field: 'value'};
        const form = open({questions: {weight: 'decimal', change: 'decimal'}, values: {weight: VALUE('80'), change: VALUE('10')}, types: {results: {last: {value: 'decimal'}}},
            results: {last: {state: 'ok', rows: [{value: '70'}], message: 'FAKE some are not shown'}}, behaviour: {derived: {none: {type: 'boolean', value: {missing: last}}},
                calculations: [{item: 'change', value: {sub: [{item: 'weight'}, last]}}]}});
        assert.deepEqual([form.remarksOf(last), form.remarksOf({derived: 'none'}), form.remarksOf({item: 'weight'})], [['FAKE some are not shown'], ['FAKE some are not shown'], []]);
        form.setResult('last', {state: 'failed', rows: [], message: null});
        assert.deepEqual([shown(form, 'change'), form.resultState(form.cell('change'))], ['10', 'stale'], 'the rows are of another question now');
        assert.deepEqual(kinds(form, ['save']), ['stale calculation:change']);
        form.setResult('last', form.typedResult('last', {state: 'ok', rows: [{value: '75'}]}));
        assert.deepEqual([shown(form, 'change'), form.resultState(form.cell('change')), form.remarksOf(last)], ['5', null, []]);
    });

    it('takes the value of the chart in a live question for no edit, whenever it arrives, and sends it with the next save', () => {
        const last = {result: 'last', field: 'value'};
        // The page is told which questions are live, not what they show.
        const make = (live, value = last) => {
            const form = open({questions: {state: 'string', note: 'string'}, types: {results: {last: {value: 'text'}}}, results: {last: {state: 'ok', rows: []}},
                behaviour: {live, calculations: [{item: 'state', value, override: 'allowed', missing: 'keep'}]}});
            enter(form, 'note', 'x');
            form.saved(form.snapshot(), SAVED);
            return form;
        };
        const arrives = (form, value) => form.setResult('last', form.typedResult('last', {state: 'ok', rows: [{value}]}));
        const seen = form => [shown(form, 'state'), form.isDirty, form.patch().set];
        const form = make([{item: 'state'}]);
        arrives(form, '1');
        assert.deepEqual(seen(form), ['1', false, {state: '1'}]);
        enter(form, 'state', '3');
        assert.deepEqual(seen(form), ['3', true, {state: '3'}]);
        enter(form, 'state', '1');
        assert.deepEqual(seen(form), ['1', false, {state: '1'}]);
        form.saved(form.snapshot(), SAVED);
        assert.deepEqual(seen(form), ['1', false, {}]);
        const other = make([]);
        arrives(other, '1');
        assert.deepEqual(seen(other), ['1', true, {state: '1'}], 'any other result that nobody has saved is a change');
        const mixed = make([{item: 'state'}], {first: [{item: 'note'}, last]});
        enter(mixed, 'note', 'y');
        assert.deepEqual([shown(mixed, 'state'), mixed.cell('state').isChanged], ['y', true], 'what is made of an entry is an edit');
        const typed = make([{item: 'state'}]);
        enter(typed, 'state', '3');
        arrives(typed, '1');
        assert.deepEqual(seen(typed), ['1', true, {state: '1'}], 'the clinician has to see that something else took the place of the entry');
    });

    it('treats a question without a place at this site as unavailable, never as unanswered', () => {
        const score = {add: [{item: 'a'}, {item: 'b'}]};
        const data = {questions: {a: {type: 'decimal', required: true}, b: 'decimal', sum: 'decimal', note: 'string'}, groups: {visits: {items: {weight: 'decimal'}}}, values: {b: VALUE('2'), sum: VALUE('5')},
            behaviour: {calculations: [{item: 'sum', value: score}], checks: [{id: 'both', items: ['b'], valid: {answered: {item: 'a'}}, on: ['save'], message: 'm'}],
                dependencies: [{items: ['note'], when: {answered: {item: 'a'}}, effect: 'show', otherwise: 'clear'}]}, unavailable: ['a', 'weight']};
        const form = open(data);
        assert.deepEqual([form.gate(form.cell('a')).enabled, form.gate(form.cell('a')).required, form.gate(form.cell('note')).shown], [false, false, true]);
        assert.deepEqual([{item: 'a'}, score, {countRows: ['visits']}, {item: 'b'}].map(json => form.lack(json)), ['unavailable', 'unavailable', 'unavailable', null]);
        enter(form, 'a', '7');
        assert.deepEqual([form.isDirty, form.addRow('visits')], [false, null], 'nothing can be entered');
        enter(form, 'b', '3');
        assert.deepEqual([shown(form, 'sum'), form.resultState(form.cell('sum'))], ['5', 'stale']);
        assert.deepEqual(kinds(form, ['save', 'complete']), ['stale calculation:sum', 'unchecked unchecked:both']);
        assert.deepEqual(form.patch(), {set: {b: '3'}, rows: {}});
    });

    it('marks an outdated result from the opening on, and asks about it only when it could not be calculated again', () => {
        const last = {result: 'last', field: 'value'};
        const make = state => open({questions: {a: 'decimal', sum: 'decimal', note: 'string'}, values: {a: VALUE('2'), sum: VALUE('5')}, outdated: [{item: 'sum', row: null}], types: {results: {last: {value: 'decimal'}}},
            results: {last: {state, rows: state === 'ok' ? [{value: '1'}] : []}}, behaviour: {calculations: [{item: 'sum', value: {add: [{item: 'a'}, last]}}]}});
        const form = make('failed');
        const states = () => [shown(form, 'sum'), form.resultState(form.cell('sum'))];
        assert.deepEqual(states(), ['5', 'stale']);
        enter(form, 'note', 'x');
        assert.deepEqual([states(), kinds(form, ['save'])], [['5', 'stale'], []]);
        enter(form, 'a', '3');
        assert.deepEqual(kinds(form, ['save']), ['stale calculation:sum']);
        const other = make('ok');
        assert.equal(other.resultState(other.cell('sum')), 'stale');
        enter(other, 'a', '3');
        assert.deepEqual([shown(other, 'sum'), other.resultState(other.cell('sum')), kinds(other, ['save'])], ['4', null, []]);
    });

    it('clears nothing when a condition becomes known again and is false', () => {
        const none = {eq: [{countRows: [{result: 'list'}]}, 0]};
        const form = open({questions: {reason: 'string'}, results: {list: {state: 'failed', rows: []}},
            behaviour: {dependencies: [{items: ['reason'], when: {not: none}, effect: 'show', otherwise: 'clear'}]}});
        enter(form, 'reason', 'FAKE');
        form.setResult('list', form.typedResult('list', {state: 'ok', rows: []}));
        assert.equal(form.gate(form.cell('reason')).shown, false);
        assert.equal(shown(form, 'reason'), 'FAKE', 'the page lists it as a recorded answer that is not shown');
    });

    it('does not know the submission outside checks, as the specification says', () => {
        const form = open({questions: {a: 'string', kind: 'string'}, behaviour: {calculations: [{item: 'kind', value: {if: [{eq: [{submission: true}, 'saveExit']}, 'Final', 'Draft']}}],
            checks: [{id: 'final', items: ['a'], valid: {ne: [{submission: true}, 'saveExit']}, on: ['save'], message: 'm'}]}});
        enter(form, 'a', 'x');
        form.calculate(['kind']);
        assert.equal(shown(form, 'kind'), 'Draft');
        assert.deepEqual(kinds(form, ['save'], {submission: 'saveExit'}), ['check final']);
        assert.deepEqual(form.patch().set, {a: 'x', kind: 'Draft'});
    });
});

describe('answers', () => {
    it('sends nothing for answers that nobody changed, whatever their state', () => {
        const form = open({questions: {a: 'string', b: 'string', c: 'boolean', d: 'date', e: 'decimal'}, values: {a: ['NULL', null], b: ['BLANK', ''], d: ['UNREPRESENTED', '2020-00-00'], e: VALUE('1.50')}});
        assert.equal(form.isDirty, false);
        assert.deepEqual(form.patch(), {set: {}, rows: {}});
        assert.equal(form.cell('d').value, null);
        assert.equal(shown(form, 'e'), '1.50');
    });

    it('takes an edit back to exactly the answer that was opened', () => {
        const form = open({questions: {a: 'string', b: 'string'}, values: {a: ['BLANK', '']}});
        for (const id of ['a', 'b']) {
            enter(form, id, 'x');
            assert.equal(form.isDirty, true);
            enter(form, id, null);
            assert.equal(form.isDirty, false, id);
        }
        assert.equal(form.cell('a').answer.state, 'BLANK');
        assert.equal(form.cell('b').answer.state, 'ABSENT');
    });

    it('sends changes in the form of the save request', () => {
        const form = open({questions: {a: 'string', b: 'boolean', c: 'boolean', d: 'decimal', e: 'string'}, values: {a: VALUE('old'), c: VALUE('true'), e: VALUE('gone')}});
        enter(form, 'a', '');
        enter(form, 'b', 'true');
        enter(form, 'c', 'false');
        enter(form, 'd', '2.0');
        enter(form, 'e', null);
        assert.deepEqual(form.patch().set, {a: '', b: true, c: false, d: '2.0', e: null});
    });

    it('keeps an invalid entry visible, unsent and blocking', () => {
        const form = open({questions: {a: 'decimal'}, values: {a: VALUE('5')}});
        form.edit([[form.cell('a'), model.invalid('5,x', 'number')]]);
        assert.equal(shown(form, 'a'), '5,x');
        assert.equal(form.cell('a').value, null);
        assert.equal(form.isDirty, true);
        assert.deepEqual(form.patch().set, {});
        assert.deepEqual(kinds(form, ['save']), ['invalid a']);
    });

    it('complains about a long text only when it was changed', () => {
        const form = open({questions: {a: {type: 'string', maxLength: 3}}, values: {a: VALUE('legacy')}});
        assert.deepEqual(kinds(form, ['save']), []);
        enter(form, 'a', 'legacies');
        assert.deepEqual(kinds(form, ['save']), ['length a']);
    });

    it('names the question whose new text has a character that cannot be saved, and keeps that text', () => {
        const make = () => open({questions: {a: 'string', b: 'text', c: 'string'}, groups: {g: {items: {n: 'string'}}}, values: {c: VALUE('FAKE \0 old')}});
        for (const text of ['FAKE \0', '\ud83e', 'FAKE \ude7a\ud83e', '\ud83e FAKE', '\u0001', '\u001f', '\u007f', '\ufffe', '\uffff']) {
            const form = make();
            enter(form, 'b', text);
            assert.deepEqual([kinds(form, ['save']), kinds(form, ['print']), form.problems().map(({kind, cells: [{id}]}) => [kind, id])], [['characters b'], ['characters b'], [['characters', 'b']]], JSON.stringify(text));
            // A draft has to bring back what was entered.
            assert.deepEqual(form.patch().set, {b: text});
            enter(form, 'b', null);
            assert.deepEqual(kinds(form, ['save']), []);
        }
        const form = make();
        enter(form, 'b', 'FAKE \t\r\n\u0085\u2028 é e\u0301 \ud83e\ude7a \ue000\ufffd');
        enter(form, 'a', 'FAKE');
        assert.deepEqual(kinds(form, ['save']), [], 'what the record holds already is not asked about');
        enter(form, 'n', '\ud83e', form.addRow('g'));
        assert.deepEqual(kinds(form, ['save']), ['characters n']);
    });

    it('starts a new record with its defaults as untouched answers', () => {
        const form = open({questions: {a: 'string'}, initial: {a: VALUE('from the chart')}, record: {id: null, isNew: true}});
        assert.equal(shown(form, 'a'), 'from the chart');
        assert.equal(form.isDirty, false);
    });

    it('refuses data that it does not know', () => {
        assert.throws(() => open({questions: {a: 'colour'}}), /Unknown question type of a/);
        assert.throws(() => open({questions: {a: 'string'}, values: {a: ['MAYBE', '1']}}), /Unknown answer state of a/);
        assert.throws(() => open({behaviour: {surprise: 1}}), /Unknown behaviour surprise/);
        assert.throws(() => open({questions: {a: 'boolean'}, behaviour: {dependencies: [{items: ['a'], when: true, effect: 'dance'}]}}), /Unknown effect dance/);
        assert.throws(() => open({questions: {a: 'boolean'}, behaviour: {choices: [{members: ['a'], relation: 'odd'}]}}), /Unknown relation odd/);
    });

    it('tells a record of the earlier program from one whose first release nobody could read', () => {
        const first = record => open({record}).record.get('firstRelease');
        assert.deepEqual([first({firstRelease: null}), first({firstRelease: '1.2.0'}), first({})], ['', '1.2.0', null]);
    });

    it('changes nothing in a record that is read only', () => {
        const form = open({questions: {a: 'string'}, record: {isReadOnly: true}});
        enter(form, 'a', 'x');
        assert.equal(form.isDirty, false);
        assert.equal(form.gate(form.cell('a')).locked, true);
    });
});

describe('rules', () => {
    it('evaluates each result once per edit, in dependency order', () => {
        const form = open({questions: {a: 'decimal', b: 'decimal', c: 'decimal', d: 'decimal'}, behaviour: {calculations: [
            {item: 'd', value: {add: [{item: 'b'}, {item: 'c'}]}}, {item: 'c', value: {mul: [{item: 'b'}, 10]}}, {item: 'b', value: {add: [{item: 'a'}, 1]}}]}});
        let writes = 0;
        const cell = form.cell('d');
        const {set} = cell;
        cell.set = next => { writes++; set.call(cell, next); };
        let turns = 0;
        form.subscribe(() => turns++);
        enter(form, 'a', '1');
        assert.equal(shown(form, 'd'), '22');
        assert.deepEqual([writes, turns], [1, 1]);
    });

    it('leaves a stored result alone until something that it is made of gets another value, and then follows it, also back', () => {
        const form = open({questions: {a: 'decimal', b: 'decimal', c: 'decimal'}, values: {a: VALUE('2'), b: VALUE('99')}, behaviour: {calculations: [{item: 'b', value: {mul: [{item: 'a'}, 2]}}]}});
        enter(form, 'c', '1');
        enter(form, 'a', '2.0');
        assert.equal(shown(form, 'b'), '99', 'the same number written in another way');
        enter(form, 'a', '3');
        assert.equal(shown(form, 'b'), '6');
        enter(form, 'a', '2.0');
        assert.equal(shown(form, 'b'), '4', 'the result of the answer beside it, not the recorded one, which was made by another rule');
        assert.deepEqual(form.patch().set, {a: '2.0', b: '4', c: '1'}, 'an exact other notation of the same number is still an edit');
    });

    describe('a result whose answer was typed again as it is recorded', () => {
        const eGfr = (more, values = {creat: VALUE('100'), eGFR: VALUE('52'), stage: VALUE('3')}) => open({questions: {creat: 'decimal', eGFR: 'decimal', stage: 'decimal', other: 'string'}, values,
            behaviour: {calculations: [{item: 'eGFR', value: {sub: [170, {item: 'creat'}]}, missing: 'blank', ...more}, {item: 'stage', value: {if: [{ge: [{item: 'eGFR'}, 60]}, 2, 3]}}]}});

        for (const override of [undefined, 'allowed']) it('is the new result, is sent, and is said to have replaced the recorded one, override ' + override, () => {
            const form = eGfr({override});
            enter(form, 'other', 'x');
            assert.equal(shown(form, 'eGFR'), '52', 'nothing is calculated because the record is open');
            enter(form, 'creat', '101');
            assert.equal(shown(form, 'eGFR'), '69');
            enter(form, 'creat', '100');
            assert.deepEqual([shown(form, 'eGFR'), shown(form, 'stage')], ['70', '2']);
            assert.deepEqual(form.patch().set, {other: 'x', eGFR: '70', stage: '2'});
            assert.equal(form.isDirty, true);
            assert.equal(form.cell('eGFR').replaced, override ? '52' : null, 'nobody can have typed over a locked one');
            form.saved(form.snapshot(), {rowKeys: {}, waiting: {}});
            assert.deepEqual([form.isDirty, form.patch().set, shown(form, 'eGFR')], [false, {}, '70']);
        });

        it('is empty again when the answer was typed and taken away', () => {
            const form = eGfr({}, {eGFR: VALUE('90')});
            enter(form, 'creat', '150');
            assert.equal(shown(form, 'eGFR'), '20');
            enter(form, 'creat', null);
            assert.deepEqual([form.cell('eGFR').answer.state, form.patch().set], ['BLANK', {eGFR: '', stage: '3'}]);
        });

        it('leaves nothing to save when it is the recorded one', () => {
            const form = eGfr({}, {creat: VALUE('100'), eGFR: VALUE('70'), stage: VALUE('2')});
            enter(form, 'creat', '101');
            enter(form, 'creat', '100');
            assert.deepEqual([form.isDirty, form.patch().set], [false, {}]);
        });

        it('stays the new result while a save is on its way, and comes back from a draft that holds nothing else', () => {
            const parse = (cell, text) => model.answer(text);
            const form = eGfr({});
            const sent = form.snapshot();
            enter(form, 'creat', '101');
            enter(form, 'creat', '100');
            form.saved(sent, {rowKeys: {}, waiting: {}});
            enter(form, 'creat', '100.0');
            assert.equal(shown(form, 'eGFR'), '70');
            for (const override of [undefined, 'allowed']) {
                const later = eGfr({override});
                assert.deepEqual(later.restore({set: {eGFR: '70', stage: '2'}, rows: {}}, parse), []);
                assert.deepEqual([shown(later, 'eGFR'), shown(later, 'stage'), later.resultState(later.cell('eGFR'))], ['70', '2', override ? 'replaced' : null]);
                enter(later, 'creat', '110');
                assert.equal(shown(later, 'eGFR'), '60', 'it is a result, not something that somebody typed');
            }
        });

        it('stays the recorded one where it cannot be calculated', () => {
            const form = open({questions: {a: 'decimal', b: 'decimal'}, values: {a: VALUE('1'), b: VALUE('9')}, results: {read: {state: 'failed', message: 'FAKE'}},
                behaviour: {operations: {read: {kind: 'chart'}}, calculations: [{item: 'b', value: {add: [{item: 'a'}, {count: {result: 'read'}}]}}]}});
            enter(form, 'a', '2');
            assert.equal(form.resultState(form.cell('b')), 'stale');
            enter(form, 'a', '1');
            assert.deepEqual([shown(form, 'b'), form.resultState(form.cell('b')), form.patch().set], ['9', null, {}]);
        });

        it('is the recorded one where it is kept without its answers and nobody can type it', () => {
            const kept = override => open({questions: {a: 'decimal', b: 'decimal'}, values: {a: VALUE('1'), b: VALUE('9')}, behaviour: {calculations: [{item: 'b', value: {mul: [{item: 'a'}, 2]}, missing: 'keep', override}]}});
            for (const [form, last] of [[kept(), '9'], [kept('allowed'), '6']]) {
                enter(form, 'a', '3');
                assert.equal(shown(form, 'b'), '6');
                enter(form, 'a', null);
                assert.equal(shown(form, 'b'), last);
            }
        });
    });

    it('clears, blanks or keeps a result without inputs, as declared, and never makes it zero', () => {
        const form = open({questions: {a: 'decimal', b: 'decimal', c: 'string', d: 'decimal'}, values: {a: VALUE('1'), b: VALUE('2'), c: VALUE('2'), d: VALUE('2')}, behaviour: {calculations: [
            {item: 'b', value: {mul: [{item: 'a'}, 2]}}, {item: 'c', value: {text: {mul: [{item: 'a'}, 2]}}, missing: 'blank'}, {item: 'd', value: {mul: [{item: 'a'}, 2]}, missing: 'keep'}]}});
        enter(form, 'a', null);
        assert.deepEqual(form.patch().set, {a: null, b: null, c: ''});
        assert.equal(shown(form, 'd'), '2');
        assert.deepEqual(kinds(form, ['save']), [], 'a missing input is not a failure');
    });

    it('calculates on command only where that is declared', () => {
        const form = open({questions: {a: 'decimal', b: 'decimal'}, behaviour: {calculations: [{item: 'b', value: {mul: [{item: 'a'}, 2]}, mode: 'command'}]}});
        enter(form, 'a', '4');
        assert.equal(shown(form, 'b'), null);
        assert.deepEqual(form.calculate(['b']), {blocked: [], locked: []});
        assert.equal(shown(form, 'b'), '8');
    });

    it('keeps one of several exclusive answers, and does not touch a contradiction in the record', () => {
        const form = open({questions: {a: 'boolean', b: 'boolean', c: 'boolean', d: 'string'}, values: {a: VALUE('true'), b: VALUE('true')}, behaviour: {choices: [{members: ['a', 'b', 'c'], required: true, label: 'x'}]}});
        enter(form, 'd', 'x');
        assert.deepEqual(form.patch().set, {d: 'x'});
        enter(form, 'c', 'true');
        assert.deepEqual(form.patch().set, {a: false, b: false, c: true, d: 'x'});
        enter(form, 'c', null);
        assert.deepEqual(kinds(form, ['complete']), ['choice a']);
        assert.deepEqual(kinds(form, ['save']), []);
    });

    describe('a record with several answers that exclude each other', () => {
        const contradictory = (...yes) => open({questions: {a: 'boolean', b: 'boolean', c: 'boolean', other: 'string'}, values: Object.fromEntries(yes.map(id => [id, VALUE('true')])), behaviour: {choices: [{members: ['a', 'b', 'c']}]}});
        const names = form => form.contradictions().map(cells => cells.map(({id}) => id));

        it('keeps them all, and names them, until the clinician chooses one', () => {
            const form = contradictory('a', 'b', 'c');
            enter(form, 'other', 'x');
            assert.deepEqual([names(form), form.patch().set], [[['a', 'b', 'c']], {other: 'x'}]);
            enter(form, 'b', 'false');
            assert.deepEqual([names(form), form.patch().set], [[['a', 'c']], {other: 'x', b: false}]);
            assert.deepEqual(names(contradictory('a')), []);
        });

        for (const chosen of ['a', 'b']) it('keeps only the one that is chosen, although it was yes before: ' + chosen, () => {
            const form = contradictory('a', 'b');
            const told = [];
            form.subscribe(({cells}) => told.push([...cells].map(({id}) => id).sort()));
            enter(form, chosen, 'true');
            const other = chosen === 'a' ? 'b' : 'a';
            assert.deepEqual([names(form), form.patch().set, form.isDirty], [[], {[other]: false}, true]);
            assert.deepEqual(told, [['a', 'b']], 'both are shown anew, because each stood alone');
            enter(form, other, 'true');
            assert.deepEqual(form.patch().set, {[chosen]: false}, 'and the choice can be changed');
        });

        it('keeps only the one that is chosen in another place of it', () => {
            const form = open({questions: {a: 'boolean', a2: 'boolean', b: 'boolean'}, values: {a: VALUE('true'), a2: VALUE('true'), b: VALUE('true')},
                behaviour: {choices: [{members: ['a', 'a2'], relation: 'mirror'}, {members: ['a', 'b']}]}});
            enter(form, 'a2', 'true');
            assert.deepEqual(form.patch().set, {b: false});
        });

        it('is a matter of each row', () => {
            const form = open({groups: {g: {items: {a: 'boolean', b: 'boolean'}}}, rows: {g: ['1', '2'].map(key => ({key, values: {a: VALUE('true'), b: VALUE('true')}}))}, behaviour: {choices: [{members: ['a', 'b']}]}});
            assert.equal(form.contradictions().length, 2);
            enter(form, 'a', 'true', form.rows('g')[1]);
            assert.deepEqual(form.patch().rows.g, [{key: '1', set: {}}, {key: '2', set: {b: false}}]);
        });
    });

    it('keeps the two places of one answer the same', () => {
        const form = open({questions: {a: 'boolean', b: 'boolean'}, behaviour: {choices: [{members: ['a', 'b'], relation: 'mirror'}]}});
        enter(form, 'b', 'true');
        assert.equal(form.cell('a').value, true);
        enter(form, 'a', null);
        assert.equal(form.isDirty, false);
    });

    it('clears a dependent answer only when the clinician turns the condition off', () => {
        const behaviour = {dependencies: [{items: ['b', 'e'], when: {item: 'a'}, effect: 'enable', otherwise: 'clear'}, {items: ['c'], when: {item: 'a'}, effect: 'show'}]};
        const contradictory = open({questions: {a: 'boolean', b: 'string', c: 'string', d: 'string', e: 'string'}, values: {b: VALUE('kept'), e: VALUE('kept')}, behaviour});
        assert.equal(contradictory.gate(contradictory.cell('b')).enabled, false);
        enter(contradictory, 'd', 'x');
        assert.equal(shown(contradictory, 'b'), 'kept');
        enter(contradictory, 'a', 'true');
        assert.equal(contradictory.gate(contradictory.cell('b')).enabled, true);
        enter(contradictory, 'c', 'also kept');
        enter(contradictory, 'e', 'edited');
        enter(contradictory, 'a', 'false');
        assert.deepEqual(contradictory.patch().set, {a: false, c: 'also kept', d: 'x', e: null}, 'b is as in the record again, with the condition');
        contradictory.saved(contradictory.snapshot(), {rowKeys: {}, waiting: {}});
        enter(contradictory, 'a', 'true');
        contradictory.saved(contradictory.snapshot(), {rowKeys: {}, waiting: {}});
        enter(contradictory, 'a', 'false');
        assert.deepEqual(contradictory.patch().set, {a: false, b: null, e: null}, 'now the record has it under a condition that holds');
        assert.equal(contradictory.gate(contradictory.cell('c')).shown, false);
    });

    describe('when a condition that has cleared answers holds again', () => {
        const clears = (when, ...items) => ({items, when, effect: 'enable', otherwise: 'clear'});
        const start = (dependencies, more = {}) => open({questions: {a: 'boolean', b: 'string', c: 'string', d: 'decimal', e: 'boolean', f: 'boolean'},
            values: {a: VALUE('true'), b: VALUE('FAKE stored'), d: ['UNREPRESENTED', 'x'], f: VALUE('false')}, behaviour: {dependencies, ...more}});

        it('gives back exactly what was there, and counts the opened answers as no edit', () => {
            const form = start([clears({item: 'a'}, 'b', 'c', 'd', 'e')]);
            enter(form, 'c', 'FAKE typed');
            enter(form, 'a', 'false');
            assert.deepEqual(form.patch().set, {a: false, b: null, d: null});
            enter(form, 'a', 'true');
            assert.deepEqual([shown(form, 'b'), shown(form, 'c'), form.cell('d').answer.state, form.cell('d').answer.text], ['FAKE stored', 'FAKE typed', 'UNREPRESENTED', 'x']);
            assert.deepEqual(form.patch().set, {c: 'FAKE typed'});
            assert.equal(form.cell('e').answer.state, 'ABSENT', 'what was not answered is not answered');
        });

        it('leaves alone what was entered in between, also when that was taken away again', () => {
            const form = start([clears({item: 'a'}, 'b', 'c')]);
            enter(form, 'c', 'FAKE typed');
            enter(form, 'a', 'false');
            enter(form, 'b', 'FAKE newer');
            enter(form, 'c', 'FAKE newer');
            enter(form, 'c', null);
            enter(form, 'a', 'true');
            assert.deepEqual([shown(form, 'b'), form.cell('c').answer.text], ['FAKE newer', null]);
        });

        it('waits until every condition that clears the answer holds', () => {
            const form = start([clears({item: 'a'}, 'b'), clears({not: {item: 'e'}}, 'b')]);
            enter(form, 'a', 'false');
            enter(form, 'e', 'true');
            enter(form, 'a', 'true');
            assert.equal(form.cell('b').value, null);
            enter(form, 'e', 'false');
            assert.equal(shown(form, 'b'), 'FAKE stored');
        });

        it('gives nothing back in place of a newer choice', () => {
            const form = start([clears({item: 'a'}, 'e')], {choices: [{members: ['e', 'f'], relation: 'exclusive'}]});
            enter(form, 'e', 'true');
            enter(form, 'a', 'false');
            enter(form, 'f', 'true');
            enter(form, 'a', 'true');
            assert.deepEqual([form.cell('e').value, form.cell('f').value], [null, true]);
        });

        it('still knows it after a save, and then it is something to save', () => {
            const form = start([clears({item: 'a'}, 'b', 'd')]);
            enter(form, 'a', 'false');
            form.saved(form.snapshot(), {rowKeys: {}, waiting: {}});
            assert.equal(form.isDirty, false);
            enter(form, 'a', 'true');
            assert.deepEqual(form.patch().set, {a: true, b: 'FAKE stored'});
            assert.equal(form.cell('d').answer.text, null, 'nobody could save it, so the page does not show it');
        });

        it('gives back only what this window took away, never what a stored version or a draft had cleared', () => {
            const cleared = open({questions: {a: 'boolean', b: 'string'}, values: {a: VALUE('false'), b: ['NULL', null]}, behaviour: {dependencies: [clears({item: 'a'}, 'b')]}});
            enter(cleared, 'a', 'true');
            assert.deepEqual([cleared.cell('b').answer.text, cleared.returned.size], [null, 0]);
            for (const set of [{a: false, b: null}, {b: null, a: false}, {a: false}]) {
                const form = start([clears({item: 'a'}, 'b')]);
                form.restore({set, rows: {}}, (cell, text) => model.answer(text));
                enter(form, 'a', 'true');
                assert.deepEqual([shown(form, 'b'), form.returned.size], [null, 0], JSON.stringify(set));
            }
        });

        it('says which answers came back, until they are changed, taken away again or saved', () => {
            const form = start([clears({item: 'a'}, 'b', 'c', 'd', 'e')]);
            const told = () => [...form.returned].map(({id}) => id);
            for (const [id, text] of [['c', 'FAKE typed'], ['e', 'true'], ['a', 'false']]) enter(form, id, text);
            assert.deepEqual(told(), []);
            enter(form, 'a', 'true');
            assert.deepEqual(told(), ['b', 'c', 'd', 'e']);
            enter(form, 'c', 'FAKE newer');
            assert.deepEqual(told(), ['b', 'd', 'e']);
            enter(form, 'a', 'false');
            assert.deepEqual(told(), []);
            enter(form, 'a', 'true');
            const drawn = [];
            form.subscribe(({cells}) => drawn.push(...[...cells].map(({id}) => id)));
            form.saved(form.snapshot(), SAVED);
            assert.deepEqual([told(), drawn.sort()], [[], ['b', 'c', 'd', 'e']], 'their remarks are drawn again without it');
        });
    });

    describe('the text of an answer that is no value', () => {
        const wrong = {and: [{missing: {item: 'a'}}, {answered: {written: 'a'}}]};
        const start = (stored, more = {}) => open({questions: {a: 'date', b: 'string', c: 'string'}, values: stored && {a: stored, b: VALUE('FAKE recorded')},
            behaviour: {derived: {text: {value: {written: 'a'}}, wrong: {value: wrong}}, ...more}});
        const now = form => [form.derived.get('text'), form.derived.get('wrong')];

        it('is there for a rule as it is stored, and is not an answer that cannot be read', () => {
            const form = start(['UNREPRESENTED', '2020-00-15']);
            assert.deepEqual(now(form), ['2020-00-15', true]);
            assert.deepEqual([form.lack({derived: 'text'}), form.lackOfResult({written: 'a'}), form.lackOfResult({item: 'a'})], [null, null, 'unreadable']);
            assert.deepEqual(now(start(VALUE('2020-01-15'))), ['2020-01-15', false]);
            assert.deepEqual(now(start(null)), [null, false]);
        });

        it('is told to the rules once the box is left, not with every key, and at once when it is an answer or gone', () => {
            const form = start(null);
            const type = text => form.type(form.cell('a'), text === null ? model.NULL : /^\d{4}-\d\d-\d\d$/.test(text) ? model.answer(text) : model.invalid(text, 'FAKE'));
            type('2020-1');
            assert.deepEqual(now(form), [null, false]);
            form.leave(form.cell('a'));
            assert.deepEqual(now(form), ['2020-1', true]);
            type('2020-11-0');
            assert.deepEqual(now(form), ['2020-1', true]);
            type('2020-11-05');
            assert.deepEqual(now(form), ['2020-11-05', false]);
            type(null);
            assert.deepEqual(now(form), [null, false]);
            form.edit([[form.cell('a'), model.invalid('FAKE', 'FAKE')]]);
            assert.deepEqual(now(form), ['FAKE', true], 'a command does not type');
        });

        it('calculates again when only the text changed, and leaves a stored result alone while it is the opened one', () => {
            const form = start(['UNREPRESENTED', '2020-00-15'], {calculations: [{item: 'b', value: {written: 'a'}}]});
            assert.equal(shown(form, 'b'), 'FAKE recorded');
            form.edit([[form.cell('a'), model.invalid('2020-00-16', 'FAKE')]]);
            assert.equal(shown(form, 'b'), '2020-00-16');
            form.edit([[form.cell('a'), form.cell('a').base]]);
            assert.equal(shown(form, 'b'), '2020-00-15');
        });
    });

    it('takes a text of blanks for no answer, and keeps, sends and compares it as it is', () => {
        const form = open({questions: {a: 'boolean', b: 'string', c: {type: 'string', required: true}, old: {type: 'string', required: true}}, values: {old: VALUE(' \n')}, groups: {g: {items: {x: 'string'}}},
            behaviour: {dependencies: [{items: ['b'], when: {item: 'a'}, effect: 'require', on: ['save'], message: 'Say more.'}],
                checks: [{id: 'named', items: ['a', 'b'], valid: {or: [{not: {item: 'a'}}, {answered: {item: 'b'}}]}, on: ['save'], severity: 'confirm', message: 'FAKE without a name'}]}});
        enter(form, 'a', 'true');
        enter(form, 'b', '  ');
        enter(form, 'c', '\t');
        assert.deepEqual(kinds(form, ['save', 'complete']), ['required c', 'required old', 'required b', 'check named']);
        assert.deepEqual(form.patch().set, {a: true, b: '  ', c: '\t'}, 'what is recorded does not change by itself');
        assert.equal(form.isDirty, true);
        const row = form.addRow('g');
        enter(form, 'x', '  ', row);
        assert.equal(row.isEmpty, true);
        enter(form, 'b', ' x ');
        assert.deepEqual([kinds(form, ['save']), form.patch().set.b], [[], ' x ']);
    });

    it('requires answers at the declared events, but not where the question cannot be answered', () => {
        const form = open({questions: {a: 'boolean', b: 'string', c: {type: 'string', required: true}, d: {type: 'string', required: true}}, behaviour: {dependencies: [
            {items: ['b'], when: {item: 'a'}, effect: 'require', on: ['save'], message: 'Say more.'}, {items: ['d'], when: {item: 'a'}, effect: 'show'}]}});
        assert.deepEqual(kinds(form, ['save']), []);
        assert.deepEqual(kinds(form, ['complete']), ['required c']);
        enter(form, 'a', 'true');
        assert.deepEqual(kinds(form, ['save']), ['required b']);
        assert.deepEqual(kinds(form, ['save', 'complete']), ['required c', 'required d', 'required b']);
    });

    it('copies an answer while the condition holds', () => {
        const form = open({questions: {a: 'string', b: 'boolean', c: 'string'}, values: {a: VALUE('one'), c: VALUE('own')}, behaviour: {copies: [{from: 'a', to: 'c', when: {item: 'b'}}]}});
        enter(form, 'a', 'two');
        assert.equal(shown(form, 'c'), 'own');
        enter(form, 'b', 'true');
        assert.equal(shown(form, 'c'), 'two');
        assert.equal(form.gate(form.cell('c')).locked, true);
        enter(form, 'a', null);
        assert.equal(shown(form, 'c'), null);
        enter(form, 'b', 'false');
        assert.equal(form.gate(form.cell('c')).locked, false);
    });

    it('finds failed checks for edited answers only, unless they always apply', () => {
        const check = {valid: {lt: [{item: 'a'}, 10]}, items: ['a'], on: ['save'], message: 'm'};
        const form = open({questions: {a: 'decimal', b: 'string'}, values: {a: VALUE('11')}, behaviour: {checks: [{id: 'edited', ...check}, {id: 'always', ...check, scope: 'always', severity: 'confirm'}]}});
        enter(form, 'b', 'x');
        assert.deepEqual(kinds(form, ['save']), ['check always']);
        enter(form, 'a', '12');
        assert.deepEqual(kinds(form, ['save']), ['check edited', 'check always']);
        enter(form, 'a', null);
        assert.deepEqual(kinds(form, ['save']), [], 'a comparison without a value is neither true nor false');
    });

    it('takes an entry that cannot be read for a wrong one before the next page, where a check looks at its question', () => {
        const range = {valid: {or: [{missing: {item: 'a'}}, {le: [{item: 'a'}, 10]}]}, items: ['a'], message: 'm'};
        const formWith = on => open({questions: {a: 'decimal', b: 'decimal'}, behaviour: {checks: [{id: 'range', ...range, on}, {id: 'all', ...range, valid: {answered: {item: 'b'}}, on: ['nextPage'], severity: 'confirm', scope: 'always'}]}});
        const form = formWith(['nextPage', 'save']);
        const next = ['leavePage', 'nextPage'];
        const mistype = one => one.edit([[one.cell('a'), model.invalid('x', 'no number')]]);
        for (const [entry, found] of [['11', ['check range', 'check all']], ['3', ['check all']]]) {
            enter(form, 'a', entry);
            assert.deepEqual(kinds(form, next), found, entry);
        }
        mistype(form);
        assert.deepEqual(kinds(form, next), ['invalid a', 'check range', 'check all']);
        assert.equal(form.findings(next).find(({id}) => id === 'range').message, 'm');
        assert.deepEqual(kinds(form, ['leavePage']), ['invalid a'], 'the way back is free');
        assert.deepEqual(kinds(form, ['save']), ['invalid a'], 'a save says what is wrong with the entry itself');
        const other = formWith(['save']);
        mistype(other);
        assert.deepEqual(kinds(other, next), ['invalid a', 'check all'], 'the package does not look at it there');
    });

    it('ends a circle of rules with an error, not with an endless loop', () => {
        assert.throws(() => open({questions: {a: 'decimal', b: 'decimal'}, behaviour: {calculations: [{item: 'a', value: {item: 'b'}}, {item: 'b', value: {item: 'a'}}]}}), /Circular calculation/);
    });
});

describe('repeating groups', () => {
    const list = {groups: {g: {items: {name: 'string', count: 'decimal', twice: 'decimal'}}}, questions: {total: 'decimal', other: 'string'},
        rows: {g: [{key: '11', values: {name: VALUE('one'), count: VALUE('1')}}, {key: '12', values: {name: VALUE('two'), count: VALUE('2')}}]},
        behaviour: {calculations: [{item: 'twice', value: {mul: [{item: 'count'}, 2]}}, {item: 'total', value: {sum: {column: 'count'}}}]}};

    it('sends all rows of a changed group and only the changed answers of each', () => {
        const form = open(list);
        assert.deepEqual(form.patch().rows, {});
        enter(form, 'count', '5', form.rows('g')[1]);
        assert.deepEqual(form.patch(), {set: {total: '6'}, rows: {g: [{key: '11', set: {}}, {key: '12', set: {count: '5', twice: '10'}}]}});
    });

    it('adds, moves and removes rows with stable keys', () => {
        const form = open(list);
        const added = form.addRow('g');
        enter(form, 'count', '7', added);
        assert.equal(form.moveRow(added, -1), true);
        assert.equal(form.moveRow(form.rows('g')[0], -1), false);
        form.removeRow(form.rows('g')[0]);
        assert.deepEqual(form.patch().rows.g, [{key: 'new-1', set: {count: '7', twice: '14'}}, {key: '12', set: {}}]);
        assert.equal(shown(form, 'total'), '9');
        form.addRow('g');
        assert.equal(form.addRow('g'), null, 'the group is full');
        const cell = added.cells.get('count');
        form.saved(form.snapshot(), {rowKeys: {g: ['31', '12', '32']}, waiting: {}});
        assert.equal(form.isDirty, false);
        assert.deepEqual(form.rows('g').map(({key}) => key), ['31', '12', '32']);
        assert.equal(form.rows('g')[0].cells.get('count'), cell, 'the row on the page stays the same');
    });

    it('calculates and copies in a new row at once what is made of nothing in it, and leaves the other rows alone', () => {
        const make = more => open({questions: {weight: 'decimal', who: 'string'}, groups: {g: {items: {drug: 'string', dose: 'decimal', age: 'decimal', day: 'date', by: 'string', pressed: 'decimal'}}},
            values: {weight: VALUE('70'), who: VALUE('FAKE name')}, rows: {g: [{key: '1', values: {dose: VALUE('99'), by: VALUE('FAKE other')}}]}, facts: {'patient.age': '40', today: '2026-12-22'}, types: {facts: {'patient.age': 'decimal', today: 'date'}},
            behaviour: {copies: [{from: 'who', to: 'by'}], calculations: [{item: 'dose', value: {mul: [{item: 'weight'}, 2]}}, {item: 'age', value: {fact: 'patient.age'}, override: 'allowed'}, {item: 'day', value: {fact: 'today'}}, {item: 'pressed', mode: 'command', override: 'allowed', value: {add: [1, 1]}}]}, ...more});
        const form = make();
        form.addRow('g');
        const given = {dose: '140', age: '40', day: '2026-12-22', by: 'FAKE name'};
        assert.deepEqual(form.patch(), {set: {}, rows: {g: [{key: '1', set: {}}, {key: 'new-1', set: given}]}});
        const again = make();
        again.restore({rows: {g: [{key: '1', set: {}}, {key: 'new-1', set: {drug: 'FAKE drug', age: '41'}}]}}, (cell, text) => model.answer(text));
        assert.deepEqual(again.patch().rows.g, [{key: '1', set: {}}, {key: 'new-1', set: {...given, drug: 'FAKE drug', age: '41'}}], 'as in the window that the draft is from');
        // What is typed over such a result stays, whatever row is added or moved after it.
        const [, row] = form.rows('g');
        enter(form, 'age', '39', row);
        form.addRow('g');
        form.moveRow(row, -1);
        assert.deepEqual(form.patch().rows.g.map(({key, set}) => [key, set.age]), [['new-1', '39'], ['1', undefined], ['new-2', '40']]);
    });

    it('asks about a result of a new row that needs what could not be read, as the save does', () => {
        const form = open({questions: {weight: 'decimal'}, groups: {g: {items: {drug: 'string', dose: 'decimal'}}}, values: {weight: VALUE('70')}, results: {factor: {state: 'failed', rows: []}},
            behaviour: {calculations: [{item: 'dose', value: {mul: [{item: 'weight'}, {result: 'factor', field: 'value'}]}}]}});
        const row = form.addRow('g');
        assert.deepEqual([form.resultState(row.cells.get('dose')), kinds(form, ['save'])], ['stale', ['stale calculation:dose']]);
    });

    it('clears after a save what a row that was removed while it was under way took its condition from', () => {
        const form = open({questions: {why: 'string', note: 'string'}, groups: {g: {items: {name: 'string'}}}, values: {why: VALUE('FAKE why')},
            behaviour: {dependencies: [{items: ['why'], when: {gt: [{countRows: ['g']}, 0]}, effect: 'show', otherwise: 'clear'}]}});
        const row = form.addRow('g');
        const snapshot = form.snapshot();
        form.removeRow(row);
        assert.equal(shown(form, 'why'), 'FAKE why', 'so far it is history');
        form.saved(snapshot, {rowKeys: {g: ['7']}, waiting: {}});
        assert.deepEqual([shown(form, 'why'), form.patch()], [null, {set: {why: null}, rows: {g: []}}]);
    });

    it('keeps an edit made while a new row was being saved', () => {
        const form = open(list);
        const row = form.addRow('g');
        enter(form, 'name', 'sent', row);
        const snapshot = form.snapshot();
        enter(form, 'name', 'newer', row);
        const later = form.addRow('g');
        assert.equal(later, null);
        form.saved(snapshot, {rowKeys: {g: ['11', '12', '13']}, waiting: {}});
        assert.deepEqual(form.patch(), {set: {}, rows: {g: [{key: '11', set: {}}, {key: '12', set: {}}, {key: '13', set: {name: 'newer'}}]}});
    });
});

describe('answers that a save has set', () => {
    const start = () => open({questions: {number: {type: 'string', readOnly: true}, b: 'string', c: 'string'}, record: {isNew: true, id: null}, behaviour: {
        calculations: [{item: 'number', value: {derived: 'open'}, missing: 'keep'}], derived: {open: {value: {result: 'found', field: 'id'}}, shown: {value: {item: 'number'}}},
        dependencies: [{items: ['c'], when: {answered: {item: 'number'}}, effect: 'show'}]}, results: {found: {state: 'ok', rows: []}}});

    it('are saved answers: rules follow them, and nothing is left to save', () => {
        const form = start();
        enter(form, 'b', 'FAKE');
        const snapshot = form.snapshot();
        enter(form, 'b', 'FAKE later');
        const drawn = [];
        form.subscribe(({cells, gates}) => drawn.push([...cells].map(({id}) => id), [...gates]));
        form.saved(snapshot, {...SAVED, assigned: {number: VALUE('17')}});
        assert.deepEqual([shown(form, 'number'), form.derived.get('shown'), form.gate(form.cell('c')).shown], ['17', '17', true]);
        assert.deepEqual(form.patch().set, {b: 'FAKE later'});
        assert.deepEqual([drawn[0].includes('number'), drawn[1]], [true, ['c']]);
        enter(form, 'b', 'FAKE');
        assert.equal(form.isDirty, false);
        form.saved(form.snapshot(), {...SAVED, assigned: {}});
        assert.equal(shown(form, 'number'), '17');
    });

    it('stop everything when the form does not have them', () => {
        const form = start();
        enter(form, 'b', 'FAKE');
        assert.throws(() => form.saved(form.snapshot(), {...SAVED, assigned: {other: VALUE('17')}}), /Unknown question other/);
        assert.deepEqual(form.patch().set, {b: 'FAKE'});
    });

    it('goes on with what the record holds where that is another answer than the one that was sent', () => {
        const NO = {flag: VALUE('false')};
        const make = more => open({questions: {flag: 'boolean', note: 'string', said: 'string', other: 'string'}, groups: {visits: {items: {done: 'boolean', name: 'string'}}}, record: {isNew: true},
            behaviour: {calculations: [{item: 'said', value: {if: [{missing: {item: 'flag'}}, 'not asked', {text: {concat: ['asked ', {item: 'note'}]}}]}}],
                checks: [{id: 'asked', items: ['flag'], valid: {answered: {item: 'flag'}}, on: ['save'], message: 'm'}, {id: 'touched', items: ['flag'], valid: {eq: [{item: 'flag'}, true]}, on: ['complete'], scope: 'edited', message: 'm'}],
                dependencies: [{items: ['other'], when: {missing: {item: 'flag'}}, effect: 'show', otherwise: 'clear'}]}, ...more});
        const form = make();
        enter(form, 'note', 'a');
        enter(form, 'other', 'FAKE other');
        assert.equal(shown(form, 'said'), 'not asked');
        form.saved(form.snapshot(), {...SAVED, rowKeys: {visits: []}, stored: {values: NO, rows: {}}, untouched: [{item: 'flag', row: null}]});
        assert.deepEqual([shown(form, 'flag'), form.isDirty, form.patch().set], ['false', false, {}]);
        assert.deepEqual([shown(form, 'said'), shown(form, 'other'), form.gate(form.cell('other')).shown], ['not asked', 'FAKE other', false], 'as at an opening: nothing follows from the save itself');
        assert.deepEqual([form.findings(['complete']).map(({id}) => id), form.cell('flag').isChangedHere], [[], false], 'nobody has changed that question');
        enter(form, 'note', 'b');
        assert.equal(shown(form, 'said'), 'asked b', 'the next result is made of what the record holds');
        enter(form, 'flag', 'true');
        enter(form, 'flag', null);
        assert.equal(form.findings(['complete']).length, 1, 'now somebody has');

        const quick = make();
        enter(quick, 'note', 'a');
        const sent = quick.snapshot();
        enter(quick, 'flag', 'true');
        quick.saved(sent, {...SAVED, rowKeys: {visits: []}, stored: {values: NO}, untouched: [{item: 'flag', row: null}]});
        assert.deepEqual([shown(quick, 'flag'), shown(quick, 'said'), quick.patch().set], ['true', 'asked a', {flag: true, said: 'asked a'}], 'what is entered while the save is on its way stays');

        const rows = make({record: {isNew: false}, rows: {visits: [{key: '1', values: {name: VALUE('FAKE one')}}]}});
        enter(rows, 'name', 'FAKE two', rows.addRow('visits'));
        const both = rows.snapshot();
        rows.removeRow(rows.rows('visits')[0]);
        rows.saved(both, {...SAVED, rowKeys: {visits: ['7', '8']}, stored: {values: {}, rows: {visits: [{key: '7', values: {done: VALUE('false')}}, {key: '8', values: {done: VALUE('false')}}]}}});
        assert.deepEqual(rows.rows('visits').map(({key, cells}) => [key, cells.get('done').answer.text, cells.get('done').isChanged]), [['8', 'false', false]]);

        for (const stored of [{values: {name: VALUE('x')}}, {rows: {visits: [{key: '99', values: {name: VALUE('x')}}]}}, {values: {nothing: VALUE('x')}}]) {
            const wrong = make();
            enter(wrong, 'note', 'a');
            assert.throws(() => wrong.saved(wrong.snapshot(), {...SAVED, rowKeys: {visits: []}, stored}), /No place for the stored answer|Unknown question/);
            assert.equal(wrong.isDirty, true, 'nothing is taken as saved');
        }
    });

    it('takes an answer that only the server has set as a change since the opening, as the server does', () => {
        const checks = [{id: 'high', items: ['dose'], valid: {lt: [{item: 'dose'}, 100]}, on: ['print', 'complete'], scope: 'edited', message: 'm'},
            {id: 'said', items: ['flag'], valid: {missing: {item: 'flag'}}, on: ['print', 'complete'], scope: 'edited', message: 'm'}];
        const form = open({questions: {weight: 'decimal', dose: 'decimal', flag: 'boolean'}, groups: {drugs: {items: {name: 'string', each: 'decimal'}}}, values: {weight: VALUE('45'), dose: VALUE('90')},
            rows: {drugs: [{key: '1', values: {each: VALUE('90')}}]}, results: {factor: {state: 'failed', rows: []}}, types: {results: {factor: {value: 'decimal'}}},
            behaviour: {checks: [...checks, {...checks[0], id: 'row-high', items: ['each'], valid: {lt: [{item: 'each'}, 100]}}],
                calculations: ['dose', 'each'].map(item => ({item, value: {mul: [{item: 'weight'}, {result: 'factor', field: 'value'}]}}))}});
        enter(form, 'weight', '60');
        const held = {values: {dose: VALUE('120'), flag: VALUE('false')}, rows: {drugs: [{key: '1', values: {each: VALUE('120')}}]}};
        form.saved(form.snapshot(), {...SAVED, rowKeys: {drugs: ['1']}, stored: held, untouched: [{item: 'flag', row: null}], outdated: []});
        assert.deepEqual([shown(form, 'dose'), form.cell('dose').isChangedHere, form.cell('flag').isChangedHere], ['120', true, false]);
        assert.deepEqual(form.findings(['print']).map(({id}) => id), ['high', 'row-high'], 'the page looks at both, and at no answer that nobody has given');

        const rows = open({groups: {drugs: {items: {name: 'string', fixed: 'boolean'}}}, record: {isNew: true}, behaviour: {checks: [{...checks[1], items: ['fixed'], valid: {missing: {item: 'fixed'}}}]}});
        for (const name of ['FAKE one', 'FAKE two']) enter(rows, 'name', name, rows.addRow('drugs'));
        const lines = ['7', '8'].map(key => ({key, values: {fixed: VALUE('false')}}));
        rows.saved(rows.snapshot(), {...SAVED, rowKeys: {drugs: ['7', '8']}, stored: {values: {}, rows: {drugs: lines}}, untouched: [{item: 'fixed', row: '7'}]});
        assert.deepEqual(rows.rows('drugs').map(({cells}) => cells.get('fixed').isChangedHere), [false, true]);
        assert.throws(() => rows.saved(rows.snapshot(), {...SAVED, rowKeys: {drugs: ['7', '8']}, untouched: [{item: 'fixed', row: '9'}]}), /No place for the untouched answer of fixed/);
    });

    it('does not put an answer that a save has set in the place of one that was entered meanwhile', () => {
        const form = open({questions: {episode: 'string', note: 'string'}});
        enter(form, 'note', 'a');
        const sent = form.snapshot();
        enter(form, 'episode', 'FAKE mine');
        form.saved(sent, {...SAVED, assigned: {episode: VALUE('17')}});
        assert.deepEqual([shown(form, 'episode'), form.patch().set], ['FAKE mine', {episode: 'FAKE mine'}]);
    });
});

describe('row keys after a save', () => {
    const list = {groups: {g: {items: {name: 'string'}}, other: {items: {note: 'string'}}},
        rows: {g: ['a', 'b', 'c'].map((name, index) => ({key: String(index + 1), values: {name: VALUE(name)}})), other: [{key: '1', values: {note: VALUE('n')}}]}};
    const names = form => form.rows('g').map(row => [row.key, shown(form, 'name', row)]);

    it('follow the answer of the server for every row, also when it numbers the rows of the record anew', () => {
        const form = open(list);
        form.moveRow(form.rows('g')[2], -1);
        form.saved(form.snapshot(), {rowKeys: {g: ['1', '2', '3'], other: ['1']}, waiting: {}});
        assert.deepEqual(names(form), [['1', 'a'], ['2', 'c'], ['3', 'b']]);
        enter(form, 'name', 'c2', form.rows('g')[1]);
        assert.deepEqual(form.patch().rows, {g: [{key: '1', set: {}}, {key: '2', set: {name: 'c2'}}, {key: '3', set: {}}]}, 'the edit reaches the row that it was made in');
        form.saved(form.snapshot(), {rowKeys: {g: ['7', '8', '9'], other: ['4']}, waiting: {}});
        enter(form, 'note', 'm', form.rows('other')[0]);
        assert.deepEqual(form.patch().rows, {other: [{key: '4', set: {note: 'm'}}]}, 'rows of a group that was not sent have new keys as well');
        assert.deepEqual(form.rows('g').map(({key}) => key), ['7', '8', '9']);
    });

    it('stop everything when they do not fit the rows', () => {
        for (const rowKeys of [undefined, {}, {g: ['1', '2'], other: ['1']}, {g: ['1', '2', '2'], other: ['1']}, {g: ['1', '2', '3', '4'], other: ['1']}, {g: ['1', '2', '3']}]) {
            const form = open(list);
            enter(form, 'name', 'x', form.rows('g')[0]);
            const before = form.patch();
            assert.throws(() => form.saved(form.snapshot(), {rowKeys, waiting: {}}), /Row keys/, JSON.stringify(rowKeys));
            assert.deepEqual(form.patch(), before, 'nothing was half done');
        }
    });

    it('of a draft that the record does not have leave its rows out instead of emptying them', () => {
        const form = open(list);
        const left = form.restore({set: {}, rows: {g: [{key: '1', set: {}}, {key: '77', set: {name: 'x'}}], other: [{key: 'new-5', set: {note: 'added'}}, {key: '1', set: {}}]}}, (cell, text) => model.answer(text));
        assert.deepEqual(left, ['g']);
        assert.deepEqual(names(form), [['1', 'a'], ['2', 'b'], ['3', 'c']]);
        assert.deepEqual(form.patch().rows, {other: [{key: 'new-1', set: {note: 'added'}}, {key: '1', set: {}}]});
    });
});

describe('suggested answers that a save leaves out', () => {
    const suggested = form => [...form.everyCell()].filter(cell => form.isSuggested(cell)).map(({id}) => id);
    const make = more => open({questions: {a: 'decimal', b: {type: 'string', required: true}, c: 'string', sum: 'decimal', twice: 'decimal', stored: 'decimal'}, values: {stored: VALUE('9')},
        initial: {a: VALUE('2'), b: VALUE('Never'), sum: VALUE('3'), twice: VALUE('6')}, waiting: {a: 'q', b: ''},
        behaviour: {calculations: [{item: 'sum', value: {add: [{item: 'a'}, 1]}}, {item: 'twice', value: {mul: [{item: 'sum'}, 2]}, override: 'allowed'}, {item: 'stored', value: {mul: [{item: 'a'}, 4]}}]}, ...more});

    it('are told apart from recorded answers, with the results made of them', () => {
        const form = make();
        assert.deepEqual(suggested(form), ['a', 'b', 'sum', 'twice'], 'a result that is in the record is not a suggestion');
        assert.equal(form.isDirty, false);
        assert.deepEqual(form.patch().set, {});
    });

    it('are sent when they are confirmed, although nothing is different', () => {
        const form = make();
        form.confirm(form.cell('b'));
        assert.deepEqual([suggested(form), form.isDirty, form.patch().set], [['a', 'sum', 'twice'], true, {b: 'Never'}]);
        form.saved(form.snapshot(), {rowKeys: {}, waiting: {a: 'q'}});
        assert.deepEqual([suggested(form), form.isDirty, form.patch().set], [['a', 'sum', 'twice'], false, {}]);
        form.confirm(form.cell('a'));
        assert.deepEqual([suggested(form), form.patch().set], [[], {a: '2'}], 'the results of a confirmed answer are no suggestions');
    });

    it('are confirmed as well by typing the same answer again', () => {
        const form = make();
        enter(form, 'b', 'N');
        enter(form, 'b', 'Never');
        assert.deepEqual(form.patch().set, {b: 'Never'});
        assert.equal(suggested(form).includes('b'), false);
    });

    it('stay suggestions after a save that left them out, and become answers with the save of their page', () => {
        const form = make();
        form.setPage('p');
        enter(form, 'c', 'x');
        form.saved(form.snapshot(), {rowKeys: {}, waiting: {a: 'q', b: ''}});
        assert.deepEqual([suggested(form), form.isDirty], [['a', 'b', 'sum', 'twice'], false]);
        assert.equal(form.value({stored: 'a'}), null, 'they are not stored');
        form.setPage('q');
        assert.equal(form.hasPageToSave, true, 'saving this page has something to store');
        form.saved(form.snapshot(), {rowKeys: {}, waiting: {b: ''}});
        assert.deepEqual(suggested(form), ['b']);
        assert.equal(model.answer('2').text, form.cell('a').opened.text);
        assert.equal(form.cell('twice').opened.text, '6', 'so were the results made of them');
        assert.equal(form.hasPageToSave, false);
    });

    it('do not count as the answer of a required question until they are confirmed', () => {
        const form = make();
        assert.deepEqual(kinds(form, ['save', 'complete']), ['suggested b']);
        form.confirm(form.cell('b'));
        assert.deepEqual(kinds(form, ['save', 'complete']), []);
    });

    it('stay confirmed in a draft and when they were confirmed during a slow save', () => {
        const form = make();
        form.restore({set: {b: 'Never'}, rows: {}}, (cell, text) => model.answer(text));
        assert.deepEqual(form.patch().set, {b: 'Never'});
        const other = make();
        const snapshot = other.snapshot();
        other.confirm(other.cell('b'));
        other.saved(snapshot, {rowKeys: {}, waiting: {a: 'q', b: ''}});
        assert.deepEqual(other.patch().set, {b: 'Never'});
    });

    it('stop everything when the server does not say what still waits', () => {
        const form = make();
        assert.throws(() => form.saved(form.snapshot(), {rowKeys: {}}), /Suggestions/);
    });
});

describe('saving', () => {
    it('keeps newer edits as changes when a slow answer arrives', () => {
        const form = open({questions: {a: 'string', b: 'string'}, values: {a: VALUE('old')}});
        enter(form, 'a', 'sent');
        const snapshot = form.snapshot();
        enter(form, 'a', 'old');
        enter(form, 'b', 'newer');
        form.saved(snapshot, SAVED);
        assert.deepEqual(form.patch().set, {a: 'old', b: 'newer'}, 'going back to the earlier text is a change of what was saved');
    });

    describe('a draft', () => {
        const parse = (cell, text) => model.answer(text);
        const results = more => open({questions: {a: 'decimal', total: 'decimal', half: 'decimal', later: 'decimal'}, values: {a: VALUE('1'), total: VALUE('2'), half: VALUE('0.5')},
            behaviour: {calculations: [{item: 'total', value: {mul: [{item: 'a'}, 2]}, override: 'allowed'}, {item: 'half', value: {div: [{item: 'a'}, 2]}}, {item: 'later', value: {mul: [{item: 'a'}, 3]}, mode: 'command'}]}, ...more});

        it('keeps a result that the clinician had typed over, and says that it was typed', () => {
            const form = results();
            form.restore({set: {total: '12', a: '5', half: '2.5', later: '15'}, rows: {}}, parse);
            assert.deepEqual(form.patch().set, {a: '5', total: '12', half: '2.5', later: '15'});
            assert.equal(form.resultState(form.cell('total')), 'manual');
            assert.equal(form.resultState(form.cell('half')), null);
            enter(form, 'a', '6');
            assert.deepEqual([shown(form, 'total'), shown(form, 'half')], ['12', '3']);
            form.calculate(['total']);
            assert.deepEqual([shown(form, 'total'), form.resultState(form.cell('total'))], ['12', null]);
        });

        it('does not call a result typed when it is what the answers give', () => {
            const form = results();
            form.restore({set: {a: '5', total: '10'}, rows: {}}, parse);
            assert.equal(form.resultState(form.cell('total')), null);
            enter(form, 'a', '6');
            assert.equal(shown(form, 'total'), '12');
        });

        it('calculates a locked result again instead of taking an old one', () => {
            const form = results();
            form.restore({set: {a: '5', half: '99'}, rows: {}}, parse);
            assert.equal(shown(form, 'half'), '2.5');
        });

        const birds = {groups: {g: {items: {name: 'string'}, max: 9}}, rows: {g: ['a', 'b', 'c'].map((name, index) => ({key: String(index + 1), values: {name: VALUE(name)}}))}};
        const names = form => form.rows('g').map(row => shown(form, 'name', row));

        it('finds its rows by the keys that they had when the window was opened', () => {
            const form = open(birds);
            form.moveRow(form.rows('g')[2], -1);
            enter(form, 'name', 'later', form.addRow('g'));
            form.saved(form.snapshot(), {rowKeys: {g: ['1', '2', '3', '4']}, waiting: {}});
            const draft = {set: {}, rows: {g: [{key: '1', set: {}}, {key: '2', set: {name: 'B'}}, {key: 'new-1', set: {name: 'n'}}, {key: '3', set: {}}]}};
            assert.deepEqual(form.replacedBy(draft, parse).map(({cell, next}) => [cell.answer.text, next.text]), [['b', 'B']]);
            assert.deepEqual(form.restore(draft, parse), []);
            assert.deepEqual(names(form), ['a', 'B', 'n', 'c', 'later'], 'and a row that was added since then stays');
        });

        it('tells which recorded answers it would replace, also those of rows that it removes', () => {
            const form = open({...birds, questions: {x: 'string', y: 'string', z: 'string', w: 'string'}, values: {x: VALUE('1'), y: VALUE('2'), z: VALUE('3')}});
            const draft = {set: {x: '1', y: 'other', z: null, w: 'new', gone: '1'}, rows: {g: [{key: '1', set: {}}, {key: '3', set: {}}]}};
            assert.deepEqual(form.replacedBy(draft, parse).map(({cell, next}) => [cell.id, cell.answer.text, next.text]), [['name', 'b', null], ['y', '2', 'other'], ['z', '3', null]]);
            assert.equal(form.isDirty, false, 'nothing is changed yet');
        });
    });

    it('restores a draft as edits', () => {
        const form = open({questions: {a: 'string', b: 'boolean', c: 'string'}, values: {c: VALUE('x')}, groups: {g: {items: {n: 'string'}}}, rows: {g: [{key: '4', values: {}}]}});
        const parse = (cell, text) => model.answer(text);
        const left = form.restore({set: {a: 'typed', b: true, c: null, gone: 'z'}, rows: {g: [{key: '4', set: {n: 'q'}}, {key: 'new-3', set: {n: 'r'}}]}}, parse);
        assert.deepEqual(left, ['gone']);
        assert.deepEqual(form.patch(), {set: {a: 'typed', b: true, c: null}, rows: {g: [{key: '4', set: {n: 'q'}}, {key: 'new-1', set: {n: 'r'}}]}});
    });
});

describe('results that are made of a stored answer that nobody can read', () => {
    const FOREIGN = ['UNREPRESENTED', '7'];
    const points = item => ({cases: [[{item}, 10], 0]});
    /** Two ticks, their sum as a derived value, a result of it, and a result of that one. */
    const score = (more = {}, rule = {}) => open({questions: {a: 'boolean', b: 'boolean', other: 'string', total: 'decimal', next: 'decimal'}, values: {a: FOREIGN, total: VALUE('59'), next: VALUE('60')},
        behaviour: {derived: {sum: {type: 'decimal', value: {add: [points('a'), points('b')]}}}, ...more,
            calculations: [{item: 'total', value: {derived: 'sum'}, ...rule}, {item: 'next', value: {add: [{item: 'total'}, 1]}}]}});
    const state = (form, id) => [shown(form, id), form.resultState(form.cell(id))];

    it('stay as they are recorded while nothing changes, and are marked and asked about after an edit', () => {
        const form = score();
        enter(form, 'other', 'x');
        assert.deepEqual([state(form, 'total'), kinds(form, ['save'])], [['59', null], []]);
        enter(form, 'b', 'true');
        assert.deepEqual([state(form, 'total'), state(form, 'next')], [['59', 'stale'], ['60', 'stale']], 'never the lower number that leaves the answer out');
        assert.deepEqual(form.findings(['save']).map(({id, severity}) => [id, severity]), [['calculation:total', 'confirm'], ['calculation:next', 'confirm']]);
        assert.deepEqual(form.patch().set, {b: true, other: 'x'});
        assert.deepEqual([form.reasonOf(form.cell('total')), form.reasonOf(form.cell('next'))], ['unreadable', 'unreadable'], 'the words can say why');
    });

    it('are calculated as soon as that question has another answer, also none', () => {
        for (const [text, result] of [['true', '20'], ['false', '10'], [null, '10']]) {
            const form = score();
            enter(form, 'b', 'true');
            enter(form, 'a', text);
            assert.deepEqual([state(form, 'total'), state(form, 'next')], [[result, null], [String(Number(result) + 1), null]], String(text));
        }
        const only = score();
        enter(only, 'a', null);
        assert.deepEqual(state(only, 'total'), ['0', null], 'taking the unreadable answer away is a change of an input');
        only.edit([[only.cell('a'), only.cell('a').base]]);
        assert.deepEqual(state(only, 'total'), ['59', null]);
        assert.equal(only.isDirty, false);
    });

    it('stay when the clinician asks for a calculation, which is named as impossible, and are not cleared for want of a value', () => {
        const form = score({}, {mode: 'command'});
        enter(form, 'b', 'true');
        assert.deepEqual(form.calculate(['total']).blocked.map(({id}) => id), ['total']);
        assert.deepEqual(state(form, 'total'), ['59', 'stale']);
        const sum = open({questions: {a: 'decimal', b: 'decimal', sum: 'decimal'}, values: {a: ['UNREPRESENTED', 'x'], b: VALUE('1'), sum: VALUE('5')}, behaviour: {calculations: [{item: 'sum', value: {add: [{item: 'a'}, {item: 'b'}]}}]}});
        enter(sum, 'b', '2');
        assert.deepEqual(state(sum, 'sum'), ['5', 'stale']);
        enter(sum, 'b', null);
        assert.deepEqual(state(sum, 'sum'), ['5', 'stale'], 'an answer that nobody can read is not the same as no answer');
    });

    it('have a check ask instead of passing or refusing, and a condition leave its question open', () => {
        const form = score({checks: [{id: 'low', items: ['b'], valid: {lt: [{derived: 'sum'}, 30]}, on: ['save'], message: 'm'}, {id: 'hint', items: ['b'], valid: {item: 'a'}, severity: 'warning', on: ['save'], message: 'm'}],
            dependencies: [{items: ['other'], when: {item: 'a'}, effect: 'show', otherwise: 'keep'}, {items: ['next'], when: {gt: [{derived: 'sum'}, 100]}, effect: 'lock'}]});
        enter(form, 'b', 'true');
        assert.deepEqual(form.findings(['save']).filter(({kind}) => kind === 'unchecked').map(({id, severity, reason}) => [id, severity, reason]),
            [['unchecked:low', 'confirm', 'unreadable'], ['unchecked:hint', 'warning', 'unreadable']]);
        assert.deepEqual([form.gate(form.cell('other')).shown, form.isLockedByRule(form.cell('next'))], [true, false]);
        assert.deepEqual([form.lackOfResult({derived: 'sum'}), form.doubtOf({item: 'total'}), form.doubtOf({item: 'b'})], ['unreadable', 'unreadable', null], 'also through a result that waits for it');
    });

    it('are a matter of their own row, and of every row for a total', () => {
        const form = open({questions: {all: 'decimal'}, groups: {g: {items: {x: 'decimal', twice: 'decimal'}}}, values: {all: VALUE('9')},
            rows: {g: [{key: '1', values: {x: ['UNREPRESENTED', 'x'], twice: VALUE('8')}}, {key: '2', values: {x: VALUE('1'), twice: VALUE('2')}}]},
            behaviour: {calculations: [{item: 'twice', value: {mul: [{item: 'x'}, 2]}}, {item: 'all', value: {sum: {column: 'x'}}}]}});
        const [first, second] = form.rows('g');
        enter(form, 'x', '5', second);
        assert.deepEqual([shown(form, 'twice', first), shown(form, 'twice', second), form.resultState(form.cell('twice', second))], ['8', '10', null]);
        assert.deepEqual(state(form, 'all'), ['9', 'stale']);
        enter(form, 'x', '4', first);
        assert.deepEqual([shown(form, 'twice', first), state(form, 'all')], ['8', ['9', null]]);
    });
});

describe('a condition that reads a stored answer that nobody can read', () => {
    const FOREIGN = ['UNREPRESENTED', '7'];
    const A = {item: 'a'};
    const back = form => form.edit([[form.cell('a'), form.cell('a').base]]);
    const start = (behaviour, more = {}) => open({questions: {a: 'boolean', b: 'string', c: 'string', d: 'string', later: {type: 'string', page: 'q'}}, pages: [{id: 'p'}, {id: 'q', when: A}],
        values: {a: FOREIGN, b: VALUE('FAKE b'), c: VALUE('FAKE c')}, behaviour, ...more});

    it('shows and opens its questions and its page, locks nothing, and asks instead of demanding', () => {
        const rule = (effect, ...items) => ({items, when: A, effect});
        for (const when of [A, {not: A}, {derived: 'same'}, {missing: A}]) {
            const form = start({derived: {same: {type: 'boolean', value: A}}, dependencies: [rule('show', 'b'), rule('enable', 'c'), rule('lock', 'b'), rule('require', 'd')].map(entry => ({...entry, when}))},
                {pages: [{id: 'p'}, {id: 'q', when}]});
            const [b, c, d, later] = ['b', 'c', 'd', 'later'].map(id => form.gate(form.cell(id)));
            assert.deepEqual([b.shown, b.locked, c.enabled, d.required, later.shown], [true, false, true, false, true], JSON.stringify(when));
            assert.deepEqual(form.findings(['save']).map(({id, severity, reason}) => [id, severity, reason]), [['required:d', 'confirm', 'unreadable']]);
            assert.equal(form.isDirty, false);
        }
        const known = start({dependencies: [rule('show', 'b'), rule('require', 'd')]});
        enter(known, 'a', 'false');
        assert.deepEqual([known.gate(known.cell('b')).shown, known.isPageOpen('q'), known.findings(['save'])], [false, false, []]);
        enter(known, 'a', 'true');
        assert.deepEqual([known.gate(known.cell('b')).shown, known.isPageOpen('q'), kinds(known, ['save'])], [true, true, ['required d']]);
    });

    it('is known when it reads only the text of that answer', () => {
        const form = start({dependencies: [{items: ['b'], when: {eq: [{written: 'a'}, '8']}, effect: 'show'}, {items: ['c'], when: {eq: [{written: 'a'}, '7']}, effect: 'lock'}]});
        assert.deepEqual([form.gate(form.cell('b')).shown, form.gate(form.cell('c')).locked], [false, true]);
    });

    it('takes an answer away once another answer has ended it, and gives it back', () => {
        for (const effect of ['show', 'enable', 'require']) {
            const form = start({dependencies: [{items: ['b'], when: A, effect, otherwise: 'clear'}]});
            assert.equal(shown(form, 'b'), 'FAKE b');
            enter(form, 'a', 'true');
            assert.deepEqual([shown(form, 'b'), form.patch().set], ['FAKE b', {a: true}]);
            for (const text of ['false', null]) {
                enter(form, 'a', text);
                assert.deepEqual([shown(form, 'b'), form.patch().set], [null, {a: text && false, b: null}], effect);
                back(form);
                assert.deepEqual([shown(form, 'b'), form.isDirty], ['FAKE b', false], effect);
            }
        }
    });

    it('does so after a save as well, which leaves that answer as it is', () => {
        const form = start({dependencies: [{items: ['b'], when: A, effect: 'show', otherwise: 'clear'}]});
        enter(form, 'c', 'FAKE new');
        form.saved(form.snapshot(), SAVED);
        enter(form, 'a', 'false');
        assert.equal(shown(form, 'b'), null);
        const changed = start({derived: {same: {type: 'boolean', value: A}}, dependencies: [{items: ['b'], when: {derived: 'same'}, effect: 'show', otherwise: 'clear'}]}, {values: {b: VALUE('FAKE b')}});
        enter(changed, 'a', 'true');
        changed.saved(changed.snapshot(), {...SAVED, stored: {values: {a: FOREIGN}, rows: {}}});
        enter(changed, 'a', 'false');
        assert.equal(shown(changed, 'b'), null, 'the record holds what nobody can read only since the save');
    });

    it('copies nothing, not even by a later copy, until somebody knows it', () => {
        const form = start({copies: [{from: 'b', to: 'd', when: A}, {from: 'c', to: 'd'}]}, {values: {a: FOREIGN, b: VALUE('FAKE b'), c: VALUE('FAKE c'), d: VALUE('FAKE d')}});
        enter(form, 'b', 'FAKE new b');
        enter(form, 'c', 'FAKE new c');
        assert.deepEqual([shown(form, 'd'), form.gate(form.cell('d')).locked], ['FAKE d', false]);
        enter(form, 'd', 'FAKE typed');
        assert.equal(shown(form, 'd'), 'FAKE typed');
        enter(form, 'a', 'true');
        assert.deepEqual([shown(form, 'd'), form.gate(form.cell('d')).locked], ['FAKE new b', true]);
        enter(form, 'a', 'false');
        assert.equal(shown(form, 'd'), 'FAKE new c');
    });

    it('is a matter of its own row', () => {
        const form = open({groups: {g: {items: {a: 'boolean', b: 'string'}}}, rows: {g: [{key: '1', values: {a: FOREIGN}}, {key: '2', values: {a: VALUE('false')}}]},
            behaviour: {dependencies: [{items: ['b'], when: A, effect: 'show'}]}});
        assert.deepEqual(form.rows('g').map(row => form.gate(form.cell('b', row)).shown), [true, false]);
    });
});

describe('a calculated answer that may be typed over', () => {
    const rate = (more = {}) => open({questions: {input: 'decimal', rate: 'decimal', locked: 'decimal', other: 'string'}, values: {input: VALUE('80'), rate: VALUE('75'), locked: VALUE('81')},
        behaviour: {calculations: [{item: 'rate', value: {sub: [150, {item: 'input'}]}, override: 'allowed'}, {item: 'locked', value: {add: [{item: 'input'}, 1]}}]}, ...more});

    it('is sent whenever something that it is made of changed, also when it reads like the recorded one', () => {
        const form = rate();
        enter(form, 'other', 'x');
        assert.deepEqual(form.patch().set, {other: 'x'});
        enter(form, 'input', '90');
        enter(form, 'rate', '75');
        assert.deepEqual(form.patch().set, {other: 'x', input: '90', rate: '75', locked: '91'}, 'the server would store 60, and the page would go on showing 75');
        enter(form, 'input', '80');
        assert.deepEqual(form.patch().set, {other: 'x', rate: '70'}, 'the locked one is the recorded one again');
    });

    it('is sent when it was cleared, also when nothing was recorded before', () => {
        const form = rate();
        enter(form, 'input', '90');
        enter(form, 'rate', null);
        assert.equal(form.patch().set.rate, null);
        const fresh = rate({values: {}, record: {id: null, isNew: true}});
        enter(fresh, 'input', '90');
        assert.equal(shown(fresh, 'rate'), '60');
        enter(fresh, 'rate', null);
        assert.deepEqual(fresh.patch().set, {input: '90', rate: null, locked: '91'});
    });

    it('is not sent for that reason alone when it waits for a command, because the server does not calculate it either', () => {
        const form = open({questions: {input: 'decimal', rate: 'decimal'}, values: {input: VALUE('80'), rate: VALUE('75')}, behaviour: {calculations: [{item: 'rate', value: {sub: [150, {item: 'input'}]}, override: 'allowed', mode: 'command'}]}});
        enter(form, 'input', '90');
        assert.deepEqual([shown(form, 'rate'), form.patch().set], ['75', {input: '90'}]);
        form.calculate();
        assert.deepEqual(form.patch().set, {input: '90', rate: '60'});
    });

    it('is sent in the row where something changed', () => {
        const form = open({groups: {g: {items: {input: 'decimal', rate: 'decimal'}}}, rows: {g: ['1', '2'].map(key => ({key, values: {input: VALUE('80'), rate: VALUE('75')}}))},
            behaviour: {calculations: [{item: 'rate', value: {sub: [150, {item: 'input'}]}, override: 'allowed'}]}});
        const [, second] = form.rows('g');
        enter(form, 'input', '90', second);
        enter(form, 'rate', '75', second);
        assert.deepEqual(form.patch().rows, {g: [{key: '1', set: {}}, {key: '2', set: {input: '90', rate: '75'}}]});
    });

    it('is not sent while it is an old result, unless the clinician typed or cleared it', () => {
        const make = more => open({questions: {input: 'decimal', rate: 'decimal'}, values: {input: VALUE('80'), rate: VALUE('75')}, results: {factor: {state: 'failed', rows: []}}, types: {results: {factor: {value: 'decimal'}}},
            behaviour: {calculations: [{item: 'rate', value: {mul: [{item: 'input'}, {result: 'factor', field: 'value'}]}, override: 'allowed'}]}, ...more});
        const form = make();
        enter(form, 'input', '90');
        assert.deepEqual([form.patch().set, form.resultState(form.cell('rate'))], [{input: '90'}, 'stale']);
        enter(form, 'rate', '70');
        assert.deepEqual([form.patch().set, form.resultState(form.cell('rate')), kinds(form, ['save'])], [{input: '90', rate: '70'}, null, []]);
        enter(form, 'rate', null);
        assert.deepEqual([form.patch().set, kinds(form, ['save'])], [{input: '90', rate: null}, []], 'taking away what is recorded is a decision');
        const fresh = make({values: {}, initial: {input: VALUE('80')}, record: {id: null, isNew: true}});
        assert.deepEqual(kinds(fresh, ['save']), ['stale calculation:rate']);
        enter(fresh, 'rate', '70');
        assert.deepEqual([fresh.patch().set, kinds(fresh, ['save'])], [{rate: '70'}, []]);
        enter(fresh, 'rate', null);
        assert.deepEqual([fresh.patch().set, kinds(fresh, ['save'])], [{}, ['stale calculation:rate']], 'leaving it empty is none');
    });

    it('tells which typed value a calculated or a recorded one has replaced, until the next save', () => {
        const form = rate();
        const cell = form.cell('rate');
        enter(form, 'input', '90');
        enter(form, 'rate', '72');
        assert.equal(cell.replaced, null);
        enter(form, 'input', '80');
        assert.deepEqual([shown(form, 'rate'), cell.replaced, form.resultState(cell)], ['70', '72', 'replaced']);
        enter(form, 'rate', '71');
        assert.equal(form.resultState(cell), null);
        form.saved(form.snapshot(), SAVED);
        enter(form, 'input', '85');
        assert.deepEqual([shown(form, 'rate'), cell.replaced], ['65', '71'], 'a typed value stays one after a save');
        enter(form, 'input', '86');
        assert.deepEqual([shown(form, 'rate'), cell.replaced], ['64', '71']);
        form.saved(form.snapshot(), SAVED);
        assert.equal(form.resultState(cell), null);
        enter(form, 'rate', '63.0');
        enter(form, 'input', '87');
        assert.equal(form.resultState(cell), null, 'the same number is no replacement');
    });

    it('tells the same of a value that an earlier visit typed, as far as the opened answers show it', () => {
        const form = rate({values: {input: VALUE('80'), rate: VALUE('72'), locked: VALUE('9')}});
        const cell = form.cell('rate');
        enter(form, 'input', '90');
        assert.deepEqual([shown(form, 'rate'), cell.replaced], ['60', '72']);
        assert.equal(form.cell('locked').replaced, null, 'nobody can type there');
        enter(form, 'input', '80');
        assert.deepEqual([shown(form, 'rate'), cell.replaced, form.isDirty], ['70', '72', true], 'and it does not come back by itself');
        enter(form, 'input', '78');
        assert.deepEqual([shown(form, 'rate'), cell.replaced], ['72', null], 'the calculated result is the same');
        enter(form, 'input', '79');
        assert.deepEqual([shown(form, 'rate'), cell.replaced], ['71', '72']);
        const own = rate({values: {input: VALUE('80'), rate: VALUE('70.0')}});
        enter(own, 'input', '90');
        assert.equal(own.cell('rate').replaced, null, 'the recorded result was the calculated one');
    });

    it('comes back from a draft as it was typed', () => {
        const form = rate();
        enter(form, 'input', '90');
        enter(form, 'rate', '75');
        const other = rate();
        other.restore(JSON.parse(JSON.stringify(form.patch())), (cell, text) => model.answer(text));
        assert.deepEqual([shown(other, 'input'), shown(other, 'rate'), other.resultState(other.cell('rate'))], ['90', '75', 'manual']);
    });
});

describe('results that need chart information which is not available', () => {
    const rule = {item: 'risk', value: {mul: [{item: 'a'}, {result: 'factor', field: 'value'}]}};
    const form = (state, more = {}) => open({questions: {a: 'decimal', risk: 'decimal', other: 'string', next: 'decimal'}, values: {a: VALUE('2'), risk: VALUE('20')},
        results: {factor: {state, rows: state === 'ok' ? [{value: '10'}] : []}}, types: {results: {factor: {value: 'decimal'}}},
        behaviour: {calculations: [{...rule, override: more.override}, {item: 'next', value: {add: [{item: 'risk'}, 1]}}]}, ...more});
    const ok = {state: 'ok', rows: []};
    const factor = (opened, value) => ({state: 'ok', rows: opened.typedResult('factor', {...ok, rows: [{value}]}).rows});

    for (const state of ['denied', 'failed']) {
        it(`${state}: keeps the stored result and asks nothing while no input changed`, () => {
            const opened = form(state);
            enter(opened, 'other', 'x');
            enter(opened, 'a', '2.0');
            assert.equal(shown(opened, 'risk'), '20');
            assert.equal(opened.resultState(opened.cell('risk')), null);
            assert.deepEqual(kinds(opened, ['save']), []);
            assert.equal('risk' in opened.patch().set, false);
        });

        it(`${state}: marks the stored result as not recalculated after an input changed, and has the save ask`, () => {
            const opened = form(state);
            enter(opened, 'a', '3');
            assert.equal(shown(opened, 'risk'), '20', 'the earlier result stays visible');
            assert.equal(opened.resultState(opened.cell('risk')), 'stale');
            assert.equal(opened.resultState(opened.cell('next')), 'stale', 'so does everything that is made of it');
            const found = opened.findings(['save']);
            assert.deepEqual(found.map(({id, severity}) => [id, severity]), [['calculation:risk', 'confirm'], ['calculation:next', 'confirm']]);
            assert.equal('risk' in opened.patch().set, false, 'an old result is never sent as a new one');
            enter(opened, 'a', '2');
            assert.equal(opened.resultState(opened.cell('risk')), null, 'the edit was taken back');
        });

        it(`${state}: leaves the result of a new record missing, never zero`, () => {
            const opened = form(state, {values: {}, initial: {a: VALUE('2')}, record: {id: null, isNew: true}});
            assert.equal(shown(opened, 'risk'), null);
            assert.equal(opened.resultState(opened.cell('risk')), 'stale');
            assert.deepEqual(kinds(opened, ['save']), ['stale calculation:risk', 'stale calculation:next']);
            enter(opened, 'a', '4');
            assert.equal(shown(opened, 'risk'), null);
            assert.equal(shown(opened, 'next'), null);
        });
    }

    it('uses the declared empty result when an input is missing: that is not a failure', () => {
        const opened = form('failed');
        enter(opened, 'a', null);
        assert.equal(shown(opened, 'risk'), null);
        assert.equal(opened.resultState(opened.cell('risk')), null);
        assert.deepEqual(kinds(opened, ['save']), []);
        const fresh = form('failed', {values: {}, record: {id: null, isNew: true}});
        assert.equal(fresh.resultState(fresh.cell('risk')), null, 'nothing was entered yet');
    });

    it('does not ask again for a result that was accepted at the last save, until an input changes', () => {
        const opened = form('failed');
        enter(opened, 'a', '3');
        opened.saved(opened.snapshot(), SAVED);
        assert.equal(opened.resultState(opened.cell('risk')), 'stale', 'it is still not the current result');
        assert.deepEqual(kinds(opened, ['save']), []);
        enter(opened, 'a', '4');
        assert.deepEqual(kinds(opened, ['save']), ['stale calculation:risk', 'stale calculation:next']);
    });

    describe('after a save, when the server says which results are outdated', () => {
        const states = opened => ['risk', 'next'].map(id => [shown(opened, id), opened.resultState(opened.cell(id))]);
        const both = [{item: 'risk', row: null}, {item: 'next', row: null}];

        it('keeps the mark of an answer that this release no longer calculates, until there is another answer', () => {
            const later = () => open({questions: {risk: 'decimal', more: 'decimal', sum: 'decimal'}, groups: {g: {items: {dose: 'decimal'}}}, values: {risk: VALUE('20'), more: VALUE('1'), sum: VALUE('21')},
                rows: {g: [{key: '1', values: {dose: VALUE('5')}}]}, outdated: [{item: 'risk', row: null}, {item: 'dose', row: '1'}],
                behaviour: {calculations: [{item: 'sum', value: {add: [{item: 'risk'}, {item: 'more'}]}}]}});
            const opened = later();
            const marks = form => ['risk', 'dose', 'sum'].map(id => form.resultState(form.cell(id, form.rows('g')[0])));
            assert.deepEqual([marks(opened), opened.reasonOf(opened.cell('risk')), kinds(opened, ['save'])], [['stale', 'stale', null], 'unavailable', []]);
            enter(opened, 'more', '2');
            assert.deepEqual([shown(opened, 'sum'), marks(opened)], ['21', ['stale', 'stale', 'stale']], 'nothing is calculated from an old result');
            opened.saved(opened.snapshot(), {...SAVED, rowKeys: {g: ['1']}, outdated: [{item: 'risk', row: null}, {item: 'dose', row: '1'}, {item: 'sum', row: null}]});
            assert.deepEqual([marks(opened), kinds(opened, ['save'])], [['stale', 'stale', 'stale'], []]);
            enter(opened, 'risk', '30');
            enter(opened, 'dose', null, opened.rows('g')[0]);
            assert.deepEqual([shown(opened, 'sum'), marks(opened)], ['32', [null, null, null]]);
        });

        /** What takes the marked answer of a record away, and what brings it back. */
        const ways = {
            'typing another one and the recorded one again': [opened => enter(opened, 'risk', '30'), opened => enter(opened, 'risk', '20')],
            'a condition that ends and holds again': [opened => enter(opened, 'use', 'false'), opened => enter(opened, 'use', 'true')],
        };
        const sum = {item: 'sum', value: {add: [{item: 'risk'}, {item: 'more'}]}};
        const releases = {
            'this release no longer calculates it': {calculations: [sum]},
            'this release calculates it only on command': {calculations: [{item: 'risk', mode: 'command', value: {mul: [{item: 'a'}, 2]}, override: 'allowed'}, sum]},
            'its chart information is still missing': {calculations: [{item: 'risk', value: {mul: [{item: 'a'}, {result: 'factor', field: 'value'}]}, override: 'allowed'}, sum]},
        };
        for (const [why, {calculations}] of Object.entries(releases)) for (const [way, [leave, comeBack]] of Object.entries(ways)) {
            it(`the recorded answer has its mark again after ${way}, when ${why}`, () => {
                const opened = open({questions: {use: 'boolean', a: 'decimal', risk: 'decimal', more: 'decimal', sum: 'decimal'},
                    values: {use: VALUE('true'), a: VALUE('3'), risk: VALUE('20'), more: VALUE('1'), sum: VALUE('21')}, outdated: [{item: 'risk', row: null}],
                    results: {factor: {state: 'failed', rows: []}}, types: {results: {factor: {value: 'decimal'}}},
                    behaviour: {calculations, dependencies: [{items: ['risk'], when: {item: 'use'}, effect: 'enable', otherwise: 'clear'}]}});
                const state = () => ['risk', 'sum'].map(id => [shown(opened, id), opened.resultState(opened.cell(id))]);
                const asIn = (total, mark) => assert.deepEqual([state(), kinds(opened, ['save'])], [[['20', 'stale'], [total, mark]], []]);
                const goAndComeBack = () => {
                    leave(opened);
                    assert.notEqual(opened.resultState(opened.cell('risk')), 'stale', 'the mark is about the recorded answer');
                    comeBack(opened);
                };
                goAndComeBack();
                asIn('21', null);
                assert.deepEqual(opened.patch().set, {});
                enter(opened, 'more', '2');
                assert.deepEqual([state(), opened.patch().set, kinds(opened, ['save'])], [[['20', 'stale'], ['21', 'stale']], {more: '2'}, ['stale calculation:sum']], 'nothing is calculated from it');

                opened.saved(opened.snapshot(), {...SAVED, outdated: [{item: 'risk', row: null}, {item: 'sum', row: null}]});
                asIn('21', 'stale');
                goAndComeBack();
                asIn('21', 'stale');

                leave(opened);
                const snapshot = opened.snapshot();
                comeBack(opened);
                opened.saved(snapshot, {...SAVED, outdated: []});
                assert.deepEqual([shown(opened, 'risk'), opened.resultState(opened.cell('risk'))], ['20', null], 'the record has another answer now');
            });
        }

        it('a result that was asked for is a current one, also when it is the recorded one again', () => {
            for (const typed of [[], ['28']]) {
                const opened = open({questions: {a: 'decimal', risk: 'decimal', more: 'decimal', sum: 'decimal'}, values: {a: VALUE('10'), risk: VALUE('20'), more: VALUE('1'), sum: VALUE('21')},
                    outdated: [{item: 'risk', row: null}], behaviour: {calculations: [{item: 'risk', mode: 'command', value: {mul: [{item: 'a'}, 2]}, override: 'allowed'}, sum]}});
                typed.forEach(text => enter(opened, 'risk', text));
                opened.calculate(['risk']);
                enter(opened, 'more', '2');
                assert.deepEqual(['risk', 'sum'].map(id => [shown(opened, id), opened.resultState(opened.cell(id))]), [['20', null], ['22', null]]);
            }
        });

        it('marks what it names, and nothing else', () => {
            for (const [outdated, stored, expected] of [[both, {}, [['20', 'stale'], ['21', 'stale']]], [[], {risk: VALUE('30')}, [['30', null], ['21', null]]], [[], {risk: VALUE('30'), next: VALUE('31')}, [['30', null], ['31', null]]]]) {
                const opened = form('failed', {values: {a: VALUE('2'), risk: VALUE('20'), next: VALUE('21')}});
                enter(opened, 'a', '3');
                assert.deepEqual(states(opened), [['20', 'stale'], ['21', 'stale']]);
                opened.saved(opened.snapshot(), {...SAVED, stored: {values: stored}, outdated});
                assert.deepEqual([states(opened), kinds(opened, ['save']), opened.isDirty], [expected, [], false]);
            }
        });

        it('says nothing with it about an answer that was changed since the save began', () => {
            const opened = form('failed', {override: 'allowed'});
            enter(opened, 'a', '3');
            const snapshot = opened.snapshot();
            enter(opened, 'a', '4');
            opened.saved(snapshot, {...SAVED, stored: {values: {risk: VALUE('30'), next: VALUE('31')}}, outdated: []});
            assert.deepEqual([states(opened), kinds(opened, ['save'])], [[['30', 'stale'], ['31', 'stale']], ['stale calculation:risk', 'stale calculation:next']]);
        });

        it('marks one that the page had no reason to doubt', () => {
            // The answer behind it was a suggestion of its page. It has become an answer with this save, and nobody has changed it.
            const opened = form('failed', {values: {risk: VALUE('20'), next: VALUE('21')}, initial: {a: VALUE('2')}, waiting: {a: 'p'}});
            assert.deepEqual([states(opened), kinds(opened, ['save'])], [[['20', null], ['21', null]], []]);
            const told = [];
            opened.subscribe(({cells}) => told.push(...[...cells].map(({id}) => id)));
            opened.saved(opened.snapshot(), {...SAVED, stored: {values: {}}, outdated: both});
            assert.deepEqual([states(opened), kinds(opened, ['save']), opened.isDirty], [[['20', 'stale'], ['21', 'stale']], [], false], 'it was accepted with the save');
            assert.deepEqual(['risk', 'next'].filter(id => !told.includes(id)), [], 'the page draws both again');
            enter(opened, 'other', 'FAKE');
            assert.deepEqual(kinds(opened, ['save']), []);
            enter(opened, 'a', '3');
            assert.deepEqual([states(opened), kinds(opened, ['save'])], [[['20', 'stale'], ['21', 'stale']], ['stale calculation:risk', 'stale calculation:next']]);
        });

        it('lets nothing be calculated from one that it has marked', () => {
            const locked = open({questions: {a: 'decimal', risk: 'decimal', more: 'decimal', sum: 'decimal'}, values: {risk: VALUE('20'), more: VALUE('1'), sum: VALUE('21')}, initial: {a: VALUE('2')}, waiting: {a: 'p'},
                results: {factor: {state: 'failed', rows: []}}, types: {results: {factor: {value: 'decimal'}}},
                behaviour: {calculations: [rule, {item: 'sum', value: {add: [{item: 'risk'}, {item: 'more'}]}}]}});
            locked.saved(locked.snapshot(), {...SAVED, outdated: [{item: 'risk', row: null}]});
            enter(locked, 'more', '5');
            assert.deepEqual([shown(locked, 'sum'), locked.resultState(locked.cell('sum')), 'sum' in locked.patch().set], ['21', 'stale', false]);
        });

        it('leaves a result that the page has calculated again since the save began', () => {
            const opened = form('failed', {values: {risk: VALUE('20'), next: VALUE('21')}, initial: {a: VALUE('2')}, waiting: {a: 'p'}});
            const snapshot = opened.snapshot();
            enter(opened, 'a', '3');
            opened.setResult('factor', factor(opened, '10'), true);
            opened.saved(snapshot, {...SAVED, outdated: both});
            assert.deepEqual([states(opened), kinds(opened, ['save'])], [[['30', null], ['31', null]], []]);
            const asked = form('failed', {values: {risk: VALUE('20'), next: VALUE('21')}, initial: {a: VALUE('2')}, waiting: {a: 'p'}});
            const sent = asked.snapshot();
            enter(asked, 'a', '3');
            asked.saved(sent, {...SAVED, outdated: both});
            assert.deepEqual([states(asked), kinds(asked, ['save'])], [[['20', 'stale'], ['21', 'stale']], ['stale calculation:risk', 'stale calculation:next']], 'nobody has accepted it with the new answer');
        });

        it('stops everything when it names a place that the form does not have', () => {
            for (const outdated of [[{item: 'nothing', row: null}], [{item: 'risk', row: '7'}]]) {
                const opened = form('failed');
                enter(opened, 'a', '3');
                assert.throws(() => opened.saved(opened.snapshot(), {...SAVED, outdated}), /Unknown question nothing|No place for the outdated result of risk/);
                assert.equal(opened.isDirty, true, 'nothing is taken as saved');
            }
        });

        it('marks the row that it names by its new key', () => {
            const rows = open({groups: {g: {items: {n: 'decimal', dose: 'decimal'}}}, results: {factor: {state: 'failed', rows: []}}, types: {results: {factor: {value: 'decimal'}}},
                behaviour: {calculations: [{item: 'dose', value: {mul: [{item: 'n'}, {result: 'factor', field: 'value'}]}}]},
                rows: {g: ['1', '2'].map(key => ({key, values: {n: VALUE(key), dose: VALUE('5')}}))}});
            rows.saved(rows.snapshot(), {...SAVED, rowKeys: {g: ['7', '8']}, outdated: [{item: 'dose', row: '8'}]});
            assert.deepEqual([rows.rows('g').map(row => rows.resultState(row.cells.get('dose'))), kinds(rows, ['save'])], [[null, 'stale'], []]);
        });

        it('finds the row by its new key', () => {
            const rows = open({groups: {g: {items: {n: 'decimal', dose: 'decimal'}}}, results: {factor: {state: 'failed', rows: []}}, types: {results: {factor: {value: 'decimal'}}},
                behaviour: {calculations: [{item: 'dose', value: {mul: [{item: 'n'}, {result: 'factor', field: 'value'}]}}]}});
            for (const text of ['1', '2']) enter(rows, 'n', text, rows.addRow('g'));
            assert.deepEqual(kinds(rows, ['save']), ['stale calculation:dose', 'stale calculation:dose']);
            rows.saved(rows.snapshot(), {rowKeys: {g: ['7', '8']}, waiting: {}, stored: {values: {}, rows: {g: [{key: '7', values: {dose: VALUE('5')}}]}}, outdated: [{item: 'dose', row: '8'}]});
            assert.deepEqual(rows.rows('g').map(row => [shown(rows, 'dose', row) ?? null, rows.resultState(row.cells.get('dose'))]), [['5', null], [null, 'stale']]);
        });
    });

    it('calculates as soon as a retry succeeds', () => {
        const opened = form('failed');
        enter(opened, 'a', '3');
        opened.setResult('factor', factor(opened, '10'));
        assert.deepEqual([shown(opened, 'risk'), shown(opened, 'next')], ['30', '31']);
        assert.equal(opened.resultState(opened.cell('risk')), null);
        assert.deepEqual(kinds(opened, ['save']), []);
    });

    it('does not replace the stored result after a retry when no input changed', () => {
        const opened = form('failed');
        opened.setResult('factor', factor(opened, '50'), false);
        assert.equal(shown(opened, 'risk'), '20');
        assert.equal(opened.isDirty, false);
    });

    it('goes back to the stored result when the question of the opening is answered after another one', () => {
        for (const override of [undefined, 'allowed']) {
            const opened = form('failed', {override});
            const state = () => [shown(opened, 'risk'), opened.resultState(opened.cell('risk')), shown(opened, 'next'), kinds(opened, ['save'])];
            opened.setResult('factor', {state: 'failed', rows: [], message: null}, true);
            assert.deepEqual(state(), ['20', 'stale', null, ['stale calculation:risk', 'stale calculation:next']], 'another question that failed');
            opened.setResult('factor', factor(opened, '7'), true);
            assert.deepEqual(state(), ['14', null, '15', []]);
            opened.setResult('factor', factor(opened, '50'), false);
            assert.deepEqual([state(), opened.isDirty, opened.patch().set], [['20', null, null, []], false, {}]);
        }
    });

    it('keeps what was read while a save was under way, and the results of it', () => {
        const opened = form('ok');
        enter(opened, 'other', 'x');
        const snapshot = opened.snapshot();
        opened.setResult('factor', factor(opened, '7'));
        opened.saved(snapshot, SAVED);
        assert.deepEqual([shown(opened, 'risk'), shown(opened, 'next'), opened.isDirty], ['14', '15', true]);
        opened.saved(opened.snapshot(), SAVED);
        enter(opened, 'other', 'y');
        assert.deepEqual([shown(opened, 'risk'), opened.patch().set], ['14', {other: 'y'}]);
    });

    it('keeps a manual value when a later retry succeeds, until a recalculation is asked for', () => {
        const opened = form('failed', {override: 'allowed'});
        const risk = opened.cell('risk');
        enter(opened, 'a', '3');
        enter(opened, 'risk', '28');
        assert.equal(opened.resultState(risk), null, 'a typed value is not an old result');
        assert.deepEqual(kinds(opened, ['save']), []);
        assert.equal(shown(opened, 'next'), '29');
        opened.setResult('factor', factor(opened, '10'));
        assert.equal(shown(opened, 'risk'), '28');
        assert.equal(opened.resultState(risk), 'manual');
        enter(opened, 'a', '4');
        assert.equal(shown(opened, 'risk'), '28', 'also after another input changed');
        assert.equal(opened.patch().set.risk, '28');
        opened.saved(opened.snapshot(), SAVED);
        assert.equal(shown(opened, 'risk'), '28', 'also after a save');
        assert.deepEqual(opened.calculate(['risk']), {blocked: [], locked: []});
        assert.equal(shown(opened, 'risk'), '40');
        assert.equal(opened.resultState(risk), null);
        enter(opened, 'a', '5');
        assert.equal(shown(opened, 'risk'), '50', 'and from then on it is calculated again');
    });

    it('reports a recalculation that is still impossible and keeps the value', () => {
        const opened = form('denied', {override: 'allowed'});
        enter(opened, 'a', '3');
        enter(opened, 'risk', '28');
        assert.deepEqual(opened.calculate(['risk']).blocked.map(({id}) => id), ['risk']);
        assert.equal(shown(opened, 'risk'), '28');
        assert.equal(opened.resultState(opened.cell('risk')), 'stale');
    });

    it('treats a derived value that needs the information in the same way', () => {
        const opened = open({questions: {a: 'decimal', risk: 'decimal'}, values: {a: VALUE('2'), risk: VALUE('20')}, results: {factor: {state: 'failed', rows: []}},
            behaviour: {derived: {f: {value: {result: 'factor', field: 'value'}, type: 'decimal'}}, calculations: [{item: 'risk', value: {mul: [{item: 'a'}, {derived: 'f'}]}}]}});
        enter(opened, 'a', '3');
        assert.equal(opened.resultState(opened.cell('risk')), 'stale');
    });

    it('tells of every expression whether something that it needs is missing, so that nothing is shown as none', () => {
        const count = {countRows: {result: 'factor'}};
        const make = state => open({questions: {a: 'decimal', risk: 'decimal'}, values: {a: VALUE('2'), risk: VALUE('20')}, results: {factor: {state, rows: []}},
            behaviour: {derived: {none: {value: {eq: [count, 0]}, type: 'boolean'}, calm: {value: {not: {derived: 'none'}}, type: 'boolean'}, plain: {value: {gt: [{item: 'a'}, 1]}, type: 'boolean'}},
                calculations: [{item: 'risk', value: {mul: [{item: 'a'}, count]}}]}});
        const needs = [{result: 'factor'}, count, {eq: [count, 0]}, {derived: 'none'}, {not: {derived: 'calm'}}];
        for (const state of ['denied', 'failed']) {
            const opened = make(state);
            assert.equal(opened.value({derived: 'none'}), true, 'this is why the value alone must not be shown');
            for (const json of needs) {
                assert.equal(opened.lack(json), 'unavailable', JSON.stringify(json));
                assert.equal(opened.holds(json), false, 'a condition does not hold when nobody knows');
            }
            for (const json of [undefined, 'text', true, {item: 'a'}, {derived: 'plain'}, {item: 'risk'}]) assert.equal(opened.lack(json), null, JSON.stringify(json));
            assert.equal(opened.holds(undefined), true);
            enter(opened, 'a', '3');
            assert.equal(opened.lack({item: 'risk'}), 'stale', 'an earlier result is not a current one');
        }
        for (const json of needs) assert.equal(make('ok').lack(json), null, 'an empty answer of a read that worked is an answer');
    });
});

describe('the points of a plot', () => {
    const {questions, cases, ...shared} = JSON.parse(readFileSync(path.join(__dirname, '../src/test/resources/native-forms/plots.json'), 'utf8'));
    const texts = values => Object.fromEntries(Object.entries(values).map(([id, text]) => [id, text.startsWith('raw:') ? ['UNREPRESENTED', text.slice(4)] : VALUE(text)]));

    function pointsOf(form, x, y, series, outside) {
        const view = {model: form, wording: message => messages.wording(message, json => messages.show(form.value(json))), textAt: (json, place) => messages.show(form.value(json, place))};
        return plot.pointsOf(view, {title: 'FAKE', x, y, series, outside}, {});
    }

    for (const {name, x = shared.x, y = shared.y, series, outside, answers, results = {}, facts = {}, derived, places, notDrawn, words} of cases) it('are the ones of the paper: ' + name, () => {
        const single = Object.entries(questions).filter(([, {group}]) => !group);
        const items = Object.fromEntries(Object.entries(questions).filter(([, {group}]) => group).map(([id, {type, text}]) => [id, {type, text}]));
        const {visits = [], ...values} = answers;
        const form = open({questions: Object.fromEntries(single), groups: {visits: {items, max: 9}}, values: texts(values), rows: {visits: visits.map((row, index) => ({key: String(index), values: texts(row)}))},
            results: Object.fromEntries(Object.entries(results).map(([id, rows]) => [id, {state: 'ok', rows}])), behaviour: {derived}, facts, types: {facts: Object.fromEntries(Object.keys(facts).map(fact => [fact, 'date']))}});
        const points = pointsOf(form, x, y, series, outside);
        const round = place => place && place.map(value => Math.round(value * 1000) / 1000);
        assert.deepEqual(series.map((_, index) => points.filter(point => point.series === index).map(({at}) => round(at))), places);
        const named = points.filter(point => !point.at && point.words !== null).map(point => point.words);
        assert.equal(named.length, notDrawn);
        if (words) assert.deepEqual(named, words.map(both => both.map(text => text === null ? 'Not answered' : text === '?' ? 'not usable here' : text).join(', ')));
    });

    it('that cannot be drawn are named with what is recorded', () => {
        const form = open({questions: {day: 'string', weight: 'string'}, controls: {weight: {number: {accept: 'text'}}}, values: {weight: VALUE('unknown')}});
        const given = (x, y) => pointsOf(form, {min: 0, max: 10, from: 0, to: 100, label: 'Age'}, {min: 0, max: 10, from: 0, to: 100}, [{label: 'FAKE', points: [{x, y}]}]).map(({at, words}) => [at, words]);
        assert.deepEqual(given(3, {item: 'weight'}), [[null, 'FAKE: Age 3, unknown']]);
        assert.deepEqual(given({item: 'weight'}, 4), [[null, 'FAKE: Age unknown, 4']]);
        assert.deepEqual(given({item: 'day'}, 4), [[null, 'FAKE: Age Not answered, 4']]);
        assert.deepEqual(given(3, {item: 'day'}), [[null, null]], 'without any answer there is nothing to name');
    });

    it('that a text of another form or of the chart cannot place are named with this text', () => {
        const read = field => ({number: {result: 'list', field}});
        const form = open({questions: {day: 'string', note: 'string'}, values: {note: VALUE('FAKE')}, results: {list: {state: 'ok', rows: [{weight: '12 lb', more: '2'}]}}, behaviour: {derived: {read: {value: read('weight')}}}});
        const given = (x, y) => pointsOf(form, {min: 0, max: 10, from: 0, to: 100, label: 'Age'}, {min: 0, max: 10, from: 0, to: 100}, [{points: [{x, y}]}]).map(({at, words}) => [at, words]);
        assert.deepEqual(given(3, read('weight')), [[null, 'Age 3, 12 lb']]);
        assert.deepEqual(given(read('weight'), 4), [[null, 'Age 12 lb, 4']]);
        assert.deepEqual(given(read('none'), 4), [[null, 'Age Not answered, 4']]);
        assert.deepEqual(given(3, {add: [read('weight'), read('more')]}), [[null, 'Age 3, not usable here']]);
        assert.deepEqual(given({derived: 'read'}, 4), [[null, 'Age not usable here, 4']]);
        assert.deepEqual(given(3, {number: {first: [{result: 'list', field: 'none'}, {result: 'list', field: 'weight'}]}}), [[null, 'Age 3, 12 lb']]);
        assert.deepEqual(given(3, {number: {first: [{item: 'day'}, {result: 'list', field: 'weight'}]}}), [[null, 'Age 3, 12 lb']], 'an empty answer in front of it');
        assert.deepEqual(given(3, {number: {first: [{item: 'day'}, {result: 'list', field: 'none'}]}}), [[null, null]]);
        assert.deepEqual(given(3, {number: {concat: [{item: 'note'}, {result: 'list', field: 'weight'}]}}), [[null, 'Age 3, not usable here']], 'neither of the two is the value');
        const choice = (chosen, other) => ({number: {if: [{answered: [{item: 'note'}]}, chosen, other]}});
        assert.deepEqual(given(3, choice({result: 'list', field: 'weight'}, {result: 'list', field: 'none'})), [[null, 'Age 3, 12 lb']]);
        assert.deepEqual(given(3, choice({result: 'list', field: 'weight'}, {result: 'list', field: 'more'})), [[null, 'Age 3, 12 lb']], 'the condition did not choose the other one');
        assert.deepEqual(given(3, read('none')), [[null, null]]);
    });

    it('have no place where the definition gives none', () => {
        const day = {type: 'date', min: '2026-01-01', max: '2026-04-11', from: 100, to: 300};
        assert.equal(plot.position({min: undefined, max: 10, from: 0, to: 100}, 5), null);
        assert.equal(plot.position({min: 10, max: 0, from: 0, to: 100}, 4), 60);
        const form = open({questions: {day: 'date', other: 'date'}, values: {day: VALUE('2026-03-02'), other: VALUE('2026-01-01')}});
        const series = [{points: [{x: {item: 'day'}, y: 25}, {x: {item: 'other'}, y: 25}]}];
        const corner = [['2026-02-01', 0], ['2026-04-01', 0], ['2026-04-01', 50], ['2026-02-01', 50]];
        assert.deepEqual(pointsOf(form, day, shared.y, series, [{area: corner}]).map(({at}) => at), [null, [100, 300]], 'an area of a date axis has days for corners');
        assert.deepEqual(pointsOf(form, shared.x, shared.y, series).map(({at}) => at), [null, null], 'a day has no place among numbers');
    });
});

describe('the clock of the clinic', () => {
    const HOUR = 60 * 60 * 1000;
    const real = Date.now;
    afterEach(() => { Date.now = real; });
    /** A form opened on 21 December at 23:30 in Toronto, looked at after some hours. The clock of the computer says something else. */
    const after = (hours, clinic) => {
        let clock = Date.UTC(2031, 0, 5, 3);
        Date.now = () => clock;
        const form = open({questions: {day: 'date', passed: {type: 'decimal', readOnly: true}}, record: {isNew: true}, facts: {today: '2026-12-21'}, types: {facts: {today: 'date'}},
            clinic: {today: '2026-12-21', now: '2026-12-22T04:30:00Z', ...clinic},
            behaviour: {calculations: [{item: 'passed', value: {days: [{item: 'day'}, {fact: 'today'}]}}],
                checks: [{id: 'notLater', on: ['save'], severity: 'error', valid: {le: [{item: 'day'}, {fact: 'today'}]}, items: ['day'], message: 'Not later than today.'}]}});
        clock += hours * HOUR;
        return form;
    };

    it('is that of the server at the opening and what has passed since, in the time zone of the clinic', () => {
        assert.deepEqual([0, 0.4, 0.5, 24, 24.5, 24 * 11].map(hours => after(hours).today), ['2026-12-21', '2026-12-21', '2026-12-22', '2026-12-22', '2026-12-23', '2027-01-01']);
        assert.equal(after(0, {timeZone: 'America/Regina'}).moment['now.time'], '22:30');
        assert.equal(after(1).moment['now.time'], '00:30');
    });

    it('never goes back to a day before the opening', () => {
        assert.equal(after(-100).today, '2026-12-21');
        assert.equal(after(0, {now: '2026-12-21T04:59:59Z'}).today, '2026-12-21');
    });

    it('stands still where the page does not know the time of the server, and is refused at the opening when nobody can read it', () => {
        const form = after(48, {now: undefined});
        assert.equal(form.today, '2026-12-21');
        assert.equal(form.value({eq: [{fact: 'today'}, {date: [2026, 12, 21]}]}, {moment: form.moment}), true);
        assert.throws(() => after(0, {now: 'soon'}), /Unknown time soon/);
    });

    it('moves for a check, and not for a calculation', () => {
        const look = hours => {
            const form = after(hours);
            enter(form, 'day', '2026-12-22');
            return [kinds(form, ['save']), shown(form, 'passed')];
        };
        const [, passed] = look(0);
        assert.match(passed, /^-?1$/);
        assert.deepEqual([look(0), look(1)], [[['check notLater'], passed], [[], passed]]);
    });
});

describe('keysOf and row-typed derived reactivity', () => {
    it('expands derived chains, repeating group items, and written keys as requested', () => {
        const form = open({
            questions: {note: 'string'},
            groups: {visits: {items: {weight: 'decimal', date: 'date'}}},
            behaviour: {
                derived: {
                    baseRows: {value: {rows: 'visits'}},
                    filteredRows: {value: {where: [{derived: 'baseRows'}, {gt: [{item: 'weight'}, 0]}]}}
                }
            }
        });
        assert.deepEqual([...form.keysOf([{derived: 'filteredRows'}], {includeGroupCells: true})].sort(),
            ['derived:baseRows', 'derived:filteredRows', 'group:visits', 'item:date', 'item:weight']);
        assert.deepEqual([...form.keysOf([{derived: 'filteredRows'}, {item: 'note'}], {includeGroupCells: true, includeWritten: true})].sort(),
            ['derived:baseRows', 'derived:filteredRows', 'group:visits', 'item:date', 'item:note', 'item:weight', 'written:date', 'written:note', 'written:weight']);
    });

    it('recomputes row-typed derived values when any cell in their repeating group changes', () => {
        const form = open({
            groups: {visits: {items: {weight: 'decimal', label: 'string'}}},
            rows: {visits: [{key: '1', values: {weight: VALUE('10'), label: VALUE('old')}}]},
            behaviour: {derived: {allVisits: {value: {rows: 'visits'}}}}
        });
        const keysSeen = [];
        form.subscribe(({keys}) => keysSeen.push([...keys].sort()));
        enter(form, 'label', 'new', form.rows('visits')[0]);
        assert.equal(form.value({derived: 'allVisits'})[0].label, 'new');
        assert.ok(keysSeen.at(-1).includes('derived:allVisits'));
    });

    it('notifies written listeners when a calculated cell transitions stale state and syncs written texts across saved()', () => {
        const form = open({
            questions: {a: 'decimal', sum: 'decimal', other: 'string'},
            values: {a: VALUE('2'), sum: VALUE('5')},
            types: {results: {last: {value: 'decimal'}}},
            results: {last: {state: 'ok', rows: [{value: '3'}]}},
            behaviour: {
                calculations: [{item: 'sum', value: {add: [{item: 'a'}, {result: 'last', field: 'value'}]}}],
                dependencies: [{items: ['other'], when: {eq: [{written: 'a'}, '2']}, effect: 'enable', otherwise: 'clear'}]
            }
        });
        const touched = [];
        form.subscribe(({keys}) => touched.push([...keys]));
        form.setResult('last', {state: 'failed', rows: [], message: null});
        assert.ok(touched.at(-1).includes('written:sum'), 'stale transition notifies written:sum');

        // saved() syncs written text from server-stored answers and notifies written:a
        const snapshot = form.snapshot();
        touched.length = 0;
        form.saved(snapshot, {rowKeys: {}, waiting: {}, stored: {values: {a: VALUE('2.0')}, rows: {}}});
        assert.equal(form.value({written: 'a'}), '2.0');
        assert.ok(touched.at(-1).includes('written:a'));
    });
});

