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

const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const checks = require('./native-forms/acceptance/checks');
const evidence = require('./native-forms/acceptance/evidence');
const inputs = require('./native-forms/acceptance/inputs');
const {parseRows, identifier} = require('./native-forms/acceptance/database');
const {parseWords, compareWords, hostText, otherOrder} = require('./native-forms/acceptance/outputs');
const {compare, settingsUnderTest} = require('./native-forms/acceptance/compare');
const {comparePages} = require('./native-forms/acceptance/measure');
const {expectedCases, select} = require('./native-forms/acceptance/run');
const {Runner} = require('./native-forms/acceptance/runner');
const {workflows, addRegister, differenceIds, applyIntended, fingerprint} = require('./native-forms/acceptance/worklist');

const controls = [
    {key: 'chestYes', name: 'chestYes', type: 'checkbox', value: 'on', order: 0},
    {key: 'chestNo', name: 'chestNo', type: 'checkbox', value: 'on', order: 1},
    {key: 'side', name: 'side', type: 'radio', options: [{value: 'left'}, {value: 'right'}], order: 2},
    {key: 'weight', name: 'weight', type: 'text', order: 3},
    {key: 'note', name: 'note', type: 'textarea', order: 4},
    {key: 'seen', name: 'seen', type: 'text', dateFormat: '%d/%m/%Y', order: 5}
];
const columns = {ID: 'int(10)', formEdited: 'timestamp', chestYes: 'tinyint(1)', chestNo: 'tinyint(1)', side: 'varchar(5)', weight: 'decimal(4,1)', note: 'text', seen: 'date'};
const shown = {chestYes: true, chestNo: false, side: 'left', weight: '0', note: 'É "a"\nb', seen: '03/04/2026'};
const row = {ID: '7', formEdited: '2026-12-22 03:00:00', chestYes: '1', chestNo: '0', side: 'left', weight: '0.0', note: 'É "a"\r\nb', seen: '2026-04-03'};
const record = changes => ({id: 7, table: 'formFake', columns, row: {...row, ...changes}, children: []});
const only = findings => findings.map(f => `${f.check} ${f.control || f.column} ${f.kind}`);

test('Rourke checks the stored gestation date under its database name in both editions', () => {
    const date = {key: 'c_startOfGestation', name: 'c_startOfGestation', type: 'text', dateFormat: '%d/%m/%Y'};
    for (const workflow of select('F53,F54')) {
        const saved = {aliases: workflow.columns, columns: {start_of_gestation: 'date'}, row: {start_of_gestation: '2026-10-15'}};
        const answers = {c_startOfGestation: '15/10/2026'};
        assert.deepEqual(checks.checkStored([date], answers, saved), [], workflow.id);
        saved.row.start_of_gestation = null;
        assert.deepEqual(only(checks.checkStored([date], answers, saved)), ['stored c_startOfGestation lost'], workflow.id);
    }
});

test('a record that holds every answer of the page has no finding', () => {
    assert.deepEqual(checks.checkStored(controls, shown, record()), []);
});

test('a dropped field, a swapped yes and no, and a changed column are failures', () => {
    assert.deepEqual(only(checks.checkStored(controls, shown, record({note: null}))), ['stored note lost']);
    assert.deepEqual(only(checks.checkStored(controls, shown, record({chestYes: '0', chestNo: '1'}))), ['stored chestYes swapped', 'stored chestNo swapped']);
    assert.deepEqual(only(checks.checkStored(controls, shown, record({side: 'right'}))), ['stored side changed']);
    assert.deepEqual(only(checks.checkSame('resaved', record(), record({ID: '8', formEdited: 'later', weight: '1.0'}))), ['resaved weight changed']);
    for (const changes of [{note: null}, {chestYes: '0', chestNo: '1'}, {side: 'right'}]) {
        assert.equal(evidence.statusOf(checks.checkStored(controls, shown, record(changes)), true), 'fail');
    }
});

test('an answer without a column, a day read as a month and a text cut short are failures', () => {
    const {note, ...rest} = columns;
    const without = {...record(), columns: rest};
    assert.deepEqual(only(checks.checkStored(controls, shown, without)), ['stored note no-column']);
    assert.deepEqual(only(checks.checkStored(controls, shown, record({seen: '2026-03-04'}))), ['stored seen changed']);
    assert.deepEqual(only(checks.checkStored(controls, shown, record({note: 'É "a'}))), ['stored note truncated']);
});

test('blank, zero and unticked stay three different answers', () => {
    const difference = (control, value, type, stored) => checks.difference(control, value, type, stored);
    assert.equal(difference({type: 'text'}, '', 'int(5)', '0'), 'blank-became-zero');
    assert.equal(difference({type: 'text'}, '0', 'int(5)', null), 'zero-became-blank');
    assert.equal(difference({type: 'text'}, '0', 'int(5)', '0'), null);
    assert.equal(difference({type: 'text'}, '', 'varchar(5)', null), null);
    assert.equal(difference({type: 'text'}, '01', 'varchar(5)', '1'), 'changed');
    assert.equal(difference({type: 'checkbox'}, false, 'tinyint(1)', '0'), null);
    assert.equal(difference({type: 'checkbox'}, true, 'tinyint(1)', '0'), 'lost');
    assert.equal(difference({type: 'checkbox', value: 'on'}, true, 'varchar(9)', 'maybe'), 'lost');
    assert.equal(difference({type: 'checkbox', value: 'on'}, false, 'varchar(9)', 'maybe'), 'unknown-code');
});

test('a second control of the same name that holds another answer is reported, because one column cannot keep both', () => {
    const twice = [{key: 'note', name: 'note', type: 'text'}, {key: 'note#2', name: 'note', type: 'text'}];
    const saved = {columns: {note: 'text'}, row: {note: 'a'}, children: []};
    assert.deepEqual(only(checks.checkStored(twice, {note: 'a', 'note#2': 'b'}, saved)), ['stored note#2 shadowed']);
    assert.deepEqual(checks.checkStored(twice, {note: 'a', 'note#2': 'a'}, saved), []);
});

test('a question that stands on two pages is checked on its own page', () => {
    const name = [{key: 'signed', name: 'signed', type: 'text'}, {key: 'city', name: 'city', type: 'text'}], shown = {signed: 'FAKE new', city: 'FAKE Town'};
    const saved = {columns: {}, row: {}, children: [{table: 'formFakeData', type: 'text', values: {'0/city': 'FAKE Town', '2/signed': 'FAKE new', '3/signed': 'FAKE old'}}]};
    assert.deepEqual(checks.checkStored(name, shown, saved, 2), []);
    assert.deepEqual(only(checks.checkStored(name, shown, saved, 3)), ['stored signed changed']);
    assert.deepEqual(only(checks.checkStored(name, shown, saved, 4)), ['stored signed lost']);
});

test('reopening reports what is lost and notes a date in another notation', () => {
    const {findings, notes} = checks.checkShown('reopened', controls, shown, {...shown, note: 'É', seen: '2026/04/03', weight: undefined});
    assert.deepEqual(only(findings), ['reopened weight control-missing', 'reopened note truncated']);
    assert.deepEqual(only(notes), ['reopened seen date-format']);
});

test('dates are read by their own notation and never guessed', () => {
    assert.equal(checks.isoDate('03/04/2026', '%d/%m/%Y'), '2026-04-03');
    assert.equal(checks.isoDate('2026/4/3'), '2026-04-03');
    assert.equal(checks.isoDate('2026-04-03 10:11:12'), '2026-04-03');
    assert.equal(checks.isoDate('03/04/2026', '%m/%d/%Y'), '2026-03-04');
    for (const text of ['', null, true, false, undefined, '2026', '26/4/3', '3 April 2026']) assert.equal(checks.isoDate(text), null);
});

test('two programs differ when an answer, a column or a control differs', () => {
    const a = {shown, record: record(), reopened: shown};
    assert.deepEqual(checks.checkPrograms(a, {shown, record: record({ID: '90'}), reopened: shown}), []);
    const {side, ...fewer} = shown;
    assert.deepEqual(only(checks.checkPrograms(a, {shown: fewer, record: record({side: null}), reopened: {...shown, chestYes: false}})),
        ['shown-at-save side only-first', 'row side different', 'reopened chestYes different']);
});

test('every option and both sides of a pair are chosen, and what is not reached is named', () => {
    const list = {key: 'list', name: 'list', type: 'select', order: 6, options: ['', 'a', 'b', 'c', 'd', 'e', 'f'].map(value => ({value}))};
    const all = [...controls, list], names = inputs.scenariosFor(all);
    assert.deepEqual(names, [...inputs.SCENARIOS, 'option-5', 'option-6', 'option-7']);
    const plans = names.map(name => inputs.planInputs(all, name, n => [columns[n]]));
    assert.deepEqual(inputs.uncovered(all, plans), []);
    assert.deepEqual(inputs.uncovered(all, plans.slice(0, -1)), ['list=f']);
    const [, first, second] = plans;
    assert.ok(first.chestYes && !first.chestNo && !second.chestYes && second.chestNo, 'the two sides are ticked separately');
    assert.deepEqual(plans[0], {}, 'the blank scenario enters nothing');
});

test('answers fit the column, differ between fields, and are the same on every run', () => {
    const text = {key: 't', name: 't', type: 'text', order: 1}, other = {...text, key: 'u', name: 'u'};
    const plan = (scenario, type) => inputs.planInputs([text, other], scenario, () => [type]);
    assert.equal(plan('limits', 'varchar(30)').t.length, 30);
    assert.notEqual(plan('limits', 'varchar(8)').t, plan('limits', 'varchar(8)').u);
    assert.deepEqual(plan('second', 'varchar(30)'), plan('second', 'varchar(30)'));
    assert.equal(plan('limits', 'decimal(5,2)').t, '999.99');
    assert.equal(plan('limits', 'tinyint(3)').t, '127');
    assert.equal(plan('limits', 'date').t, '2024/02/29');
    assert.match(plan('second', 'text').t, /["<>&à]/);
    assert.deepEqual([plan('zero', 'int(5)').t, inputs.planInputs([{...text, order: 2}], 'zero', () => ['int(5)']).t], ['', '0']);
    assert.equal(inputs.planInputs([{...text, dateFormat: '%d/%m/%Y'}], 'limits', () => ['date']).t, '29/02/2024');
});

test('a question that the page checks for one answer gets one, and a number stays in its range', () => {
    const three = ['yes', 'no', 'unknown'].map((key, order) => ({key, name: key, type: 'checkbox', value: 'on', order, question: 1}));
    const hours = {key: 'hours', name: 'hours', type: 'text', order: 3, isNumber: true, min: 0, max: 12};
    const plans = ['first', 'second', 'limits', 'zero', 'all'].map(s => inputs.planInputs([...three, hours], s, () => []));
    for (const plan of plans) {
        assert.equal(three.filter(c => plan[c.key]).length, 1);
        assert.ok(plan.hours === '' || Number(plan.hours) >= 0 && Number(plan.hours) <= 12, plan.hours);
    }
    assert.deepEqual(inputs.uncovered(three, plans), []);
    const hour = {key: 'hour', name: 'hour', type: 'text', order: 40}, refused = {hour: inputs.NEXT_KIND[inputs.NEXT_KIND.text]};
    for (const s of ['first', 'second', 'limits', 'all']) assert.match(inputs.planInputs([hour], s, () => [], refused).hour, /^\d$/, 'a page that refuses 50 as an hour gets one digit');
    const distance = {key: 'distance', name: 'distance', type: 'text', order: 0};
    for (const s of ['first', 'second', 'limits', 'zero', 'all', 'cleared']) assert.match(inputs.planInputs([distance], s, () => [], {}, {numbers: 'distance', scale: 1}).distance, /^\d{1,4}\.\d$/);
});

test('every box with a column of limited length gets a longer text, with the required answers beside it', () => {
    const control = more => ({key: 'other', name: 'other', type: 'text', order: 0, ...more}), column = () => ['varchar(30)'];
    assert.ok(inputs.scenariosFor([control()], column).includes('too-long'));
    const plan = inputs.planInputs([control(), control({key: 'distance', name: 'distance', order: 1})], 'too-long', name => name === 'other' ? column() : ['varchar(5)'], {}, {numbers: 'distance', scale: 1});
    assert.equal(plan.other.length, 45);
    assert.equal(plan.distance, '11.5', 'a required answer is given as well');
    assert.ok(inputs.scenariosFor([control({maxLength: 30})], column).includes('too-long'), 'both programs get the same answers');
    assert.ok(!inputs.scenariosFor([control()], () => ['text']).includes('too-long'));
});

test('after every tick was set, each is taken away, each box gets the other one of 0 and nothing, and the dates lie before 1970', () => {
    const box = (key, order, more) => ({key, name: key, type: 'text', order, ...more}), boxes = [box('a', 0), box('b', 1), box('hours', 2, {isNumber: true}), box('day', 3, {dateFormat: '%d/%m/%Y'})];
    const plan = scenario => inputs.planInputs([...controls, ...boxes], scenario, name => name === 'b' ? ['int(5)'] : []);
    const [all, zero, cleared] = ['all', 'zero', 'cleared'].map(plan);
    assert.deepEqual([all.chestYes, cleared.chestYes, all.chestNo, cleared.chestNo], [true, false, true, false]);
    assert.deepEqual([zero.a, zero.b, zero.hours, zero.day], ['0', '', '0', '']);
    assert.deepEqual([cleared.a, cleared.b, cleared.hours, cleared.day], ['', '0', '', '29/02/1968']);
});

test('two saves of one answered page must not answer the others', async t => {
    const untouched = (before, after) => only(checks.checkUntouched({row: before, columns: {}}, {row: after, columns: {mood: 'int(1)', smoker: 'tinyint(1)', note: 'text', ID: 'int(10)'}}, c => c === 'name'));
    const first = {ID: '1', name: 'A', mood: null, smoker: null, note: null};
    assert.deepEqual(untouched(first, {ID: '2', name: 'B', mood: null, smoker: '0', note: ''}), [], 'no tick and an empty text are no answers');
    assert.deepEqual(untouched(first, {ID: '2', name: 'B', mood: '0', smoker: '1', note: 'x'}), ['untouched mood blank-became-zero', 'untouched smoker appeared', 'untouched note appeared']);
    assert.deepEqual(untouched({...first, mood: '3'}, {...first, mood: null}), ['untouched mood changed'], 'nor may an answer go away');
    assert.deepEqual(inputs.fewest([{key: 'a', type: 'text'}, {key: 'b', type: 'text'}, {key: 'miles', name: 'miles', type: 'text'}, {key: 't', type: 'checkbox'}], {a: '1', b: '2', miles: '3.0', t: true}, {numbers: 'miles', scale: 1}), {a: '1', miles: '3.0'});
    assert.deepEqual(inputs.fewest([{key: 'a', type: 'text'}, {key: 'note', type: 'textarea'}], {a: '1', note: 'x'}), {note: 'x'});

    // A made-up form of two pages in a program that turns an empty number into 0 when it copies the record, and in one that does not.
    const column = {one: {name: 'varchar(20)'}, two: {mood: 'int(1)'}}, form = {id: 'F99', package: 'fake', pages: ['one', 'two']};
    const caseOf = async invents => {
        const rows = [], root = fs.mkdtempSync(path.join(os.tmpdir(), 'nf-untouched-'));
        t.after(() => fs.rmSync(root, {recursive: true}));
        const view = (record, page) => {
            const shown = Object.fromEntries(Object.keys(column[page]).map(c => [c, record ? rows[record - 1][c] ?? '' : '']));
            return {controls: async () => Object.keys(shown).map((name, order) => ({key: name, name, type: 'text', order})), state: async () => ({...shown}), fill: async v => { Object.assign(shown, v); return {}; }, close: async () => {}, shoot: async () => [],
                save: async () => { const old = record ? rows[record - 1] : {name: null, mood: null}; rows.push({ID: String(rows.length + 1), name: old.name, mood: invents && record && old.mood === null ? '0' : old.mood, ...shown}); return {id: rows.length, posted: Object.keys(shown), dialogs: []}; }};
        };
        const runner = new Runner({program: {id: 'x', noise: () => [], open: async (w, p, {record, page}) => view(record, page), savedRow: (w, id) => ({id, table: 'formFake', row: rows[id - 1], children: [], columns: {...column.one, ...column.two}})}, root, tables: () => [{columns: {...column.one, ...column.two}}], print: false});
        Object.assign(runner, {workflow: form, patient: 1, pages: form.pages, folder: root, controls: {}, plans: {kinds: {}, scenarios: {}}});
        return runner.untouched();
    };
    const [wrong, right] = [await caseOf(true), await caseOf(false)];
    assert.deepEqual([only(wrong.findings), wrong.saves.map(s => s.row.mood), wrong.pages.two.reopened.mood], [['untouched mood blank-became-zero'], [null, '0'], '0']);
    assert.deepEqual([right.findings, right.saves.map(s => s.row.mood), right.saves.map(s => s.row.name).every((name, i, all) => name && all.indexOf(name) === i)], [[], [null, null], true]);
});

test('text of the program around a form is told apart from the form, and its absence is reported', () => {
    const page = (text, number = 1) => text.split(' ').map((text, i) => ({page: number, x: i, y: 0, text})), statement = 'Personal Health Information: CONFIDENTIAL';
    const browser = text => { const {words, host} = hostText(page(text), {kind: 'browser print', pages: 1, statement}); return [words.map(w => w.text).join(' '), host]; };
    assert.deepEqual(browser(`Weight 12 ${statement} END/FIN`), ['Weight 12', 'complete']);
    assert.deepEqual(browser(`Weight 12 ${statement} END OF PRINTED DOCUMENT`), ['Weight 12', 'complete']);
    assert.deepEqual(browser('Weight 12 END/FIN'), ['Weight 12', 'closing line']);
    assert.deepEqual(browser('Weight 12'), ['Weight 12', 'none']);
    const pdf = (...texts) => { const {words, host} = hostText(texts.flatMap((text, i) => page(text, i + 1)), {kind: 'program PDF', pages: texts.length, statement}); return [words.map(w => w.text).join(' '), host]; };
    assert.deepEqual(pdf(`Weight Page 1 of 2 ${statement}`, `Height Page 2 of 2 ${statement}`), ['Weight Height', 'complete']);
    assert.deepEqual(pdf(`Weight Page 1 of 2 ${statement}`, 'Height Page 2 of 2'), ['Weight Height', 'statement on 1 and number on 2 of 2 pages']);
    assert.deepEqual(pdf(`Weight Page 1 of 1 Created by: OSCAR The EMR www.example.org 2026-12-22 ${statement}`), ['Weight', 'complete']);
    assert.deepEqual(pdf('Weight'), ['Weight', 'none']);
    const over = ['Page@10,761', '(formerly@11,759', '1@20,761', 'of@25,761', 'BCRCP)@26,759', '1@30,761', ...statement.split(' ').map((text, i) => `${text}@${i},781`)].map(w => { const [, text, x, y] = /^(.*)@(\d+),(\d+)$/.exec(w); return {page: 1, x: Number(x), y: Number(y), text}; });
    const {words, host} = hostText(over, {kind: 'program PDF', pages: 1, statement});
    assert.deepEqual([words.map(w => w.text).join(' '), host], ['(formerly BCRCP)', 'complete'], 'the foot stands over text of the form');
});

test('another order of the same words is reported', () => {
    const page = text => text.split(' ').map((text, i) => ({page: 1, x: i, y: 0, text}));
    assert.equal(otherOrder(page('Weight 12 Height 80'), page('Weight 12 Height 80')), null);
    assert.equal(otherOrder(page('Weight 12 Height 80'), page('Weight 80 Height 12')).at, 1);
    const answers = new Set(['12', '80']);
    assert.equal(otherOrder(page('Weight 12 kg Height 80'), page('Weight kg 12 Height 80'), answers), null, 'an answer beside its question may come before or after the wording');
    assert.ok(otherOrder(page('Weight 12 Height 80'), page('Weight 80 Height 12'), answers), 'exchanged answers');
    assert.ok(otherOrder(page('Weight 12 Height 80'), page('Height 12 Weight 80'), answers), 'exchanged questions');
});

test('the database reader keeps NULL, the word NULL and line ends apart', () => {
    const xml = '<resultset><row><field name="a" xsi:nil="true" /><field name="b">NULL</field><field name="c"></field><field name="d">x &lt;b&gt; &amp;amp;\r\n2</field></row></resultset>';
    assert.deepEqual(parseRows(xml), [{a: null, b: 'NULL', c: '', d: 'x <b> &amp;\r\n2'}]);
    assert.throws(() => identifier('a`; DROP'), /identifier/);
});

test('a page cannot replace a chart-supplied date even if its date format is known', async () => {
    const date = {type: 'text', name: 'birth', key: 'birth', dateFormat: '%d/%m/%Y', readOnly: true, order: 0};
    assert.deepEqual(inputs.planInputs([date], 'first', () => ['date']), {});
    const runner = {controls: {}, planFor: () => ({plan: {birth: '01/01/2026'}})};
    const view = {controls: async () => [date], fill: async values => assert.deepEqual(values, {}),
        state: async () => ({birth: '15/06/2026'}), save: async () => ({id: 1})};
    await Runner.prototype.enter.call(runner, view, 'first', 'form');
});

test('the BC Birth Summary gets a 24-hour time in each of its five time fields', () => {
    const rules = workflows().find(w => w.id === 'F10').rules;
    const boxes = Array.from({length: 5}, (_, n) => {
        const name = 'birTimeHour' + (n + 1);
        return {type: 'text', key: name, name, order: n, maxLength: 5};
    });
    const plan = scenario => inputs.planInputs(boxes, scenario, () => ['varchar(5)'], {}, rules);
    for (const scenario of ['first', 'second', 'too-long', 'all']) {
        const values = Object.values(plan(scenario));
        assert.equal(new Set(values).size, 5);
        for (const text of values) assert.match(text, /^(?:[01]\d|2[0-3]):[0-5]\d$/);
    }
    assert.equal(plan('zero').birTimeHour1, '00:00');
    assert.equal(plan('limits').birTimeHour5, '23:59');
    assert.equal(plan('cleared').birTimeHour3, '');
});

test('a PDF statement may wrap but cannot borrow words from another page', () => {
    const footer = (text, page, y) => text.split(' ').map((word, x) => ({text: word, x, y, page}));
    const verify = page => hostText([...footer('Clinical answer', 1, 1), ...footer('Keep this', 1, 3),
        ...footer('statement private', page, 4), ...footer('Page 1 of 1', 1, 5)], {kind: 'program PDF', pages: 1, statement: 'Keep this statement private'});
    assert.equal(verify(1).host, 'complete');
    assert.deepEqual(verify(1).words, footer('Clinical answer', 1, 1));
    assert.notEqual(verify(2).host, 'complete');
});

test('printed words are compared by text and by position', () => {
    const page = words => '<page width="612" height="792">' + words.map(([t, x]) => `<word xMin="${x}" yMin="10" xMax="1" yMax="2">${t}</word>`).join('') + '</page>';
    const a = {words: parseWords(page([['Weight', 10], ['3.2', 50], ['kg', 70], ['kg', 200]]))};
    const b = {words: parseWords(page([['Weight', 11], ['kg', 200]]) + page([['kg', 70], ['&lt;b&gt;', 9]]))};
    const result = compareWords(a, b);
    assert.deepEqual(result.missing.map(w => w.text), ['3.2']);
    assert.deepEqual(result.extra.map(w => w.text), ['<b>']);
    assert.deepEqual(result.moved.map(w => [w.text, w.x, w.toPage]), [['kg', 70, 2]]);
    const other = compareWords({words: parseWords(page([['Weight', 10], ['Discharge', 100]]))}, {words: parseWords(page([['Weight', 18], ['Dischar', 102]]))});
    assert.deepEqual(other.shifted.map(w => [w.text, w.toX]), [['Weight', 18]]);
    assert.deepEqual(other.cut.map(w => [w.text, w.toText]), [['Discharge', 'Dischar']]);
    assert.deepEqual([other.missing, other.extra, other.moved], [[], [], []]);
});

test('a difference of wording is accepted only as it was read', () => {
    const read = {check: 'page', kind: 'different', control: 'words', expected: {only: 1, first: ['meter']}, actual: {only: 1, first: ['meters']}}, rules = [{id: 'D11', programs: ['old'], pins: [fingerprint(read)]}];
    const idOf = finding => applyIntended([finding], {workflow: 'F01', programs: ['old']}, rules)[0].differenceId;
    assert.equal(idOf(read), 'D11');
    assert.equal(idOf({...read, actual: {only: 1, first: ['feet']}}), undefined);
});

test('builds of one product are not compared under different settings', () => {
    const build = (product, sqlMode) => ({build: {product}, settings: {sqlMode, maxParameterCount: '10000'}});
    assert.deepEqual(settingsUnderTest(build('CARLOS', ''), build('CARLOS', 'STRICT')), ['sqlMode']);
    assert.deepEqual(settingsUnderTest(build('CARLOS', ''), build('CARLOS', '')), []);
    assert.deepEqual(settingsUnderTest(build('OSCAR', 'x'), build('CARLOS', '')), []);
});

const guide = (first, questions) => ({url: '/x', questions, words: [...first.split(' '), 'Weight', 'kg', 'Height', 'cm']});

test('another heading, question or word is reported and another page is recognised', () => {
    const page = guide('Guide I one month', ['weight', 'height']);
    assert.deepEqual(comparePages(page, page), {findings: [], isOther: false});
    const reworded = comparePages(page, {...page, words: page.words.map(w => w === 'kg' ? 'lb' : w)});
    assert.deepEqual([reworded.findings.map(f => [f.control, f.expected.first, f.actual.first]), reworded.isOther], [[['words', ['kg'], ['lb']]], false]);
    assert.deepEqual(comparePages(page, guide('Guide II two months', ['weight', 'height'])).findings.map(f => f.control), ['heading', 'words']);
    assert.equal(comparePages(page, guide('Guide I one month', ['vaccine', 'date'])).isOther, true);
    assert.equal(comparePages({...page, words: []}, page).isOther, true);
    const labels = (...words) => ({...page, words: [...page.words, ...words]}), listed = (a, b) => comparePages(labels(...a), labels(...b)).findings.map(f => [f.control, f.expected.first, f.actual.first]);
    assert.deepEqual(listed(['Trail', 'of', 'Musculo-', 'skeletal', 'LABOUR'], ['Trial', 'of', 'Musculo-skeletal', 'Labour:']), [['spelling', ['Trail', 'LABOUR'], ['Trial', 'Labour:']]]);
    assert.deepEqual(listed(['wks.', 'Weak', 'Cry'], ['WKS.', 'Slow']), [['spelling', ['wks.'], ['WKS.']], ['words', ['Weak', 'Cry'], ['Slow']]], 'another spelling does not hide another word');
    const broken = ['AGE', '%"', '@oscar.formDB', '/>', 'HR', '>', '100'];
    assert.deepEqual(listed(broken, ['AGE', 'HR', '>', '100']), [['markup', ['%"', '@oscar.formDB', '/>'], []]], 'a word that both pages have is no markup');
    assert.deepEqual(listed([...broken, 'HR'], broken), [['words', ['HR'], []]], 'two pages broken in the same way are compared by their other words');
});

test('two choices of a list that changed their words are found, although the page has the same words', () => {
    const {compareInventories} = require('./native-forms/acceptance/compare');
    const page = (...texts) => ({pages: {form: {controls: [{key: 'Rh', name: 'Rh', type: 'select', options: ['pos', 'neg'].map((value, i) => ({value, text: texts[i]}))}], defaults: {Rh: 'pos'}}}});
    assert.deepEqual(compareInventories(page('Positive', 'Negative'), page('POSITIVE', ' Negative')), []);
    assert.deepEqual(compareInventories(page('Positive', 'Negative'), page('Negative', 'Positive')).map(f => [f.control, f.kind, f.actual]), [['Rh', 'option-words', ['Negative', 'Positive']]]);
});

test('two programs that showed different pages are not compared', t => {
    const root = fs.mkdtempSync(path.join(os.tmpdir(), 'nf-pages-')), form = {id: 'F03', package: 'alpha', label: 'ALPHA', wave: 'A'};
    t.after(() => fs.rmSync(root, {recursive: true}));
    for (const [program, questions] of [['one', ['weight', 'height']], ['two', ['vaccine', 'date']]]) {
        const folder = evidence.folderOf(root, form, 'ON', 'female', program), look = path.join(folder, 'new-form.look.json');
        fs.mkdirSync(folder, {recursive: true});
        fs.writeFileSync(look, JSON.stringify(guide('Guide I one month', questions)));
        evidence.write(root, form, {region: 'ON', variant: 'female', program, scenario: 'inventory', status: 'pass', pages: {form: {controls: [{key: 'a', type: 'text'}], defaults: {a: ''}}}}, [look]);
    }
    const [result] = compare(root, form, 'ON', 'female', 'one', 'two', {harness: 'x', log: () => {}});
    assert.equal(result.status, 'blocked');
    assert.match(result.reason, /not the same page/);
});

test('a form that one program refuses to save blank differs, two refusals agree', t => {
    const root = fs.mkdtempSync(path.join(os.tmpdir(), 'nf-blank-')), form = {id: 'F01', package: 'walk', label: 'Walk', wave: 'C'};
    t.after(() => fs.rmSync(root, {recursive: true}));
    const put = (program, more) => evidence.write(root, form, {region: 'ON', variant: 'female', program, scenario: 'blank', reason: 'x', proof: 'x', findings: [], pages: {}, ...more});
    const run = () => compare(root, form, 'ON', 'female', 'one', 'two', {harness: 'x', log: () => {}})[0];
    put('one', {status: 'absent', refusal: 'alert: a distance'});
    put('two', {status: 'absent', refusal: 'alert: a distance'});
    assert.equal(run().status, 'pass');
    put('two', {status: 'pass', record: {id: 1, row: {ID: '1'}}});
    assert.deepEqual([run().status, run().findings[0].kind], ['fail', 'refused-by-one']);
});

test('two programs that were given different answers are not compared', t => {
    const root = fs.mkdtempSync(path.join(os.tmpdir(), 'nf-answers-')), form = {id: 'F03', package: 'alpha', label: 'ALPHA', wave: 'A'};
    t.after(() => fs.rmSync(root, {recursive: true}));
    for (const [program, weight] of [['one', '70'], ['two', '71']]) evidence.write(root, form, {region: 'ON', variant: 'female', program, scenario: 'first', status: 'pass', findings: [],
        pages: {form: {inputs: {weight, height: '180'}, shown: {weight, height: '180'}, reopened: {weight, height: '180'}}}, record: {id: 1, row: {weight}}});
    const [result] = compare(root, form, 'ON', 'female', 'one', 'two', {harness: 'x', log: () => {}});
    assert.equal(result.status, 'blocked');
    assert.match(result.reason, /not the same answers.*: weight$/);
});

test('a numbered correction counts only if the new form holds exactly the answer that was given', t => {
    const root = fs.mkdtempSync(path.join(os.tmpdir(), 'nf-exact-')), form = {id: 'F03', package: 'alpha', label: 'ALPHA', wave: 'A'}, typed = 'FAKE "aunt" helps';
    t.after(() => fs.rmSync(root, {recursive: true}));
    const put = (program, reopened, findings) => evidence.write(root, form, {region: 'ON', variant: 'female', program, scenario: 'second', status: 'pass', findings,
        pages: {form: {inputs: {other1Name: typed}, shown: {other1Name: typed}, reopened: {other1Name: reopened}}}, record: {id: 1, row: {other1Name: typed}}});
    const result = () => compare(root, form, 'ON', 'female', 'oscar19-5040', 'native-engine', {harness: 'x', log: () => {}})[0];
    put('oscar19-5040', 'FAKE ', [{check: 'reopened', control: 'other1Name', kind: 'truncated'}]);
    put('native-engine', typed, []);
    assert.deepEqual([result().status, result().findings.map(f => f.differenceId)], ['pass', ['COR-43']]);
    put('native-engine', 'FAKE "aunt" he', [{check: 'reopened', control: 'other1Name', kind: 'truncated'}]);
    assert.deepEqual([result().status, result().findings.map(f => f.differenceId)], ['fail', [undefined]]);
});

test('a rule for a place on paper takes only the words that stand there', () => {
    const word = (text, y) => ({page: 1, x: 100, y, text}), rules = [{id: 'COR-1', programs: ['old'], checks: ['print'], at: [[1, 90, 200, 50, 60]]}];
    const marked = applyIntended([{check: 'print', kind: 'words-missing', actual: {count: 3, words: [word('second', 55), word('line', 55), word('dose', 300)]}}], {workflow: 'F01', programs: ['old']}, rules);
    assert.deepEqual(marked.map(f => [f.differenceId, f.actual.words.map(w => w.text)]), [['COR-1', ['second', 'line']], [undefined, ['dose']]]);
});

test('a difference that came with the record of an earlier case is told apart from an answer of this case', () => {
    const {isAnswered} = require('./native-forms/acceptance/checks'), pages = {one: {inputs: {p1_sleepOk: true, p1_eatsOk: false}, notApplied: {p1_eatsOk: 'changed by the page'}}};
    assert.deepEqual(['p1_sleepOk', 'form_boolean_value.p1_sleepOk', 'bcData.2/p1_sleepOk', 'p1_sleepNo', 'p1_eatsOk'].map(name => isAnswered({pages}, name)), [true, true, true, false, false]);
    const rules = [{id: 'COR-166', programs: ['old'], carried: true}], idOf = finding => applyIntended([finding], {workflow: 'F53', programs: ['old']}, rules)[0].differenceId;
    assert.deepEqual([idOf({control: 'p1_sleepNo', carried: true}), idOf({control: 'p1_sleepOk'})], ['COR-166', undefined]);
});

test('a text that breaks off at the right edge of the paper is told apart from one that is cut elsewhere', () => {
    const {parseWords, compareWords} = require('./native-forms/acceptance/outputs'), word = (x, end, text) => `<word xMin="${x}" yMin="50.0" xMax="${end}" yMax="58.0">${text}</word>`;
    const sheet = (...words) => ({words: parseWords(`<page width="612.000000" height="792.000000">${words.join('')}</page>`)});
    const {cut} = compareWords(sheet(word(595, 615, 'delEs'), word(100, 140, 'insulin')), sheet(word(597, 614, 'delE'), word(100, 130, 'insul')));
    const marked = applyIntended([{check: 'print', kind: 'words-cut', actual: {count: 2, words: cut}}], {workflow: 'F01', programs: ['old']}, [{id: 'COR-1', programs: ['old'], atEdge: true}]);
    assert.deepEqual(marked.map(f => [f.differenceId, f.actual.words.map(w => w.text)]), [['COR-1', ['delEs']], [undefined, ['insulin']]]);
});

test('in the print of a browser a word is found anywhere before a similar one beside it counts as cut', () => {
    const {compareWords} = require('./native-forms/acceptance/outputs'), sheet = (...words) => ({words: words.map(([text, x, y]) => ({page: 1, x, y, text}))});
    const [one, other] = [sheet(['your', 100, 100], ['you', 100, 300]), sheet(['you', 105, 100], ['your', 300, 500])];
    const found = result => ['missing', 'extra', 'cut', 'moved'].map(kind => result[kind].length);
    assert.deepEqual(found(compareWords(one, other, {flows: true})), [0, 0, 0, 2]);
    assert.deepEqual(found(compareWords(one, other)), [1, 1, 1, 0]);
});

test('a browser print has the wording of its page, and the id of the page only for that', () => {
    const {apartFromPage} = require('./native-forms/acceptance/outputs'), words = (...texts) => texts.map(text => ({page: 1, x: 1, y: 1, text}));
    const result = {missing: words('12', 'months', 'hospital?'), extra: words('month'), cut: [{...words('side')[0], toText: 'side,'}], moved: words('health'), shifted: []};
    const taken = apartFromPage(result, [['12', 'months'], ['month', ',']]);
    assert.deepEqual([taken.asPage, taken.missing.map(w => w.text), taken.extra, taken.cut, taken.moved], [4, ['hospital?'], [], [], []], 'a word that only the paper lost stays a finding');
    assert.deepEqual(apartFromPage(result, [[], []]), {...result, asPage: 0});
    assert.equal(apartFromPage({...result, missing: words('months', 'months')}, [['months'], []]).missing.length, 1, 'each word of the page counts once');
    const page = {check: 'page', kind: 'different', page: 'first-form', control: 'words', actual: 'month'}, print = {check: 'print', kind: 'wording', asPage: 'first-form', actual: '4 as on the page'};
    const ids = (findings, rules) => applyIntended(findings, {workflow: 'F49', programs: ['old']}, rules).map(f => f.differenceId), rule = {id: 'D10', programs: ['old'], checks: ['page'], controls: 'words'};
    assert.deepEqual(ids([page, print], [rule]), ['D10', 'D10']);
    assert.deepEqual(ids([page, {...page, control: 'spelling'}, print], [rule]), ['D10', undefined, undefined], 'as long as the page has an open difference, its print has it too');
});

test('an answer that the paper cuts or leaves out is found', () => {
    const {checkPaper} = require('./native-forms/acceptance/checks'), paper = 'Allergies FAKE PENICILLIN, SULFA, LATEX: Notes 5598 FAKE line one 5598b FAKE line two Date 07/09/2026 longword-that- breaks'.split(' ');
    const kinds = shown => checkPaper(shown, paper).map(f => [f.control, f.actual]);
    assert.deepEqual(kinds({allergies: 'FAKE PENICILLIN, SULFA, LATEX: HIVES'}), [['allergies', 'FAKE PENICILLIN, SULFA, LATEX:']]);
    assert.deepEqual(kinds({notes: '5598 FAKE line one\n5598b FAKE line two', date: '2026-09-07', word: 'longword-that-breaks', empty: '', tick: true}), []);
    assert.deepEqual(kinds({reason: '9a6e', date: '2026-09-08'}), [['reason', null], ['date', null]]);
});

test('a rule for captions takes only its own words of a page, and all of them', () => {
    const page = (first, second) => ({check: 'page', control: 'words', kind: 'different', expected: {only: first.length, of: 9, first}, actual: {only: second.length, of: 9, first: second}});
    const rules = [{id: 'A01', programs: ['old'], checks: ['page'], texts: [['<'], ['BELOW']]}], mark = found => applyIntended(found, {workflow: 'F01', programs: ['old']}, rules);
    const marked = mark([page(['Yes', '<'], ['BELOW', 'No'])]), seen = list => list.map(f => [f.differenceId, f.expected.first, f.actual.first]);
    assert.deepEqual(seen(marked), [['A01', ['<'], ['BELOW']], [undefined, ['Yes'], ['No']]]);
    assert.deepEqual(seen(mark(marked.map(({differenceId, ...finding}) => finding))), seen(marked), 'the same result when the stored findings are judged again');
    assert.deepEqual(seen(mark([page(['<'], ['ABOVE'])])), [[undefined, ['<'], ['ABOVE']]], 'half of a caption is no caption');
    assert.deepEqual(seen(mark([page(['<'], ['BELOW'])])), [['A01', ['<'], ['BELOW']]]);
});

test('an answer counts as kept on a page that nobody opened, if the page shows what is stored', () => {
    const page = {pages: {two: {reopened: {day: '22/12/2026'}}}, record: {row: {day: '2026-12-22'}}}, other = {...page, record: {row: {day: '2026-07-15'}}};
    assert.equal(checks.heldAsTyped(page, 'reopened', 'day'), true);
    assert.equal(checks.heldAsTyped(other, 'reopened', 'day'), false);
    const padded = {pages: {one: {shown: {note: 'FAKE'}}}, findings: [{check: 'reopened', control: 'note', kind: 'spaces'}]};
    assert.deepEqual([checks.heldAsTyped(padded, 'reopened', 'note', ['spaces']), checks.heldAsTyped(padded, 'reopened', 'note')], [true, false]);
});

test('every rule for a comparison with a numbered correction says what the new form must hold', () => {
    const open = require('./native-forms/acceptance/intended.json').filter(r => r.id.startsWith('COR-') && r.evidence !== 'run' && !r.programs.some(p => p.includes('-vs-')))
        .filter(r => ['row', 'reopened'].some(check => !r.checks || r.checks.includes(check))).filter(r => r.becomes !== 'typed' && !(r.actual && r.controls && r.workflows));
    assert.deepEqual(open, []);
});

test('a typed entry is right only with the exact stored value or a refusal that says why', () => {
    const {judge} = require('./native-forms/acceptance/typed'), type = {started: '30/02/2026'}, kinds = (expected, seen) => judge({type, ...expected}, seen).map(f => f.kind);
    assert.deepEqual(kinds({refused: true}, {id: 7, row: {started: '2026-03-02'}}), ['stored-anyway']);
    assert.deepEqual(kinds({refused: true}, {id: 7, shown: {started: '02/03/2026'}, row: {started: '2026-03-02'}}), ['changed-on-leaving']);
    assert.deepEqual(kinds({refused: true}, {id: null, message: null, shown: {started: ''}}), ['changed-on-leaving'], 'the text is gone before anybody can correct it');
    assert.deepEqual(kinds({refused: true}, {id: null, message: null}), ['refused-without-a-message']);
    assert.deepEqual(kinds({refused: true}, {id: null, message: 'message: not a date'}), []);
    assert.deepEqual(kinds({stored: {started: '2026-02-14'}}, {id: 7, row: {started: '2026-02-15'}}), ['another-value']);
    assert.deepEqual(kinds({stored: {started: '2026-03-02'}}, {id: 7, shown: {started: '20/06/2026'}, row: {started: '2026-06-20'}}), ['changed-on-leaving']);
    assert.deepEqual(kinds({stored: {started: '2026-02-14'}}, {id: 7, shown: {started: '14/02/2026'}, row: {started: '2026-02-14'}}), [], 'another writing of the same day');
    assert.deepEqual(kinds({stored: {started: '2026-02-14'}}, {id: null, message: 'message: not a date'}), ['refused']);
    assert.deepEqual(kinds({whole: true}, {id: 7, shown: {hours: '2.5'}, row: {hours: '2.'}}), ['cut']);
    assert.deepEqual(kinds({whole: true}, {id: 7, shown: {hours: '2.'}, row: {hours: '2.'}}), [], 'the person saw what the box took');
    const again = {id: 7, shown: {hours: '10.5'}, row: {hours: '10.5'}, reopened: {hours: '10.5'}, printed: {hours: '10.5'}};
    assert.deepEqual(kinds({whole: true}, again), []);
    assert.deepEqual(kinds({whole: true}, {...again, reopened: {hours: '10.'}}), ['cut-on-reopening']);
    assert.deepEqual(kinds({whole: true}, {...again, printed: {hours: null}}), ['cut-in-print']);
    assert.deepEqual(kinds({whole: true, again: true}, again), []);
    assert.deepEqual(kinds({whole: true, again: true}, {id: null, message: 'message: too long'}), [], 'nothing was saved that could be printed');
});

test('an entry that must be printed is not right without a paper', () => {
    const {judge} = require('./native-forms/acceptance/typed'), expected = {type: {hours: '10.5'}, whole: true, again: true};
    const seen = {id: 7, shown: {hours: '10.5'}, row: {hours: '10.5'}, reopened: {hours: '10.5'}, printed: undefined};
    const found = prints => judge(expected, {...seen, prints}).map(f => [f.kind, f.control, f.actual]);
    assert.deepEqual(found([{button: 'Print', kind: 'nothing printed', reason: 'HTTP 500'}]), [['not-printed', 'hours', 'Print: HTTP 500']]);
    assert.deepEqual(found([{button: 'Print', kind: 'nothing printed'}, {button: 'PDF', reason: 'HTTP 404'}]), [['not-printed', 'hours', 'Print: nothing printed; PDF: HTTP 404']]);
    assert.deepEqual(found([]), [['not-printed', 'hours', 'no print button']]);
    assert.deepEqual(found(undefined), [['not-printed', 'hours', 'no print button']], 'observations that were kept without the prints');
    assert.deepEqual(judge(expected, {...seen, row: {hours: '10.'}, prints: []}).map(f => f.kind), ['cut', 'not-printed']);
    assert.deepEqual(judge({...expected, again: undefined}, seen), []);
});

test('an entry that is only partly compared is refused', () => {
    const {entriesFor} = require('./native-forms/acceptance/typed'), entry = expected => [{workflow: 'F01', name: 'hours', cases: [{type: {hours: '2'}, ...expected}]}];
    assert.throws(() => entriesFor({id: 'F02'}, 'ON', entry({stored: {hours: '2'}, again: true})), /F01 hours: "again" is compared only together with "whole"/);
    assert.throws(() => entriesFor({id: 'F01'}, 'ON', entry({refused: true, again: true})), /only together with "whole"/);
    assert.equal(entriesFor({id: 'F01'}, 'ON', entry({whole: true, again: true})).length, 1);
    assert.equal(entriesFor({id: 'F07'}, 'BC').length, 1, 'the entries of today are accepted');
});

test('a change of the rules judges the kept observations again', () => {
    const {judgeAgain} = require('./native-forms/acceptance/typed'), all = [{workflow: 'F01', name: 'date', cases: [{type: {d: '05/2026'}, refused: true}]}], e = {workflow: 'F01', scenario: 'typed-date', typed: [{id: 7, shown: {d: '05/2026'}, row: {d: null}}]};
    assert.deepEqual(judgeAgain(e, all).map(f => f.kind), ['stored-anyway']);
    assert.equal(judgeAgain({...e, typed: []}, all), null, 'other entries than today');
    assert.equal(judgeAgain({...e, scenario: 'first'}, all), null);
});

test('a printed text counts only as whole words', () => {
    const {printedPart} = require('./native-forms/acceptance/typed'), words = (...texts) => [texts.map(text => ({text}))];
    assert.equal(printedPart('10.5', words('TSH', '10.5')), '10.5');
    assert.equal(printedPart('10.5', words('TSH', '10.')), '10.');
    assert.equal(printedPart('10.5', words('TSH', '110.5')), null);
    assert.equal(printedPart('two words', words('two', 'words')), 'two words');
});

test('the worklist has 61 forms in six waves and every one is described', () => {
    const all = workflows();
    assert.equal(all.length, 61);
    assert.deepEqual(all.map(w => w.id).sort(), Array.from({length: 61}, (_, i) => `F${String(i + 1).padStart(2, '0')}`));
    assert.deepEqual([...new Set(all.map(w => w.wave))], ['A', 'B', 'C', 'D', 'E', 'F']);
    assert.throws(() => workflows('', {F99: {}}), /F99/);
    assert.throws(() => select('F99'), /F99/);
});

test('registered differences are accepted by id only, and an open question is no permission', () => {
    const ids = differenceIds();
    for (const id of ['R01', 'S05', 'P05', 'COR-01', 'COR-125']) assert.ok(ids.has(id), id);
    assert.ok(!ids.has('Q-01'));
    for (const rule of require('./native-forms/acceptance/intended.json')) assert.ok(ids.has(rule.id), rule.id);
    const rules = [{id: 'S01', workflows: ['F01'], programs: ['old'], kinds: ['lost'], controls: 'left.*'}];
    const findings = [{check: 'reopened', control: 'leftFoot', kind: 'lost'}, {check: 'reopened', control: 'rightFoot', kind: 'lost'}, {check: 'reopened', control: 'leftFoot', kind: 'changed'}];
    const marked = applyIntended(findings, {workflow: 'F01', programs: ['old']}, rules);
    assert.deepEqual(marked.map(f => f.differenceId), ['S01', undefined, undefined]);
    const opposite = [{id: 'S01', workflows: ['F01'], programs: ['old'], evidence: 'run', expected: 'true', actual: 'false'}], tick = {check: 'reopened', control: 'a', kind: 'lost'};
    const under = (kind, expected) => applyIntended([{...tick, expected, actual: !expected}], {workflow: 'F01', programs: ['old'], kind}, opposite)[0].differenceId;
    assert.deepEqual([under('run', true), under('run', false), under('comparison', true)], ['S01', undefined, undefined]);
    assert.deepEqual(applyIntended(findings, {workflow: 'F02', programs: ['old']}, rules), findings);
    assert.equal(evidence.statusOf(marked, true), 'fail');
    assert.equal(evidence.statusOf(marked.slice(0, 1), true), 'pass');
    assert.equal(evidence.statusOf([], false), 'blocked');
});

/** A folder with the complete evidence of one small case, and a way to change one file of it. */
function store(t) {
    const root = fs.mkdtempSync(path.join(os.tmpdir(), 'nf-acceptance-'));
    t.after(() => fs.rmSync(root, {recursive: true}));
    const workflow = {id: 'F03', package: 'alpha'}, picture = path.join(root, 'alpha/ON/female/old/first.png');
    const base = {workflow: 'F03', region: 'ON', variant: 'female', program: 'old', started: 'a', finished: 'b', harness: 'h', build: {version: '1'}, settings: {sqlMode: ''}, findings: []};
    const saved = record(), pages = {form: {shown}};
    const expected = [];
    fs.mkdirSync(path.dirname(picture), {recursive: true});
    fs.writeFileSync(picture, 'picture');
    for (const scenario of ['inventory', 'first', 'second']) {
        expected.push({...base, scenario});
        evidence.write(root, workflow, {...base, scenario, status: 'pass', pages, record: {row: saved.row, children: [], digest: evidence.digest({row: saved.row, children: []})}}, scenario === 'first' ? [picture] : []);
    }
    const validate = () => evidence.validate(root, expected, {differenceIds: new Set(['S01'])});
    const change = (scenario, edit) => {
        const file = path.join(root, `alpha/ON/female/old/${scenario}.json`), json = JSON.parse(fs.readFileSync(file, 'utf8'));
        edit(json);
        fs.writeFileSync(file, JSON.stringify(json));
        return validate().problems.map(p => p.problem);
    };
    return {root, picture, expected, validate, change};
}

test('complete evidence validates and a missing case does not', t => {
    const {root, validate} = store(t);
    assert.deepEqual(validate().problems, []);
    assert.deepEqual(validate().totals, {expected: 3, missing: 0, pass: 3});
    fs.unlinkSync(path.join(root, 'alpha/ON/female/old/second.json'));
    assert.deepEqual(validate().problems, [{at: 'F03/ON/female/old/second', problem: 'required case is missing'}]);
});

test('the validator does not believe a status, an intention or a digest', t => {
    const {change, picture, validate} = store(t);
    const finding = {check: 'stored', control: 'note', kind: 'lost'};
    assert.deepEqual(change('first', e => { e.findings = [finding]; }), ['status is pass with 1 unexplained findings']);
    assert.deepEqual(change('first', e => { e.findings = [{...finding, intended: true}]; }), ['note: marked as intended without a difference id', 'status is pass with 1 unexplained findings']);
    assert.deepEqual(change('first', e => { e.findings = [{...finding, differenceId: 'X99'}]; }), ['difference X99 is in neither document']);
    assert.deepEqual(change('first', e => { e.findings = [{...finding, differenceId: 'S01'}]; }), []);
    assert.deepEqual(change('first', e => { e.record.row.weight = '9'; }), ['the saved row does not match its digest']);
    assert.deepEqual(change('first', e => { e.record.row.weight = '0.0'; }), []);
    fs.writeFileSync(picture, 'another picture');
    assert.deepEqual(validate().problems.map(p => p.problem), ['file first.png is missing or changed']);
});

test('an id that is registered later explains a finding on file without another run', t => {
    const root = fs.mkdtempSync(path.join(os.tmpdir(), 'nf-classify-')), at = path.join(root, 'blank.json');
    t.after(() => fs.rmSync(root, {recursive: true}));
    fs.writeFileSync(at, JSON.stringify({schema: evidence.SCHEMA, kind: 'run', workflow: 'F01', program: 'old', status: 'fail', findings: [{check: 'reopened', control: 'a', kind: 'lost'}]}));
    assert.equal(evidence.classify(root, findings => findings.map(f => ({...f, differenceId: 'S01'}))), 1);
    assert.deepEqual([JSON.parse(fs.readFileSync(at)).status, evidence.classify(root, findings => findings)], ['pass', 1]);
    assert.equal(JSON.parse(fs.readFileSync(at)).status, 'fail');
});

test('a pass needs a row, settings and a build; an absent form needs its reason and is never a pass', t => {
    const {change} = store(t);
    assert.deepEqual(change('second', e => { delete e.record; }), ['pass without the saved row']);
    assert.deepEqual(change('second', e => { e.status = 'absent'; }), ['absent without a reason', 'absent without the check that shows it']);
    assert.deepEqual(change('second', e => { e.reason = 'no table'; e.proof = 'SQL'; }), []);
    assert.deepEqual(change('first', e => { delete e.settings; }), ['pass without the settings of the installation']);
    assert.deepEqual(change('first', e => { e.settings = {sqlMode: ''}; e.build.version = '2'; }), ['evidence of several builds: 1, 2']);
});

test('the expected cases come from the worklist, not from the evidence', () => {
    const cases = expectedCases(select('F15,F04'), ['a', 'b'], undefined, new Map());
    const of = (workflow, region) => cases.filter(c => c.workflow === workflow && c.region === region).length;
    const each = inputs.SCENARIOS.length + 3;
    assert.deepEqual([of('F15', 'ON'), of('F15', 'BC'), of('F04', 'ON'), of('F04', 'BC')], [0, 2 * each, 4 * each, 4 * each]);
    const absent = new Map([['F15/BC/female/a/inventory', {status: 'absent'}]]);
    assert.equal(expectedCases(select('F15'), ['a', 'b'], 'BC', absent).length, 1 + each);
});

test('a control has the same name in every program', () => {
    const {originalNames} = require('./native-forms/acceptance/programs'), {WebProgram} = require('./native-forms/acceptance/web-program');
    const fields = {seen_2: {child: 'short', key: [5, 'seen']}, tick: {child: 'flags', key: ['tick']}, value_DMValue_: {column: 'DMValue'}, Section8Date: {column: 'Section8DATE'}};
    assert.deepEqual(originalNames({fields}), {seen_2: 'seen', tick: 'tick', value_DMValue_: 'value(DMValue)', Section8Date: 'Section8Date'});
    const spelled = WebProgram.prototype.names.call({db: {columns: () => ({ID: 'int(10)', Section8DATE: 'varchar(70)'})}}, {table: 'formFake'});
    assert.equal(spelled('Section8Date'), 'Section8DATE');
    assert.equal(spelled('submit'), undefined);
});

test('a tick that could not be taken away is excused only in the original', () => {
    const tick = {check: 'reopened', control: 'ar2_Autopsy', kind: 'different', expected: true, actual: false}, idOf = (f, programs, kind) => applyIntended([f], {workflow: 'F13', programs, kind})[0].differenceId;
    assert.equal(idOf({...tick, asTyped: true}, ['oscar19-5040', 'native-engine'], 'comparison'), 'COR-125');
    assert.equal(idOf({...tick, asTyped: false}, ['oscar19-5040', 'native-engine'], 'comparison'), undefined);
    const lost = {check: 'row', control: 'x', kind: 'different', expected: 'FAKE', actual: ''}, pair = [{id: 'COR-24', programs: ['old-vs-other'], was: 'typed', actual: 'null|'}];
    const idOfPair = finding => applyIntended([finding], {workflow: 'F14', programs: ['old', 'other', 'old-vs-other'], kind: 'comparison'}, pair)[0].differenceId;
    assert.equal(idOfPair({...lost, wasTyped: true}), 'COR-24');
    assert.equal(idOfPair({...lost, wasTyped: false, asTyped: true}), undefined);
    assert.equal(idOf({check: 'stored', control: 'ar2_Autopsy', kind: 'appeared', expected: false, actual: '1'}, ['native-engine'], 'run'), undefined);
});

test('a register outside the repository adds its ids and rules', t => {
    const folder = fs.mkdtempSync(path.join(os.tmpdir(), 'nf-register-')), [text, rules] = ['ids.md', 'rules.json'].map(name => path.join(folder, name));
    t.after(() => fs.rmSync(folder, {recursive: true}));
    fs.writeFileSync(text, '| RCOR-99 | FAKE |\n| RQ-98 | FAKE |\n');
    fs.writeFileSync(rules, JSON.stringify([{id: 'RCOR-99', workflows: ['F98'], programs: ['old']}]));
    addRegister({documents: [text], rules});
    assert.deepEqual(['RCOR-99', 'RQ-98', 'COR-01'].map(id => differenceIds().has(id)), [true, false, true]);
    assert.equal(applyIntended([{check: 'row', control: 'x'}], {workflow: 'F98', programs: ['old'], kind: 'run'})[0].differenceId, 'RCOR-99');
});

test('white space that a page adds to a text is a kind of its own', () => {
    const box = [{key: 'note', name: 'note', type: 'textarea'}];
    assert.equal(checks.checkShown('reopened', box, {note: 'FAKE'}, {note: ' FAKE '}).findings[0].kind, 'spaces');
    assert.equal(checks.checkShown('reopened', box, {note: ''}, {note: '  '}).findings[0].kind, 'spaces');
    assert.equal(checks.checkShown('reopened', box, {note: 'FAKE A'}, {note: 'FAKE  A'}).findings[0].kind, 'changed');
    assert.equal(checks.checkPrograms({reopened: {note: ' FAKE '}}, {reopened: {note: 'FAKE'}})[0].kind, 'spaces');
    assert.equal(checks.checkShown('reopened', box, {note: 'FAKE12'}, {note: '  FAKE'}).findings[0].kind, 'pushed-off');
    assert.equal(checks.checkShown('reopened', box, {note: 'FAKE12'}, {note: ' FAKE'}).findings[0].kind, 'changed', 'more is gone than the white space explains');
    assert.deepEqual(checks.checkPrograms({reopened: {note: ' FAKE 12345'}}, {reopened: {note: 'FAKE'}}).map(f => f.kind), ['shorter', 'spaces']);
});

test('a rule about words holds for every listed word and only for a whole list', () => {
    const rules = [{id: 'COR-43', programs: ['old'], words: '.*&à;%.*'}], idOf = actual => applyIntended([{check: 'print', kind: 'words-extra', actual}], {workflow: 'F01', programs: ['old']}, rules)[0].differenceId;
    const words = [{text: 'x&à;%'}, {text: '&à;%'}];
    assert.equal(idOf({count: 2, words}), 'COR-43');
    assert.equal(idOf({count: 3, words}), undefined);
    assert.equal(idOf({count: 3, words: [...words, {text: 'FAKE'}]}), undefined);
    assert.equal(idOf('another finding'), undefined);
});

test('a visit is right only when the last record, the opened page and the paper all hold what was entered', () => {
    const {judge, judgeAgain} = require('./native-forms/acceptance/visits'), kinds = (visit, seen) => judge(visit, seen).map(f => `${f.kind} ${f.control}`);
    const visit = {stored: {'2/name': 'FAKE C', status: true, reserve: false, weight: ''}, shown: {p2: {name: 'FAKE C'}}, paper: ['FAKE C'], notOnPaper: ['FAKE A']};
    const right = {saves: [{id: 1}], stored: {'2/name': 'FAKE C', status: 'X', reserve: null, weight: null}, shown: {p2: {name: 'FAKE C'}}, paper: {'FAKE C': true, 'FAKE A': false}};
    assert.deepEqual(judge(visit, right), []);
    assert.deepEqual(kinds(visit, {...right, stored: {'2/name': 'FAKE A', status: null, reserve: '1', weight: '0'}}), ['stored 2/name', 'stored status', 'stored reserve', 'stored weight']);
    assert.deepEqual(kinds(visit, {...right, shown: {p2: {name: ''}}, paper: {'FAKE C': false, 'FAKE A': true}}), ['shown name', 'missing-on-paper form', 'still-on-paper form']);
    assert.deepEqual(kinds(visit, {saves: [{id: null}], refusal: 'nothing was stored'}), ['not-saved form'], 'a refused save is never a pass');
    const all = [{...visit, workflow: 'F01', name: 'x'}], kept = {workflow: 'F01', scenario: 'visit-x', visit: right};
    assert.deepEqual(judgeAgain(kept, all), []);
    assert.equal(judgeAgain({...kept, visit: {...right, paper: {}}}, all), null, 'words that nobody looked for cannot be judged');
});

test('every fixed visit has steps, an expectation and a number of the documents or a review', () => {
    const VISITS = require('./native-forms/acceptance/visits.json'), ids = differenceIds(), forms = new Set(workflows().map(w => w.id));
    for (const v of VISITS) {
        assert.ok(forms.has(v.workflow) && v.steps.length && (v.stored || v.shown || v.paper), v.name);
        assert.ok(ids.has(v.about) || /^round \d/.test(v.about) || ['COR-190', 'COR-191'].includes(v.about), `${v.name}: ${v.about}`);
    }
    assert.equal(new Set(VISITS.map(v => `${v.workflow}/${v.name}`)).size, VISITS.length);
});

test('a visit goes on with the record that the step before stored and stops at a refused save', async () => {
    const {run} = require('./native-forms/acceptance/visits'), done = [], rows = [];
    const program = {
        open: async (workflow, patient, {record, page}) => ({
            fill: async values => done.push(['set', record, page, values]), type: async (control, text) => done.push(['type', record, page, control, text]), close: async () => {},
            state: async () => ({name: 'FAKE B'}), save: async () => rows.length < 2 ? {id: rows.push({name: 'FAKE B'})} : {id: null, dialogs: ['alert: no']}}),
        savedRow: (workflow, id) => ({row: rows[id - 1]})};
    const print = async () => ({prints: [{page: 'p1'}], documents: [[{text: 'FAKE'}, {text: 'B'}]]});
    const visit = {name: 'x', steps: [{page: 'p1', type: {name: 'FAKE A'}, set: {tick: true}}, {page: 'p1', type: {name: 'FAKE B'}}], stored: {name: 'FAKE B'}, shown: {p1: {name: 'FAKE B'}}, paper: ['FAKE B'], notOnPaper: ['FAKE A']};
    const result = await run(program, {}, 1, visit, print);
    assert.deepEqual(result.findings, []);
    assert.deepEqual(done, [['set', 0, 'p1', {tick: true}], ['type', 0, 'p1', 'name', 'FAKE A'], ['type', 1, 'p1', 'name', 'FAKE B']]);
    assert.deepEqual((await run(program, {}, 1, visit, print)).findings.map(f => [f.kind, f.actual]), [['not-saved', 'alert: no']]);
});

test('isoDate rejects impossible calendar dates and difference compares numbers without IEEE-754 loss or whitespace coercion', () => {
    assert.equal(checks.isoDate('2024-02-29'), '2024-02-29');
    assert.equal(checks.isoDate('2026-02-29'), null);
    assert.equal(checks.isoDate('2026-02-30'), null);
    assert.equal(checks.isoDate('2026-13-01'), null);
    assert.equal(checks.difference({type: 'text'}, '12345678901234567890', 'bigint(20)', '12345678901234567891'), 'changed');
    assert.equal(checks.difference({type: 'text'}, '12345678901234567890', 'bigint(20)', '12345678901234567890'), null);
    assert.equal(checks.difference({type: 'text'}, 'Infinity', 'decimal(10,2)', 'Infinity'), null);
    assert.equal(checks.difference({type: 'text'}, '0x10', 'int(10)', '16'), 'changed');
    assert.equal(checks.difference({type: 'text'}, '', 'varchar(10)', '   '), 'appeared');
    assert.equal(checks.difference({type: 'text'}, '   ', 'varchar(10)', null), 'lost');
});

test('runner closes views on errors and stops enter() once input kinds are exhausted', async t => {
    const root = fs.mkdtempSync(path.join(os.tmpdir(), 'nf-runner-'));
    t.after(() => fs.rmSync(root, {recursive: true}));
    let closed = 0;
    const runner = new Runner({
        program: {id: 'x', region: 'ON', absent: () => null, noise: () => [], open: async () => ({
            controls: async () => { throw new Error('boom'); },
            close: async () => { closed++; }
        })},
        root, tables: () => [{columns: {a: 'varchar(10)'}}], print: false
    });
    await assert.rejects(() => runner.plan({id: 'F99', package: 'fake', label: 'Fake', wave: 'A'}, 'female', 1), /boom/);
    assert.equal(closed, 1);

    let attempts = 0;
    const rejectingView = {
        controls: async () => [{key: 'a', name: 'a', type: 'text', order: 0}],
        fill: async () => ({}),
        state: async () => ({a: 'x'}),
        save: async () => { attempts++; return {id: null, focused: 'a', dialogs: ['alert: bad']}; }
    };
    runner.begin({id: 'F99', package: 'fake', label: 'Fake', wave: 'A'}, 'female', 1);
    runner.controls = {form: [{key: 'a', name: 'a', type: 'text', order: 0}]};
    const entry = await runner.enter(rejectingView, 'first', 'form');
    assert.ok(attempts < 10, 'enter() must stop once candidate kinds are exhausted instead of spinning 25 turns, got ' + attempts);
    assert.equal(entry.saved.id, null);
});

test('acceptance CLI entrypoint reports usage errors cleanly and page-agent.js parses without syntax errors', t => {
    const {spawnSync} = require('node:child_process');
    const runScript = path.join(__dirname, 'native-forms/acceptance/run.js');
    const pageAgent = path.join(__dirname, 'native-forms/acceptance/page-agent.js');

    const syntax = spawnSync(process.execPath, ['--check', pageAgent], {encoding: 'utf8'});
    assert.ifError(syntax.error);
    assert.equal(syntax.status, 0, syntax.stderr);

    const env = {...process.env};
    delete env.NF_ACCEPTANCE_CONFIG;
    const missingConfig = spawnSync(process.execPath, [runScript, 'summary'], {encoding: 'utf8', env});
    assert.ifError(missingConfig.error);
    assert.equal(missingConfig.status, 2);
    assert.match(missingConfig.stderr, /NF_ACCEPTANCE_CONFIG/);

    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'nf-acceptance-cli-'));
    t.after(() => fs.rmSync(dir, {recursive: true, force: true}));
    const configPath = path.join(dir, 'config.json');
    fs.writeFileSync(configPath, JSON.stringify({evidence: path.join(dir, 'evidence'), programs: {}}));
    const unknownVerb = spawnSync(process.execPath, [runScript, 'unknown-verb'], {
        encoding: 'utf8',
        env: {...env, NF_ACCEPTANCE_CONFIG: configPath}
    });
    assert.ifError(unknownVerb.error);
    assert.equal(unknownVerb.status, 2);
    assert.match(unknownVerb.stderr, /Acceptance harness/);
});

test('the acceptance browser opens registered forms only at the configured local installation', async () => {
    const {createProgram} = require('./native-forms/acceptance/programs');
    const setup = url => createProgram('original', {programs: {original: {
        adapter: 'oscar19', provider: 1, regions: {ON: {url, database: {name: 'fake'}}}
    }}}, 'ON');
    assert.throws(() => setup('file://127.0.0.1/forms'), /local HTTP/);
    assert.throws(() => setup('https://example.invalid/forms'), /local HTTP/);
    const program = setup('http://127.0.0.1:8080/oscar');
    let opened = 0, destination;
    program.context = {newPage: async () => {
        opened++;
        return {
            on() {}, async goto(url) { destination = new URL(url); return {status: () => 200}; },
            waitForLoadState: async () => {}, url: () => destination.href
        };
    }};
    program.names = () => name => name;
    for (const v of ['http://127.0.0.1:9090/form', 'https://example.invalid/form', 'file:///form']) {
        program.registered = () => ({v});
        await assert.rejects(program.open({}, 5), /outside the configured installation/);
    }
    assert.equal(opened, 0);
    program.registered = () => ({v: '../form/visit.jsp?demographic_no='});
    await program.open({}, 5);
    assert.equal(opened, 1);
    assert.equal(destination.pathname, '/oscar/form/visit.jsp');
    assert.equal(destination.searchParams.get('demographic_no'), '5');
});

