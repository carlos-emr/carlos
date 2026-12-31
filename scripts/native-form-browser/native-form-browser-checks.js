/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

/*
 * Browser tests of the native form runtime with two invented forms and a small backend.
 *
 *   node --test scripts/native-form-browser/native-form-browser-checks.js
 *
 * To include the separately licensed Rourke 2009, 2017 and 2020 layouts and unit switches:
 *   ROURKE_AUTHORING=../carlos-forms-rourke/authoring node --test --test-name-pattern='completed calendar ages' scripts/native-form-browser/native-form-browser-checks.js
 *
 * Needs Playwright with Chromium. CARLOS, Tomcat and a database are not needed.
 */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const {after, afterEach, before, describe, it} = require('node:test');
const {chromium} = require('playwright');
const {pageData, start} = require('./server.js');

const directory = name => path.join(__dirname, 'forms', name);
/** The example that the guide for authors goes with. */
const VISIT = path.join(__dirname, '../../src/test/resources/native-forms/samples/authoring/visit-check');
const EPISODE = path.join(__dirname, '../../src/test/resources/native-forms/samples/authoring/episode-note');
const EARLIER = {state: 'ok', rows: [{date: '2026-01-02', value: '30'}, {date: '2026-02-02', value: '55'}], message: null};
const DRAG = {state: 'ok', rows: [{value: '3'}], message: null};
const KITE = {results: {earlier: EARLIER, drag: DRAG}, types: {results: {earlier: {date: 'date'}, drag: {value: 'decimal'}}}};

let server;
let backend;
let browser;
let context;
let faults;

before(async () => {
    server = await start();
    ({backend} = server);
    browser = await chromium.launch();
});
after(async () => {
    await browser?.close();
    await server?.stop();
});
afterEach(async () => {
    await context?.close();
    context = null;
    const refused = backend.faults;
    backend.reset();
    assert.deepEqual(faults ?? [], [], 'nothing may be reported in the console');
    assert.deepEqual(refused, [], 'the page may send nothing that CARLOS refuses as wrong');
});

async function openData(data, {assets, viewport = {width: 1200, height: 900}} = {}) {
    faults = [];
    context = await browser.newContext({viewport, acceptDownloads: true});
    context.setDefaultTimeout(5000);
    const page = await context.newPage();
    page.on('pageerror', error => faults.push(error.message));
    page.on('console', message => { if (message.type() === 'error' && !/Failed to load resource/.test(message.text())) faults.push(message.text()); });
    await page.goto(server.origin + backend.add(data, {assets}));
    await page.waitForSelector('#native-form[data-state]');
    return page;
}

const open = async (name, options) => openData(pageData(directory(name), options), {assets: directory(name)});
const openWalk = options => open('river-walk', options);
const openKite = options => open('kite-club', {...KITE, ...options});

const field = (page, item) => page.locator(`#native-form [data-item="${item}"]`).first();
/** Ids of the pages of the form that can be seen. */
const visible = page => page.evaluate(() => [...document.querySelectorAll('.nf-page')].filter(section => section.offsetParent).map(section => section.dataset.page));
const button = (page, name) => page.getByRole('button', {name, exact: true}).first();
const dialog = page => page.locator('dialog.nf-dialog[open]');
const answer = async (page, name) => {
    const opened = await dialog(page).last().elementHandle();
    await dialog(page).last().getByRole('button', {name, exact: true}).click();
    await opened.waitForElementState('hidden');
    // Allow the dialog's close Promise continuation (commands queue, isAsking guard, owner.end, synchronous assign) to settle.
    if (!page.isClosed()) await page.evaluate(() => new Promise(resolve => setTimeout(resolve, 0))).catch(() => {});
};
const state = page => page.locator('.nf-state');
const waitForState = (page, text) => page.waitForFunction(wanted => document.querySelector('.nf-state')?.textContent.includes(wanted), text);
const saved = page => waitForState(page, 'Saved at').catch(error => {
    // What CARLOS would have refused says more than that nothing was saved.
    throw backend.faults.length ? new Error('Not saved: ' + backend.faults.join('; '), {cause: error}) : error;
});
const fill = async (page, answers) => { for (const [item, text] of Object.entries(answers)) await field(page, item).fill(text); };
/** Enters several answers in one moment, so that nothing that runs on a timer can come between them. */
const fillAtOnce = (page, answers) => page.evaluate(all => {
    for (const [item, text] of Object.entries(all)) {
        const input = document.querySelector(`#native-form [data-item="${item}"]`);
        input.value = text;
        for (const type of ['input', 'change']) input.dispatchEvent(new Event(type, {bubbles: true}));
    }
}, answers);
/** Description of a control as a screen reader gives it. */
const description = async (page, item) => field(page, item).evaluate(control => (control.getAttribute('aria-describedby') ?? '').split(' ').filter(Boolean)
    .map(id => document.getElementById(id)?.textContent ?? 'MISSING ' + id).join(' '));
const errorOf = async (page, item) => await field(page, item).getAttribute('aria-invalid') === 'true' ? description(page, item) : null;
const focused = page => page.evaluate(() => document.activeElement?.dataset?.item ?? document.activeElement?.textContent);

/** Waits until the assertions hold: closing a dialog or running a command takes a moment. */
async function eventually(check, patience = 3000) {
    for (const end = Date.now() + patience; ; await new Promise(resolve => { setTimeout(resolve, 20); })) {
        try {
            return await check();
        } catch (error) {
            if (Date.now() > end) throw error;
        }
    }
}
const eventualValue = (page, item, text) => eventually(async () => assert.equal(await field(page, item).inputValue(), text));
/** A dialog that closes gives the focus back to its button first, and only then the page moves it to the question. */
const eventualFocus = (page, item, why) => eventually(async () => assert.equal(await focused(page), item, why));

/** Fills what the first form wants before it can be completed. */
async function completeWalk(page) {
    await fill(page, {walkDate: '14/06/2026', distance: '10', hours: '4'});
    await page.getByLabel('Low boots').check();
}

describe('questions and controls', () => {
    it('shows a generated form with labels, tabs and the standard buttons', async () => {
        const page = await openWalk();
        assert.equal(await page.getAttribute('#native-form', 'data-state'), 'open');
        await page.getByRole('heading', {name: 'FAKE river walk'}).waitFor();
        assert.deepEqual(await page.getByRole('tab').allTextContents(), ['Walk', 'Birds', 'Notes', 'All']);
        assert.deepEqual(await page.locator('.nf-actions button').allTextContents(), ['Save', 'Save and exit', 'Print', 'Exit']);
        for (const label of ['Date of the walk', 'Guide', 'Distance in km', 'Hours', 'Where did it rain?', 'Path', 'Start time', 'Path is marked'])
            assert.equal(await page.getByLabel(label, {exact: true}).count(), 1, label);
        assert.equal(await page.getByRole('radio', {name: 'Yes'}).count(), 1);
        assert.equal(await field(page, 'walkDate').getAttribute('aria-required'), 'true');
        assert.equal(await state(page).textContent(), '');
        const names = await page.evaluate(() => [...document.querySelectorAll('#native-form :is(input, select, textarea, button):not([type=hidden])')]
            .filter(control => !control.labels?.length && !control.getAttribute('aria-label') && !control.textContent.trim()).map(control => control.outerHTML));
        assert.deepEqual(names, [], 'every control has a name');
    });

    it('calls a control by its question when its label has no words, whatever else is in it', async () => {
        const data = pageData(directory('river-walk'));
        const label = (item, ...items) => ({kind: 'element', tag: 'label', for: item, items});
        data.layout.pages[0].items = [label('marked', ' ', {kind: 'field', item: 'marked'}, ' '), label('path', {kind: 'field', item: 'path'}), {kind: 'element', tag: 'p', items: [label('guide'), {kind: 'field', item: 'guide'}]},
            label('hours', 'FAKE time ', {kind: 'field', item: 'hours'}), {kind: 'element', tag: 'p', items: [label('distance', 'FAKE way'), {kind: 'field', item: 'distance'}]}];
        const page = await openData(data);
        const {marked, path: way, guide} = data.questions;
        for (const [role, name] of [['checkbox', marked.text], ['combobox', way.text], ['combobox', guide.text], ['textbox', 'FAKE time'], ['textbox', 'FAKE way']])
            assert.equal(await page.getByRole(role, {name, exact: true}).count(), 1, name);
    });

    it('shows markup in labels, wordings, mirrors and answers as the plain text that it is', async () => {
        const marked = place => `FAKE ${place} <b>bold</b><img src="nowhere" onerror="document.body.dataset.ran = 'yes'">`;
        const data = pageData(directory('kite-club'), {...KITE, record: {id: '7', isNew: false, page: 'crew'},
            answers: {values: {judge: ['VALUE', marked('answer')], legacy: ['VALUE', marked('hidden answer')]}, rows: {}}});
        Object.assign(data.messages, {'form.engine.action.print': marked('wording'), marked: marked('message') + ' {who}'});
        data.questions.legacy.text = marked('question');
        data.layout.pages[1].items.push(marked('text'), {kind: 'text', text: {text: 'marked', with: {who: {item: 'judge'}}}}, {kind: 'mirror', item: 'judge'},
            {kind: 'button', command: 'print'}, {kind: 'button', command: 'about', label: marked('label')}, {kind: 'button', command: 'about', label: {text: 'marked', with: {who: {item: 'judge'}}}});
        data.behaviour.commands.about.steps[0].title = marked('title');
        const page = await openData(data, {assets: directory('kite-club')});
        await button(page, marked('label')).click();
        const texts = [await page.locator('body').textContent(), ...await page.locator('#native-form [data-item=judge]').evaluateAll(controls => controls.map(control => control.value ?? control.textContent))];
        for (const place of ['wording', 'message', 'question', 'text', 'label', 'title', 'hidden answer', 'answer'])
            assert.ok(texts.some(text => text.includes(marked(place))), place);
        assert.equal(texts.slice(1).filter(text => text === marked('answer')).length, 2, 'the field and its mirror');
        assert.equal(await page.locator('[src=nowhere]').count(), 0);
        assert.equal(await page.locator('body[data-ran]').count(), 0);
    });

    it('writes a month into a text when the package wants no full date, and opens the calendar there', async () => {
        const data = pageData(directory('kite-club'), KITE);
        data.layout.controls.looseDate.date.writes = 'MMM yyyy';
        const page = await openData(data, {assets: directory('kite-club')});
        const open = () => page.locator('.nf-calendar-button').and(page.locator('[data-item=looseDate] ~ *')).click();
        const month = async () => [await dialog(page).getByLabel('Month', {exact: true}).inputValue(), await dialog(page).getByLabel('Year', {exact: true}).inputValue()];
        await fill(page, {looseDate: 'spring 2001'});
        await open();
        assert.equal((await month())[1], data.clinic.today.slice(0, 4), 'a text that names no month opens today');
        await answer(page, 'Cancel');
        await fill(page, {looseDate: 'mar 2001'});
        await open();
        assert.deepEqual(await month(), ['2', '2001']);
        await dialog(page).locator('[data-date="2001-03-15"]').click();
        await eventualValue(page, 'looseDate', 'Mar 2001');
        await open();
        await answer(page, 'Clear');
        await eventualValue(page, 'looseDate', '');
    });

    it('reads dates in the order of the question and says what is wrong', async () => {
        const page = await openWalk();
        await fill(page, {walkDate: '31/02/2026'});
        await field(page, 'walkDate').blur();
        assert.match(await errorOf(page, 'walkDate'), /date/i);
        await fill(page, {walkDate: '16/06/2026'});
        await field(page, 'walkDate').blur();
        assert.match(await errorOf(page, 'walkDate'), /The walk is in the future\./);
        await fill(page, {walkDate: '5/6/2026'});
        await field(page, 'walkDate').blur();
        assert.equal(await errorOf(page, 'walkDate'), null);
        assert.equal(await field(page, 'walkDate').inputValue(), '05/06/2026');
        await button(page, 'Save').click();
        await saved(page);
        assert.deepEqual(backend.bodies('nativeSave')[0].set, {walkDate: '2026-06-05'});
    });

    it('checks numbers and times, and calculates while typing', async () => {
        const page = await openWalk();
        await fill(page, {distance: '7,5'});
        await field(page, 'distance').blur();
        assert.match(await errorOf(page, 'distance'), /number/i);
        for (const wrong of ['61', '-1', '1.25', '100']) {
            await fill(page, {distance: wrong});
            await field(page, 'distance').blur();
            assert.notEqual(await errorOf(page, 'distance'), null, wrong);
        }
        await fill(page, {distance: '10', hours: '4'});
        assert.equal(await field(page, 'speed').textContent(), '2.5');
        await fill(page, {hours: ''});
        assert.equal(await field(page, 'speed').textContent(), '');
        await fill(page, {startTime: '0930'});
        await field(page, 'startTime').blur();
        assert.equal(await field(page, 'startTime').inputValue(), '09:30');
        await fill(page, {startTime: '25:00'});
        await field(page, 'startTime').blur();
        assert.notEqual(await errorOf(page, 'startTime'), null);
    });

    it('has one answer behind a question and its editable mirror, whichever of them is used', async () => {
        const data = pageData(directory('kite-club'), KITE);
        const [{items}] = data.layout.pages;
        items.push(...['line1', 'remark', 'tail'].flatMap(item => [{kind: 'field', item}, {kind: 'mirror', item, editable: true}]));
        const page = await openData(data, {assets: directory('kite-club')});
        const places = item => page.locator(`#native-form .nf-page`).first().locator(`:is(input, textarea)[data-item="${item}"]`);
        const values = item => places(item).evaluateAll(all => all.map(input => input.type === 'checkbox' ? input.checked : input.value));
        for (const item of ['line1', 'remark']) {
            const count = await places(item).count();
            assert.ok(count >= 2, item);
            for (let index = 0; index < count; index++) {
                await places(item).nth(index).fill('FAKE ' + index);
                assert.deepEqual(await values(item), Array(count).fill('FAKE ' + index), item);
            }
        }
        const count = await places('tail').count();
        for (const [index, isTicked] of [[count - 1, true], [0, false], [count - 1, true]]) {
            await places('tail').nth(index).setChecked(isTicked);
            assert.deepEqual(await values('tail'), Array(count).fill(isTicked));
        }
        await button(page, 'Save').click();
        await saved(page);
        const [{set}] = backend.bodies('nativeSave');
        const last = async item => 'FAKE ' + (await places(item).count() - 1);
        assert.deepEqual([set.line1, set.remark, set.tail], [await last('line1'), await last('remark'), true]);
    });

    it('gives back what a condition cleared, also what was typed and is no answer yet', async () => {
        const data = pageData(directory('river-walk'), {answers: {values: {wet: ['VALUE', 'true'], guide: ['VALUE', 'FAKE A']}, rows: {}}});
        data.behaviour.dependencies = [{items: ['guide', 'hours', 'startTime'], when: {item: 'wet'}, effect: 'enable', otherwise: 'clear'}];
        const page = await openData(data, {assets: directory('river-walk')});
        const values = () => Promise.all(['guide', 'hours', 'startTime'].map(item => field(page, item).inputValue()));
        await fill(page, {guide: 'FAKE typed', hours: '1.5', startTime: '99:99'});
        await field(page, 'startTime').blur();
        await page.getByRole('radio', {name: 'No', exact: true}).check();
        await eventually(async () => assert.deepEqual(await values(), ['', '', '']));
        assert.equal(await field(page, 'startTime').getAttribute('aria-invalid'), null);
        assert.equal(await page.locator('.nf-error').count(), 0);
        await page.getByRole('radio', {name: 'Yes', exact: true}).check();
        await eventually(async () => assert.deepEqual(await values(), ['FAKE typed', '1.5', '99:99']));
        await eventually(async () => {
            assert.equal(await field(page, 'startTime').getAttribute('aria-invalid'), 'true', 'it is still no time');
            assert.equal(await page.locator('.nf-error').count(), 1);
        });
        // A tick that is set again by mistake must not bring old answers unnoticed.
        const told = page.locator('[data-notice=returned]');
        assert.match(await told.textContent(), /These earlier answers are shown again.*: .+; .+; .+/);
        assert.equal(await page.locator('.nf-returned', {hasText: 'Entered before, shown again'}).count(), 3);
        await fill(page, {startTime: '08:30'});
        await eventually(async () => assert.equal(await page.locator('.nf-returned').count(), 2, 'this one is a new answer'));
        await button(page, 'Save').click();
        await saved(page);
        assert.deepEqual([await told.count(), await page.locator('.nf-returned').count()], [0, 0]);
    });

    it('shows beside a date the text that is stored for it, until the question has another answer in the record', async () => {
        const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false}, answers: {values: {walkDate: ['VALUE', '2026-06-01']}, rows: {}}});
        data.storedTexts = {walkDate: '1/6/2026'};
        const page = await openData(data);
        const remarks = () => page.locator('.nf-remark').allTextContents();
        const type = async text => { await fill(page, {walkDate: text}); await field(page, 'walkDate').blur(); };
        assert.deepEqual(await remarks(), ['Stored: 1/6/2026']);
        assert.match(await description(page, 'walkDate'), /Stored: 1\/6\/2026/);
        const shown = await field(page, 'walkDate').inputValue();
        await type(shown.replace('01', '02'));
        assert.deepEqual(await remarks(), []);
        await type(shown);
        assert.deepEqual(await remarks(), ['Stored: 1/6/2026'], 'the same day is no other answer');
        await fill(page, {guide: 'FAKE guide'});
        await button(page, 'Save').click();
        await saved(page);
        assert.deepEqual([backend.bodies('nativeSave')[0].set, await remarks()], [{guide: 'FAKE guide'}, ['Stored: 1/6/2026']]);
        await type(shown.replace('01', '02'));
        await button(page, 'Save').click();
        await eventually(async () => assert.equal(backend.bodies('nativeSave').length, 2));
        await saved(page);
        await type(shown);
        assert.deepEqual(await remarks(), [], 'the record has the other form no more');
    });

    it('keeps the line breaks of a stored answer to a question of one line', async () => {
        const stored = 'FAKE A\rB\nC\r\nD';
        const page = await openWalk({answers: {values: {guide: ['VALUE', stored]}, rows: {}}});
        const box = field(page, 'guide');
        assert.deepEqual(await box.evaluate(input => [input.tagName, input.value]), ['TEXTAREA', 'FAKE A\nB\nC\nD']);
        await box.press('Control+End');
        await box.press('x');
        assert.equal(await state(page).textContent(), 'Unsaved changes');
        await box.press('Backspace');
        await eventually(async () => assert.equal(await state(page).textContent(), ''));
    });

    it('counts at an editable mirror on another page as at the question itself, and neither cuts nor sends a stored text over the limit that nobody touched', async () => {
        const stored = 'FAKE ' + 'x'.repeat(40);
        const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false}, answers: {values: {wet: ['VALUE', 'true'], rain: ['VALUE', stored]}, rows: {}}});
        data.layout.pages[1].items.push({kind: 'mirror', item: 'rain', editable: true});
        const page = await openData(data);
        const boxes = page.locator('#native-form [data-item="rain"]');
        const counters = () => page.locator('.nf-counter').evaluateAll(all => all.map(({textContent, classList}) => [textContent, classList.contains('nf-over')]));
        const both = (text, isOver) => eventually(async () => assert.deepEqual(await counters(), [[text, isOver], [text, isOver]]));
        await both('45 of 30 · 2 of 2', true);
        assert.deepEqual([await boxes.evaluateAll(all => all.map(({value}) => value)), await state(page).textContent()], [[stored, stored], '']);
        await fill(page, {guide: 'FAKE guide'});
        await button(page, 'Save').click();
        await saved(page);
        assert.deepEqual(backend.bodies('nativeSave')[0].set, {guide: 'FAKE guide'});

        await page.getByRole('tab', {name: 'Birds'}).click();
        const mirror = boxes.nth(1);
        await mirror.fill('FAKE short');
        await both('10 of 30 · 1 of 2', false);
        const long = 'FAKE ' + 'y'.repeat(60);
        await mirror.fill(long);
        await both('65 of 30 · 2 of 2', true);
        assert.equal(await boxes.first().inputValue(), long);
        await button(page, 'Save').click();
        await eventually(async () => assert.equal(backend.bodies('nativeSave').length, 2));
        assert.deepEqual(backend.bodies('nativeSave')[1].set, {rain: long});
    });

    it('follows conditions, choices, mirrored answers and copies', async () => {
        const page = await openWalk();
        assert.equal(await field(page, 'rain').isDisabled(), true);
        await page.getByRole('radio', {name: 'Yes'}).check();
        assert.equal(await field(page, 'rain').isDisabled(), false);
        await fill(page, {rain: 'one\ntwo\nthree\nfour'});
        assert.match(await description(page, 'rain'), /18 of 30/);
        assert.equal(await page.locator('.nf-counter.nf-over').count(), 1, 'more lines than fit');
        const [low, high] = [page.getByLabel('Low boots'), page.getByLabel('High boots')];
        await low.check();
        await high.check();
        assert.deepEqual([await low.isChecked(), await high.isChecked()], [false, true]);
        await page.waitForTimeout(600);
        await high.click();
        assert.equal(await high.isChecked(), false, 'a second click takes the answer back');
        await low.focus();
        await page.keyboard.press('Space');
        assert.equal(await low.isChecked(), true);
        await page.keyboard.press('Delete');
        assert.equal(await low.isChecked(), false);
        await page.getByLabel('Path is marked', {exact: true}).check();
        assert.equal(await page.getByLabel('Path is marked (summary)').isChecked(), true);
        await page.getByRole('tab', {name: 'Notes'}).click();
        assert.equal(await field(page, 'extra').isVisible(), false);
        await field(page, 'weather').selectOption('3');
        await fill(page, {extra: 'soaked', homeTown: 'FAKE Town'});
        await field(page, 'sameTown').check();
        assert.equal(await field(page, 'walkTown').inputValue(), 'FAKE Town');
        assert.equal(await field(page, 'walkTown').isEditable(), false);
        await field(page, 'weather').selectOption('1');
        await field(page, 'sealed').check();
        assert.equal(await field(page, 'summary').isEditable(), false);
        await button(page, 'Save').click();
        await saved(page);
        const [{set}] = backend.bodies('nativeSave');
        assert.deepEqual(set, {wet: true, rain: 'one\ntwo\nthree\nfour', marked: true, markedAgain: true, weather: '1', homeTown: 'FAKE Town', sameTown: true, walkTown: 'FAKE Town', sealed: true});
    });

    it('shows the answer in every mirror of a question with buttons', async () => {
        const data = pageData(directory('river-walk'));
        const [{items}] = data.layout.pages;
        const mirror = (id, more = {}) => ({kind: 'element', tag: 'p', attributes: {title: id}, items: more.items ?? [{kind: 'mirror', item: 'wet', editable: true}]});
        const apart = id => mirror(id, {items: ['yes', 'no'].flatMap(option => [{kind: 'mirror', item: 'wet', option, editable: true}, ' ' + option + ' '])});
        items.push(mirror('one'), mirror('two'), apart('three'), apart('four'));
        const page = await openData(data);
        const PLACES = ['one', 'two', 'three', 'four'];
        const buttons = id => page.locator(`p[title="${id}"] input[type=radio]`);
        const ticks = id => buttons(id).evaluateAll(all => all.map(({checked}) => checked));
        await page.locator('input[type=radio][data-item="wet"]').first().check();
        for (const id of PLACES) assert.deepEqual(await ticks(id), [true, false], id);
        for (const from of PLACES) for (const index of [1, 0]) {
            await buttons(from).nth(index).check();
            for (const id of PLACES) assert.deepEqual(await ticks(id), [index === 0, index === 1], `${id} after ${from}`);
        }
        // The two buttons of one place are one stop for the keyboard, and the arrow keys stay in it.
        await buttons('three').first().focus();
        await page.keyboard.press('ArrowRight');
        assert.equal(await buttons('three').nth(1).evaluate(input => input === document.activeElement), true);
        assert.deepEqual(await ticks('four'), [false, true]);
    });

    describe('two answers of a record that exclude each other', () => {
        const BOOTS = ['bootsNone', 'bootsLow', 'bootsHigh'];
        const ticks = page => page.evaluate(items => items.filter(item => {
            const all = [...document.querySelectorAll(`#native-form [data-item="${item}"]`)].map(({checked}) => checked);
            if (new Set(all).size !== 1) throw new Error('The places of ' + item + ' differ');
            return all[0];
        }), BOOTS);
        /** Every question stands on the page and again in a mirror, and its package can choose for the clinician. */
        const both = (commands = {}) => {
            const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false}, answers: {values: {bootsLow: ['VALUE', 'true'], bootsHigh: ['VALUE', 'true']}, rows: {}}});
            data.layout.pages[0].items.push(...BOOTS.map(item => ({kind: 'mirror', item, editable: true})), {kind: 'button', command: 'low', label: 'FAKE low'});
            data.behaviour.commands = {...data.behaviour.commands, low: {steps: [{do: 'assign', assign: [{item: 'bootsLow', value: true}]}], ...commands}};
            return data;
        };

        it('are both marked, also after the opening of the package chose one of them again', async () => {
            const data = both();
            data.behaviour.events = [...data.behaviour.events ?? [], {on: 'open', command: 'low'}];
            const page = await openData(data);
            assert.deepEqual(await ticks(page), ['bootsLow', 'bootsHigh']);
            assert.equal(await state(page).textContent(), '', 'nothing is changed by opening the record');
            await fill(page, {guide: 'FAKE'});
            assert.deepEqual(await ticks(page), ['bootsLow', 'bootsHigh']);
        });

        const ways = {
            'a click on the first mark': page => field(page, 'bootsLow').click(),
            'the space bar at the first mark': async page => { await field(page, 'bootsLow').focus(); await page.keyboard.press('Space'); },
            'a click on the mark of its mirror': page => page.locator('#native-form [data-item="bootsLow"]').last().click(),
            'a double click': page => field(page, 'bootsLow').dblclick(),
            'a command': page => button(page, 'FAKE low').click()
        };
        for (const [way, choose] of Object.entries(ways)) it('are one after ' + way, async () => {
            const page = await openData(both());
            await choose(page);
            await eventually(async () => assert.deepEqual(await ticks(page), ['bootsLow']));
            await button(page, 'Save').click();
            await saved(page);
            assert.deepEqual(backend.bodies('nativeSave')[0].set, {bootsHigh: false});
            // From now on they are one group again, for the browser and for the keyboard.
            await field(page, 'bootsLow').focus();
            await page.keyboard.press('ArrowRight');
            assert.deepEqual(await ticks(page), ['bootsHigh']);
        });

        it('are both on paper, which says that they exclude each other', async () => {
            const page = await openData(both());
            const print = async isChanged => {
                await page.evaluate(() => { window.print = () => { dispatchEvent(new Event('beforeprint')); document.body.dataset.printed = 'yes'; }; delete document.body.dataset.printed; });
                await button(page, 'Print').click();
                if (isChanged) await answer(page, 'Print without saving');
                await page.waitForSelector('body[data-printed]');
                await page.emulateMedia({media: 'print'});
                return page.locator('.nf-print-list:visible', {hasText: 'exclude each other'}).locator('li').allTextContents();
            };
            assert.deepEqual(await print(), ['Low boots, High boots']);
            assert.deepEqual(await ticks(page), ['bootsLow', 'bootsHigh']);
            await page.emulateMedia({media: 'screen'});
            await page.evaluate(() => dispatchEvent(new Event('afterprint')));
            await field(page, 'bootsHigh').click();
            assert.deepEqual(await ticks(page), ['bootsHigh']);
            assert.deepEqual(await print(true), []);
        });
    });

    it('gives an answer with several lines a box that shows them, also when it comes after the opening', async () => {
        const data = pageData(directory('river-walk'));
        const text = 'FAKE one\nFAKE two';
        data.behaviour.commands = {...data.behaviour.commands, take: {steps: [{do: 'assign', assign: [{item: 'guide', value: text}]}]}};
        data.layout.controls.guide = {...data.layout.controls.guide, suggestions: ['FAKE other'], counter: {characters: 20}};
        data.layout.pages[0].items.push({kind: 'button', command: 'take', label: 'FAKE take'}, {kind: 'mirror', item: 'guide', editable: true});
        const page = await openData(data);
        const box = field(page, 'guide');
        const id = await box.getAttribute('id');
        const name = () => box.evaluate(input => input.labels[0]?.textContent ?? input.getAttribute('aria-label') ?? document.getElementById(input.getAttribute('aria-labelledby'))?.textContent);
        const before = [await name(), await page.locator('.nf-counter').count(), await page.locator('.nf-suggestions').count()];
        assert.equal(await box.evaluate(input => input.localName), 'input');
        await box.focus();
        await button(page, 'FAKE take').click();
        await eventualValue(page, 'guide', text);
        assert.deepEqual(await page.locator('[data-item="guide"]').evaluateAll(all => all.map(({localName, value}) => [localName, value])), [['textarea', text], ['textarea', text]]);
        assert.deepEqual([await name(), await page.locator('.nf-counter').count(), await page.locator('.nf-suggestions').count()], before);
        assert.equal(await box.getAttribute('id'), id);
        assert.equal(await page.getByText('Guide', {exact: true}).first().evaluate(label => label.control?.localName), 'textarea', 'its label still belongs to it');
        await box.focus();
        await box.press('Control+End');
        await box.pressSequentially('!');
        await button(page, 'Save').click();
        await saved(page);
        assert.equal(backend.bodies('nativeSave')[0].set.guide, text + '!');
    });

    it('offers suggestions that can be chosen with the keyboard', async () => {
        const page = await openWalk();
        const guide = field(page, 'guide');
        const options = page.locator('.nf-suggestions [role=option]:visible');
        await guide.focus();
        await page.keyboard.press('ArrowDown');
        assert.equal(await options.count(), 3);
        await page.keyboard.type('ced');
        assert.equal(await options.count(), 1);
        await page.keyboard.press('ArrowDown');
        assert.equal(await guide.getAttribute('aria-activedescendant'), await options.getAttribute('id'));
        await page.keyboard.press('Enter');
        assert.equal(await guide.inputValue(), 'Cedar');
        assert.equal(await options.count(), 0);
        await guide.click();
        await options.getByText('Ash').click();
        assert.equal(await guide.inputValue(), 'Ash');
    });

    it('keeps the date picker usable with the keyboard alone', async () => {
        const page = await openWalk();
        await fill(page, {walkDate: '28/02/2024'});
        const opener = page.getByRole('button', {name: /Date of the walk/});
        await opener.focus();
        await page.keyboard.press('Enter');
        await dialog(page).waitFor();
        await page.keyboard.press('ArrowRight');
        assert.match(await page.evaluate(() => document.activeElement.getAttribute('aria-label') ?? document.activeElement.textContent), /29/);
        await page.keyboard.press('PageDown');
        await page.keyboard.press('Enter');
        await eventualValue(page, 'walkDate', '29/03/2024');
        await eventually(async () => assert.equal(await focused(page), 'walkDate'));
        await opener.click();
        await page.keyboard.press('Escape');
        await eventually(async () => assert.equal(await dialog(page).count(), 0));
        assert.equal(await field(page, 'walkDate').inputValue(), '29/03/2024');
    });

    it('says why a result was not calculated when a stored answer cannot be read, and calculates it once that question is answered', async () => {
        const data = pageData(directory('river-walk'), {answers: {values: {distance: ['UNREPRESENTED', 'far'], hours: ['VALUE', '2'], speed: ['VALUE', '5.0']}, rows: {}}, record: {id: '7', isNew: false}});
        data.layout.pages[0].items.push({kind: 'text', text: {value: {item: 'distance'}}});
        const page = await openData(data, {assets: directory('river-walk')});
        const remark = page.locator('.nf-remark', {hasText: 'Not recalculated'});
        assert.equal(await remark.count(), 0, 'nothing was changed');
        assert.match(await page.locator('.nf-page').first().textContent(), /Not available$/, 'a text never leaves out in silence what cannot be read');
        await fill(page, {hours: '4'});
        await remark.waitFor();
        assert.match(await remark.textContent(), /A stored answer that it needs cannot be read/);
        assert.equal(await field(page, 'speed').textContent(), '5.0');
        await button(page, 'Save').click();
        await dialog(page).getByText(/earlier result/).waitFor();
        await answer(page, 'Cancel');
        await fill(page, {distance: '10'});
        await remark.waitFor({state: 'detached'});
        assert.equal(await field(page, 'speed').textContent(), '2.5');
    });

    it('names the typed value that a calculation has replaced, beside the field or, when that is out of sight, in a notice', async () => {
        const make = async () => {
            const data = pageData(directory('river-walk'), {answers: {values: {distance: ['VALUE', '10'], hours: ['VALUE', '2'], speed: ['VALUE', '5.0']}, rows: {}}, record: {id: '7', isNew: false}});
            data.layout.controls.speed = {control: 'number'};
            data.questions.speed.readOnly = false;
            for (const rule of data.behaviour.calculations) if (rule.item === 'speed') rule.override = 'allowed';
            const page = await openData(data, {assets: directory('river-walk')});
            await fill(page, {hours: '4', speed: '3.3'});
            await field(page, 'speed').blur();
            assert.equal(await page.getByText('A recalculation replaced').count(), 0);
            return page;
        };
        const page = await make();
        await fill(page, {hours: '5'});
        await page.locator('.nf-remark', {hasText: 'A recalculation replaced the value 3.3.'}).waitFor();
        assert.equal(await page.locator('[data-notice=replaced]').count(), 0);
        await button(page, 'Save').click();
        await saved(page);
        await eventually(async () => assert.equal(await page.locator('.nf-remark').count(), 0));
        const other = await make();
        await other.evaluate(() => { document.querySelector('#native-form [data-item=speed]').closest('.nf-question').style.display = 'none'; });
        await fill(other, {hours: '5'});
        assert.match(await other.locator('[data-notice=replaced]').textContent(), /speed: 2 \(A recalculation replaced the value 3\.3\.\)/);
        await fill(other, {hours: '4'});
        assert.equal(await other.locator('[data-notice=replaced]').count(), 1, 'until the next save');
    });

    it('shows recorded values that are no answers of today without changing them', async () => {
        const answers = {values: {walkDate: ['UNREPRESENTED', '0000-00-00'], path: ['VALUE', 'x'], distance: ['VALUE', '77.25'], guide: ['VALUE', 'a guide with a name that is too long']}, rows: {}};
        const page = await openWalk({answers, record: {id: '7', isNew: false}});
        assert.equal(await field(page, 'walkDate').inputValue(), '0000-00-00');
        assert.match(await page.locator('.nf-remark').first().textContent(), /0000-00-00/);
        assert.match(await field(page, 'path').evaluate(select => select.selectedOptions[0].textContent), /x/);
        assert.equal(await field(page, 'distance').inputValue(), '77.25');
        assert.equal(await page.locator('[aria-invalid=true]').count(), 0);
        await fill(page, {hours: '2'});
        await button(page, 'Save').click();
        await answer(page, 'Save anyway');
        await saved(page);
        assert.deepEqual(backend.bodies('nativeSave')[0].set, {hours: '2', speed: '38.6'});
        await fill(page, {walkDate: '01/06/2026'});
        await page.getByRole('button', {name: 'Keep the stored value'}).click();
        assert.equal(await field(page, 'walkDate').inputValue(), '0000-00-00');
        assert.equal(await state(page).textContent().then(text => /Unsaved/.test(text)), false);
    });

    it('moves through tabs with the arrow keys and shows all pages at once', async () => {
        const page = await openWalk();
        await page.getByRole('tab', {name: 'Walk'}).focus();
        await page.keyboard.press('ArrowRight');
        assert.equal(await field(page, 'guide').isVisible(), true, 'an arrow key only moves the focus');
        await page.keyboard.press('Enter');
        assert.equal(await page.getByRole('tab', {name: 'Birds'}).getAttribute('aria-selected'), 'true');
        assert.equal(await page.getByRole('tabpanel').count(), 1);
        assert.equal(await field(page, 'guide').isVisible(), false);
        await page.keyboard.press('End');
        await page.keyboard.press('Space');
        assert.equal(await field(page, 'guide').isVisible(), true);
        assert.equal(await field(page, 'homeTown').isVisible(), true);
    });

    it('adds, moves and removes rows', async () => {
        const page = await openWalk({answers: {values: {birdTotal: ['VALUE', '3']}, rows: {birds: [{key: '5', values: {birdName: ['VALUE', 'FAKE jay'], birdCount: ['VALUE', '3'], birdPairs: ['VALUE', '1']}}]}}, record: {id: '7', isNew: false}});
        await page.getByRole('tab', {name: 'Birds'}).click();
        const rows = page.locator('tbody tr');
        await button(page, 'Add row').click();
        await eventually(async () => assert.equal(await focused(page), 'birdName', 'the new row has the focus'));
        assert.equal(await rows.count(), 2);
        await rows.nth(1).locator('[data-item=birdName]').fill('FAKE owl');
        await rows.nth(1).locator('[data-item=birdCount]').fill('4');
        assert.equal(await field(page, 'birdTotal').textContent(), '7');
        assert.equal(await rows.nth(1).locator('[data-item=birdPairs]').textContent(), '2');
        await rows.nth(1).getByRole('button', {name: /up/i}).click();
        assert.equal(await rows.nth(0).locator('[data-item=birdName]').inputValue(), 'FAKE owl');
        const names = await page.evaluate(() => [...document.querySelectorAll('[data-item=birdName]')].map(control => control.getAttribute('aria-label')));
        assert.equal(new Set(names).size, 2, 'the names of the controls tell the rows apart: ' + names);
        await button(page, 'Save').click();
        await saved(page);
        assert.deepEqual(backend.bodies('nativeSave')[0].rows, {birds: [{key: 'new-1', set: {birdName: 'FAKE owl', birdCount: '4', birdPairs: '2'}}, {key: '5', set: {}}]});
        await rows.nth(0).locator('[data-item=birdCount]').fill('6');
        await waitForState(page, 'Unsaved');
        await button(page, 'Save').click();
        await saved(page);
        assert.deepEqual(backend.bodies('nativeSave')[1].rows, {birds: [{key: '100', set: {birdCount: '6', birdPairs: '3'}}, {key: '5', set: {}}]}, 'the new row has the key of the server');
        await button(page, 'Add row').click();
        await button(page, 'Add row').click();
        assert.equal(await button(page, 'Add row').isDisabled(), true, 'the group is full');
        await rows.nth(1).getByRole('button', {name: /remove/i}).click();
        await answer(page, 'Remove');
        await eventually(async () => assert.equal(await rows.count(), 3));
        assert.equal(await field(page, 'birdTotal').textContent(), '6');
    });

    it('shows in a new row at once the results that nothing in it is read for', async () => {
        const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false}, answers: {values: {hours: ['VALUE', '3']}, rows: {}}});
        for (const rule of data.behaviour.calculations) if (rule.item === 'birdPairs') rule.value = {mul: [{item: 'hours'}, 2]};
        const page = await openData(data);
        await page.getByRole('tab', {name: 'Birds'}).click();
        await button(page, 'Add row').click();
        await eventually(async () => assert.equal(await page.locator('tbody tr [data-item=birdPairs]').textContent(), '6'));
        await button(page, 'Save').click();
        await saved(page);
        assert.deepEqual(backend.bodies('nativeSave')[0].rows, {birds: [{key: 'new-1', set: {birdPairs: '6'}}]});
    });

    it('saves each row under the key that the server gave it, after one was removed and another added', async () => {
        const row = (key, name) => ({key, values: {birdName: ['VALUE', name], birdCount: ['VALUE', '2'], birdPairs: ['VALUE', '1']}});
        for (const isRenumbering of [false, true]) {
            backend.requests = [];
            backend.isRenumbering = isRenumbering;
            const page = await openWalk({answers: {values: {birdTotal: ['VALUE', '4']}, rows: {birds: [row('5', 'FAKE jay'), row('6', 'FAKE wren')]}}, record: {id: '7', isNew: false}});
            await page.getByRole('tab', {name: 'Birds'}).click();
            const rows = page.locator('tbody tr');
            const save = async () => {
                const reply = page.waitForResponse(response => response.url().includes('nativeSave'));
                await button(page, 'Save').click();
                const {rowKeys} = await (await reply).json();
                await saved(page);
                return [backend.bodies('nativeSave').at(-1).rows.birds, rowKeys.birds];
            };
            await rows.nth(0).getByRole('button', {name: /remove/i}).click();
            await answer(page, 'Remove');
            await eventually(async () => assert.equal(await rows.count(), 1));
            await button(page, 'Add row').click();
            await rows.nth(1).locator('[data-item=birdName]').fill('FAKE owl');
            const [first, given] = await save();
            assert.deepEqual(first, [{key: '6', set: {}}, {key: 'new-1', set: {birdName: 'FAKE owl'}}]);
            assert.deepEqual(given, isRenumbering ? ['101', '102'] : ['6', '100']);
            await rows.nth(0).locator('[data-item=birdCount]').fill('4');
            await rows.nth(1).locator('[data-item=birdCount]').fill('8');
            await waitForState(page, 'Unsaved');
            const [second] = await save();
            assert.deepEqual(second, [{key: given[0], set: {birdCount: '4', birdPairs: '2'}}, {key: given[1], set: {birdCount: '8', birdPairs: '4'}}]);
        }
    });

    it('has one calendar button for a date, and none where the date cannot be changed', async () => {
        const values = {birthDate: ['VALUE', '1992-03-14'], visitDate: ['VALUE', '2026-12-22'], tobaccoFormer: ['VALUE', 'true'], medicineChanged: ['VALUE', 'true'], changeNote: ['VALUE', 'FAKE note']};
        const record = {id: '7', isNew: false, isReadOnly: false};
        const page = await openData(pageData(VISIT, {record, answers: {values, rows: {}}}), {assets: VISIT});
        const names = () => page.locator('.nf-calendar-button:visible').evaluateAll(all => all.map(node => [node.getAttribute('aria-label'), node.title]));
        assert.deepEqual(await names(), ['Date of birth', 'Date of visit'].map(name => ['Choose a date: ' + name, 'Choose a date']));
        const older = await openData(pageData(VISIT, {record: {...record, isReadOnly: true}, editor: {token: null}, answers: {values, rows: {}}}), {assets: VISIT});
        assert.deepEqual(await older.locator('#native-form').getByRole('button').evaluateAll(all => all.filter(node => node.checkVisibility()).map(node => node.textContent.trim())), ['Print', 'Exit']);
    });

    it('keeps choices in one line apart, unless the package has its own spacing', async () => {
        const gaps = async change => {
            const data = pageData(VISIT, {});
            change(data);
            const page = await openData(data, {assets: VISIT});
            return page.evaluate(() => {
                const box = name => document.querySelector(`[data-item="${name}"]`).getBoundingClientRect();
                const words = document.createRange();
                words.selectNodeContents(document.querySelector('[data-item="tobaccoNever"]').closest('label').lastChild);
                const word = words.getBoundingClientRect();
                return {inside: word.left - box('tobaccoNever').right, between: box('tobaccoFormer').left - word.right};
            });
        };
        const {inside, between} = await gaps(() => {});
        assert.ok(between > 2 * Math.max(inside, 4), `${between} px between two choices, ${inside} px between a button and its word`);
        assert.ok((await gaps(({layout}) => layout.styles.push({select: 'label', set: {'margin-right': '0'}}))).between < between);
    });

    it('shows a read only record without any way to change it', async () => {
        const page = await openWalk({answers: {values: {guide: ['VALUE', 'FAKE guide']}, rows: {}}, record: {id: '7', isNew: false, isReadOnly: true}, editor: {token: null}});
        assert.equal(await field(page, 'guide').isEditable(), false);
        assert.equal(await field(page, 'path').isDisabled(), true);
        assert.deepEqual(await page.locator('.nf-actions button:visible').allTextContents(), ['Print', 'Exit']);
    });

    it('refuses data that it does not know with a visible message', async () => {
        const data = pageData(directory('river-walk'));
        data.layout.pages[0].items = [{kind: 'hologram'}];
        const page = await openData(data);
        assert.equal(await page.getAttribute('#native-form', 'data-state'), 'failed');
        assert.match(await page.getByRole('alert').textContent(), /hologram/);
        assert.equal(await page.locator('#native-form input').count(), 0);
        faults = [];
    });

    describe('whose condition reads a stored answer that nobody can read', () => {
        for (const [name, when] of [['', {item: 'marked'}], [', through a derived value', {derived: 'same'}]]) {
            it('are there with the element around them until another answer decides' + name, async () => {
                const data = pageData(directory('river-walk'), {answers: {values: {marked: ['UNREPRESENTED', '7'], guide: ['VALUE', 'FAKE Ash']}, rows: {}}, record: {id: '7', isNew: false}});
                data.behaviour = {derived: {same: {type: 'boolean', value: {item: 'marked'}}}, dependencies: [{items: ['guide'], when, effect: 'show'}]};
                const part = (className, ...items) => ({kind: 'element', tag: 'div', when, classes: [className], items});
                data.layout.pages = [{id: 'walk', label: 'FAKE walk', items: [{kind: 'field', item: 'marked'}, part('around', 'FAKE who', part('inside', {kind: 'field', item: 'guide'})), part('words', 'FAKE The river is marked.')]},
                    {id: 'more', label: 'FAKE more', when, items: ['FAKE next']}];
                data.layout.navigation = {show: 'one', style: 'tabs'};
                data.layout.controls.marked = {control: 'yesno'};
                const page = await openData(data);
                const seen = async () => [await field(page, 'guide').isVisible(), await page.locator('.pk-words').isVisible(), await page.getByRole('tab', {name: 'FAKE more'}).isVisible(), await page.locator('.nf-lack').filter({visible: true}).count()];
                assert.deepEqual(await seen(), [true, false, true, 0], 'words without a question say nothing that nobody knows');
                await page.getByRole('radio', {name: 'No', exact: true}).click();
                await eventually(async () => assert.deepEqual(await seen(), [false, false, false, 0]));
                await page.getByRole('radio', {name: 'Yes', exact: true}).click();
                await eventually(async () => assert.deepEqual(await seen(), [true, true, true, 0]));
            });
        }
    });
});

describe('a save that CARLOS refuses for a reason of its own', () => {
    const REASON = 'FAKE This episode was closed. Load the form again.';
    const ABOUT = 'FAKE This answer belongs to an entry in the chart that cannot be made. ' + REASON;
    const box = page => page.locator('.nf-problems');
    /** Line by line, as it is read. */
    const lines = async page => (await box(page).locator('p, li, summary').allInnerTexts()).map(text => text.trim()).filter(Boolean);
    const KEPT = 'Your unsaved answers are kept privately. They are offered again when you open the form.';
    const ONLY_HERE = 'Your unsaved answers are only in this window. Copy what you still need before you close it or load it again.';
    /** @param places 'none' without a control for the question, 'hidden' behind a condition, 'here' where it can be answered */
    const refused = async (place, {message = REASON, items = [{item: 'homeTown', message: ABOUT}], change = () => {}, typed = {guide: 'FAKE guide'}} = {}) => {
        const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false}, answers: {values: {homeTown: ['VALUE', 'FAKE Ash']}, rows: {}}});
        if (place === 'none') data.layout.controls.homeTown = {control: 'hidden'};
        if (place === 'hidden') data.behaviour.dependencies = [{items: ['homeTown'], when: {item: 'marked'}, effect: 'show', otherwise: 'keep'}];
        change(data);
        const page = await openData(data);
        await fill(page, typed);
        backend.next('nativeSave', () => [422, {error: {code: 'check', message, items, confirm: []}}]);
        await button(page, 'Save').click();
        await box(page).waitFor();
        return page;
    };

    for (const place of ['none', 'hidden']) it('says the reason once and that the answers are offered again, when no question of it can be seen: ' + place, async () => {
        const page = await refused(place);
        await eventually(async () => assert.deepEqual(await lines(page), ['The form was not saved. ' + REASON, KEPT]));
        assert.deepEqual(backend.bodies('nativeDraft').map(({action, set}) => [action, set]), [['keep', {guide: 'FAKE guide'}]]);
        assert.match(await state(page).textContent(), /kept privately/);
    });

    it('leads to the question where there is one, and says the reason once', async () => {
        const page = await refused('here');
        assert.deepEqual(await lines(page), ['The form was not saved. Check these answers:', ABOUT]);
        await box(page).getByRole('button', {name: ABOUT}).click();
        await eventually(async () => assert.equal(await focused(page), 'homeTown'));
        assert.equal(backend.bodies('nativeDraft').length, 0, 'the clinician corrects it here');
    });

    it('never says that answers are kept when they are not', async () => {
        const off = await refused('none', {change: ({behaviour}) => { behaviour.lifecycle = {...behaviour.lifecycle, autosave: {mode: 'off'}}; }});
        await eventually(async () => assert.deepEqual(await lines(off), ['The form was not saved. ' + REASON, ONLY_HERE, 'Your unsaved answers']));
        assert.equal(backend.bodies('nativeDraft').length, 0);
        await box(off).getByText('Your unsaved answers', {exact: true}).click();
        await box(off).getByText('FAKE guide').waitFor();

        backend.next('nativeDraft', () => [503, {error: {code: 'unavailable', message: ''}}]);
        const failed = await refused('none');
        await eventually(async () => assert.deepEqual(await lines(failed), ['The form was not saved. ' + REASON, ONLY_HERE, 'Your unsaved answers']));
    });

    it('names in the same place what a draft cannot hold', async () => {
        // The answer is finished when it is saved, and another one is not any more while the server decides.
        const page = await refused('none', {change: ({behaviour}) => { behaviour.checks = []; }});
        await eventually(async () => assert.ok((await lines(page)).includes(KEPT)));
        await fill(page, {guide: 'FAKE other guide'});
        backend.next('nativeSave', async () => {
            await field(page, 'distance').fill('1x');
            return [422, {error: {code: 'check', message: REASON, items: [], confirm: []}}];
        });
        await button(page, 'Save').click();
        await eventually(async () => assert.deepEqual(await lines(page), ['The form was not saved. ' + REASON, KEPT + ' Not kept, because it is not finished: Distance in km.', 'Your unsaved answers']));
    });

    it('shows the own sentences about questions that nobody sees, and none of them twice', async () => {
        const page = await refused('none', {message: 'The form was not saved. Please check these questions.', items: [{item: 'homeTown', message: 'FAKE The town is not on the list.'}]});
        await eventually(async () => assert.deepEqual(await lines(page), ['The form was not saved.', 'FAKE The town is not on the list.', KEPT]));
    });

    it('does not repeat the beginning that a sentence of CARLOS has itself', async () => {
        const STALE = 'The form was not saved, because the answers behind something that you confirmed have changed. Save again and read the questions that are asked now.';
        const page = await refused('none', {message: STALE, items: []});
        await eventually(async () => assert.deepEqual(await lines(page), [STALE, KEPT]));
    });
});

describe('a question that opens over the form', () => {
    const saves = () => backend.bodies('nativeSave').length;
    const filing = selected => ({behaviour, layout}) => {
        behaviour.checks = [];
        behaviour.commands.file = {steps: [{do: 'choose', title: 'FAKE Does it belong to the open entry?', options: ['FAKE yes', 'FAKE no'], ...selected, as: 'one'},
            {do: 'assign', assign: [{item: 'line2', value: {var: 'one'}}]}, {do: 'submit', submission: 'save'}]};
        layout.pages[0].items.push({kind: 'button', command: 'file', label: 'FAKE file it'});
    };
    /** Each is opened with the key, on the button that has the focus. */
    const QUESTIONS = [
        {name: 'which entry the form belongs to', opener: 'FAKE file it', words: 'FAKE Does it belong to the open entry?', prepare: filing({}), filed: 'FAKE no'},
        {name: 'which entry, with the one of now marked', opener: 'FAKE file it', words: 'FAKE Does it belong to the open entry?', prepare: filing({selected: 'FAKE yes'}), filed: 'FAKE no'},
        {name: 'before a save', opener: 'Save', words: 'FAKE Save it now?', prepare: ({behaviour}) => { behaviour.checks = []; behaviour.lifecycle.confirmSave = {save: 'FAKE Save it now?'}; }},
        {name: 'of a rule', opener: 'Save', words: 'FAKE The two differ.', prepare: ({behaviour}) => {
            behaviour.checks = [{id: 'pair', items: ['line1'], valid: {eq: [{item: 'line1'}, {item: 'line2'}]}, on: ['save'], scope: 'always', severity: 'confirm', message: 'FAKE The two differ.'}];
        }},
        {name: 'of the server, about a newer record', opener: 'Save', words: 'FAKE Make it the newest?', refused: 1, prepare: ({behaviour}) => { behaviour.checks = []; },
            beforehand: () => backend.next('nativeSave', () => [422, {error: {code: 'check', message: '', items: [], confirm: [{id: 'newer:8', message: 'FAKE Make it the newest?'}]}}])},
        {name: 'before the window is left', opener: 'Exit', words: 'There are changes that are not saved.', tabs: 3, prepare: ({behaviour}) => { behaviour.checks = []; }}
    ];
    for (const {name, opener, words, tabs = 2, prepare, beforehand = () => {}, refused = 0, filed = 'FAKE before'} of QUESTIONS) it('is answered on purpose only: ' + name, async () => {
        const data = pageData(directory('kite-club'), KITE);
        prepare(data);
        const page = await openData(data, {assets: directory('kite-club')});
        await fill(page, {line1: 'FAKE one', line2: 'FAKE before'});
        /** What a screen reader says when the focus has come. */
        const read = () => page.evaluate(() => {
            const {activeElement} = document;
            const described = activeElement.closest('dialog[open]')?.getAttribute('aria-describedby');
            return activeElement.matches('.nf-dialog-title') ? activeElement.textContent + ' ' + (described ? document.getElementById(described).textContent : '') : 'NOT THE QUESTION: ' + activeElement.textContent;
        });
        const isOpen = async before => {
            await dialog(page).getByText(words).waitFor();
            assert.match(await read(), new RegExp('^(?!NOT THE QUESTION).*' + words.replace(/[?.]/g, '[$&]')));
            assert.deepEqual([await dialog(page).count(), saves(), await field(page, 'line2').inputValue()], [1, before + refused, 'FAKE before']);
        };
        const {keyboard} = page;
        const hold = async () => { for (let repetition = 0; repetition < 10; repetition++) await keyboard.down('Enter'); };

        beforehand();
        await button(page, opener).focus();
        // The key is still held when the question opens: every further "down" is a repetition.
        await keyboard.down('Enter');
        await hold();
        await isOpen(0);
        await hold();
        await keyboard.up('Enter');
        await isOpen(0);
        for (const key of ['Enter', 'Enter', 'Space', 'Space']) await keyboard.press(key);
        await isOpen(0);
        await keyboard.press('Escape');
        await eventually(async () => assert.equal(await dialog(page).count(), 0));
        await page.evaluate(() => new Promise(resolve => setTimeout(resolve, 0)));
        assert.deepEqual([saves(), await field(page, 'line2').inputValue(), await field(page, 'line1').isEditable()], [refused, 'FAKE before', true]);

        beforehand();
        await button(page, opener).focus();
        await keyboard.press('Enter');
        await isOpen(refused);
        for (let tab = 0; tab < tabs; tab++) await keyboard.press('Tab');
        await keyboard.down('Enter');
        await eventually(async () => assert.equal(await dialog(page).count(), 0));
        // The focus is back on the button, which the key that is still held does not press.
        await hold();
        await keyboard.up('Enter');
        await eventualValue(page, 'line2', filed);
        await eventually(async () => assert.equal(saves(), 1 + 2 * refused));
        await page.waitForTimeout(300);
        assert.deepEqual([await dialog(page).count(), saves()], [0, 1 + 2 * refused]);
    });

    it('is not answered by the second half of a double click that opened it', async () => {
        const data = pageData(directory('kite-club'), KITE);
        data.behaviour.checks = [];
        data.behaviour.lifecycle.confirmSave = {save: 'FAKE Save it now?'};
        const page = await openData(data, {assets: directory('kite-club')});
        await fill(page, {line1: 'FAKE one'});
        await button(page, 'Save').click();
        const {x, y, width, height} = await dialog(page).getByRole('button', {name: 'Save', exact: true}).boundingBox();
        await answer(page, 'Cancel');
        // The button of the page lies where the answer will be.
        await button(page, 'Save').evaluate((element, [left, top]) => {
            for (const [name, value] of Object.entries({position: 'fixed', left: left + 'px', top: top + 'px', 'z-index': '9'})) element.style.setProperty(name, value);
        }, [x, y]);
        await page.mouse.dblclick(x + width / 2, y + height / 2);
        await dialog(page).getByText('FAKE Save it now?').waitFor();
        await page.waitForTimeout(300);
        assert.deepEqual([await dialog(page).count(), saves()], [1, 0]);
        await dialog(page).getByRole('button', {name: 'Save', exact: true}).click();
        await saved(page);
        assert.equal(saves(), 1);
    });

    it('leaves a key that is held its one press, and its repetitions in what is typed', async () => {
        const data = pageData(directory('kite-club'), KITE);
        data.behaviour.checks = [];
        const page = await openData(data, {assets: directory('kite-club')});
        const {keyboard} = page;
        const hold = async key => {
            for (let time = 0; time < 5; time++) await keyboard.down(key);
            await keyboard.up(key);
        };
        const box = page.locator('.nf-sheet input[type=checkbox]:enabled').first();
        const was = await box.isChecked();
        await box.focus();
        await hold('Space');
        assert.equal(await box.isChecked(), !was);
        await field(page, 'line1').fill('');
        await field(page, 'line1').focus();
        await hold('a');
        await hold('Space');
        await hold('b');
        assert.equal(await field(page, 'line1').inputValue(), 'aaaaa     bbbbb');
        await button(page, 'Save').focus();
        await hold('Space');
        await saved(page);
        assert.equal(saves(), 1);
    });

    it('takes what a field offers only after somebody has done something in the window', async () => {
        const data = pageData(directory('kite-club'), KITE);
        const names = [...Array(13).keys()].map(number => 'FAKE ' + number);
        Object.assign(data.behaviour.commands, {
            value: {steps: [{do: 'ask', message: 'FAKE Which value?', value: 'FAKE offered', as: 'one'}, {do: 'assign', assign: [{item: 'line2', value: {var: 'one'}}]}]},
            many: {steps: [{do: 'choose', title: 'FAKE Which of them?', options: names, multiple: true, as: 'some'}, {do: 'assign', assign: [{item: 'line2', value: {join: ['/', {var: 'some'}]}}]}]}
        });
        for (const command of ['value', 'many']) data.layout.pages[0].items.push({kind: 'button', command, label: 'FAKE ' + command});
        const page = await openData(data, {assets: directory('kite-club')});
        const {keyboard} = page;
        await fill(page, {line2: 'FAKE before'});
        const isOpen = async () => {
            await page.waitForTimeout(100);
            assert.deepEqual([await dialog(page).count(), await field(page, 'line2').inputValue()], [1, 'FAKE before']);
        };
        await button(page, 'FAKE value').focus();
        for (const key of ['Enter', 'Enter']) await keyboard.press(key);
        await isOpen();
        await keyboard.press('End');
        await keyboard.press('Enter');
        await eventualValue(page, 'line2', 'FAKE offered');
        await fill(page, {line2: 'FAKE before'});
        // In a search box the key searches, whatever was typed.
        await button(page, 'FAKE many').focus();
        for (const key of ['Enter', 'Enter', '1', 'Enter']) await keyboard.press(key);
        await isOpen();
        await dialog(page).getByRole('checkbox', {name: 'FAKE 1', exact: true}).focus();
        for (const key of ['Space', 'Enter']) await keyboard.press(key);
        await eventualValue(page, 'line2', 'FAKE 1');
    });
});

describe('what a message calls a question and whose words it has', () => {
    const problems = page => page.locator('.nf-problems li');
    const sentences = async page => (await problems(page).allTextContents()).map(text => text.trim());

    it('uses the wording of a question, and the label of its control only where there is none', async () => {
        const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false}, unavailable: ['guide', 'homeTown']});
        for (const item of ['guide', 'hours', 'homeTown']) data.questions[item].text = '';
        for (const item of ['distance', 'hours', 'homeTown']) data.layout.controls[item] = {...data.layout.controls[item], label: {text: 'own.' + item}};
        Object.assign(data.messages, {'own.distance': 'FAKE label of the distance', 'own.hours': 'FAKE label of the hours', 'own.homeTown': 'FAKE label of the town'});
        const page = await openData(data);
        assert.match(await page.locator('.nf-notice', {hasText: 'cannot be shown here'}).textContent(), /: guide; FAKE label of the town/);
        await fill(page, {distance: '-1', hours: 'x'});
        await button(page, 'Save').click();
        await problems(page).first().waitFor();
        assert.deepEqual(await sentences(page), ['Distance in km: Enter 0 or more.', 'FAKE label of the hours: Enter a number, with a point for decimals.']);
        assert.equal(await page.getByLabel('FAKE label of the distance', {exact: true}).count(), 1, 'the control keeps the name that can be seen');
    });

    it('says of one option of a group whether it is ticked, because yes or no would be a second answer beside its name', async () => {
        const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false}, answers: {values: {bootsLow: ['VALUE', 'true'], bootsHigh: ['VALUE', 'false'], wet: ['VALUE', 'true']}, rows: {}}});
        data.questions.bootsLow.text = 'FAKE boots: no';
        data.behaviour.dependencies = [{items: ['bootsLow', 'bootsHigh', 'wet'], when: {missing: {item: 'guide'}}, effect: 'show', otherwise: 'keep'}];
        const page = await openData(data);
        await fill(page, {guide: 'FAKE guide'});
        const list = page.locator('.nf-notice', {hasText: 'Recorded answers that are not shown now'}).getByRole('listitem');
        await list.first().waitFor();
        assert.deepEqual((await list.allTextContents()).map(text => text.replace('Show', '').trim()).sort(), [data.questions.wet.text + ': Yes', 'FAKE boots: no: ticked']);
    });

    it('calls only that a recorded answer which the record holds, when nobody sees it any more', async () => {
        const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false}, answers: {values: {distance: ['VALUE', '10'], hours: ['VALUE', '2'], speed: ['VALUE', '5'], homeTown: ['VALUE', 'FAKE Ash']}, rows: {}}});
        data.layout.navigation = {show: 'all'};
        data.behaviour.dependencies = [{items: ['speed', 'homeTown', 'walkTown'], when: {missing: {item: 'guide'}}, effect: 'show', otherwise: 'keep'}];
        const page = await openData(data);
        const lists = () => page.locator('[data-notice=hidden]').evaluateAll(notices => notices.flatMap(notice => [...notice.querySelectorAll('p, li')].map(line => line.textContent.trim())));
        const name = item => data.questions[item].text;
        await fill(page, {walkTown: 'FAKE Birch', distance: '12', guide: 'FAKE guide'});
        // The result was calculated again before it went from the screen.
        await eventually(async () => assert.deepEqual(await lists(), [
            'Recorded answers that are not shown now: 1', name('homeTown') + ': FAKE Ash',
            'Answers that are not saved yet and not shown now: 2', name('speed') + ': 6 (The record has: 5)', name('walkTown') + ': FAKE Birch']));
        await fill(page, {distance: '10'});
        await eventually(async () => assert.deepEqual(await lists(), [
            'Recorded answers that are not shown now: 2', name('speed') + ': 5', name('homeTown') + ': FAKE Ash',
            'Answers that are not saved yet and not shown now: 1', name('walkTown') + ': FAKE Birch']));
        await fill(page, {distance: '12'});
        await button(page, 'Save').click();
        await saved(page);
        await eventually(async () => assert.deepEqual(await lists(), [
            'Recorded answers that are not shown now: 3', name('speed') + ': 6', name('homeTown') + ': FAKE Ash', name('walkTown') + ': FAKE Birch']));
    });

    it('shows the sentence of a package as it stands, with the number of its row, and leads to the question', async () => {
        const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false}, answers: {values: {}, rows: {birds: [
            {key: '1', values: {birdName: ['VALUE', 'FAKE wren'], birdCount: ['VALUE', '1']}}, {key: '2', values: {birdName: ['VALUE', 'FAKE owl'], birdCount: ['VALUE', '1']}}]}}});
        const own = (id, items, valid, message, severity = 'error') => ({id, items, valid, message, severity, on: ['save'], scope: 'always'});
        data.behaviour.dependencies = [];
        data.behaviour.checks = [own('count', ['birdCount'], {lt: [{item: 'birdCount'}, 9]}, 'FAKE So many birds?'), own('guide', ['guide', 'distance'], {answered: {item: 'guide'}}, 'FAKE Guide: say who it was.')];
        const page = await openData(data);
        await page.getByRole('tab', {name: 'Birds'}).click();
        await page.locator('[data-item=birdCount]').last().fill('12');
        await button(page, 'Save').click();
        await problems(page).first().waitFor();
        assert.deepEqual(await sentences(page), ['FAKE So many birds? (row 2)', 'FAKE Guide: say who it was.']);
        await eventually(async () => assert.equal(await page.locator('[data-item=birdCount]').last()
            .evaluate(input => document.getElementById(input.getAttribute('aria-describedby'))?.textContent), 'FAKE So many birds?'));
        await problems(page).last().getByRole('button').click();
        await eventually(async () => assert.equal(await focused(page), 'guide'));

        await fill(page, {guide: 'FAKE A'});
        await page.getByRole('tab', {name: 'Birds'}).click();
        await page.locator('[data-item=birdCount]').last().fill('3');
        const message = 'FAKE sentence of the server (row 2).';
        backend.next('nativeSave', () => [422, {error: {code: 'check', message: '', items: [{item: 'birdName', row: '2', message}, {item: 'birdCount', row: '2', message}]}}]);
        await button(page, 'Save').click();
        await eventually(async () => assert.deepEqual(await sentences(page), [message]));
        await problems(page).getByRole('button').click();
        await eventually(async () => assert.equal(await page.evaluate(() => document.activeElement.value), 'FAKE owl'));
    });

    it('names the row of a choice that has to be answered', async () => {
        const row = (key, birdYoung) => ({key, values: {birdName: ['VALUE', 'FAKE wren'], ...birdYoung ? {birdYoung: ['VALUE', 'true']} : {}}});
        const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false}, answers: {values: {guide: ['VALUE', 'FAKE A']}, rows: {birds: [row('1', true), row('2', false)]}}});
        data.behaviour.choices = [{members: ['birdYoung'], required: true, label: 'FAKE age'}];
        const page = await openData(data);
        await button(page, 'Save and exit').click();
        await eventually(async () => assert.ok((await sentences(page)).includes('FAKE age (row 2): Choose one of the answers.'), String(await sentences(page))));
        await page.getByRole('tab', {name: 'Birds'}).click();
        await page.locator('.nf-error', {hasText: /^FAKE age: Choose one of the answers\.$/}).waitFor();
    });

    it('takes a comma for the decimals from people who write it so, and shows the number with a point', async () => {
        const data = pageData(directory('river-walk'));
        data.form.language = 'fr-CA';
        const page = await openData(data);
        await fill(page, {distance: '7,5', guide: '7,5'});
        await field(page, 'hours').focus();
        assert.deepEqual([await field(page, 'distance').inputValue(), await field(page, 'guide').inputValue(), await errorOf(page, 'distance')], ['7.5', '7,5', null]);
        await button(page, 'Save').click();
        await eventually(() => assert.deepEqual(backend.bodies('nativeSave').map(({set}) => [set.distance, set.guide]), [['7.5', '7,5']]));
    });

    it('tells a warning from an error by its colour, its sign and its frame', async () => {
        const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false}});
        data.behaviour.checks = ['warning', 'confirm', 'error'].map((severity, index) =>
            ({id: severity, items: [['guide', 'startTime', 'homeTown'][index]], valid: {ne: [{item: ['guide', 'startTime', 'homeTown'][index]}, '10:00']}, on: ['change'], scope: 'edited', severity, message: 'FAKE ' + severity}));
        const page = await openData(data);
        const look = item => field(page, item).evaluate(input => {
            const mark = document.getElementById(input.getAttribute('aria-describedby'));
            return {text: mark.textContent, sign: mark.querySelector('i').className, colour: getComputedStyle(mark).color, frame: getComputedStyle(input).outlineStyle, isInvalid: input.getAttribute('aria-invalid')};
        });
        await fillAtOnce(page, {guide: '10:00', startTime: '10:00', homeTown: '10:00'});
        await page.getByRole('tab', {name: 'All'}).click();
        const [warning, question, error] = [await look('guide'), await look('startTime'), await look('homeTown')];
        assert.deepEqual([warning.text, warning.isInvalid, question.isInvalid, error.isInvalid], ['FAKE warning', null, null, 'true']);
        for (const name of ['sign', 'colour', 'frame']) assert.ok(warning[name] !== error[name] && warning[name] === question[name], name);
        await fill(page, {guide: '11:00'});
        assert.deepEqual(await field(page, 'guide').evaluate(input => [input.classList.contains('nf-doubtful'), input.getAttribute('aria-describedby')]), [false, null]);
    });

    it('says of a result that a rule locks that a button did not change it', async () => {
        const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false}, answers: {values: {hours: ['VALUE', '3'], summary: ['VALUE', '3'], sealed: ['VALUE', 'true']}, rows: {}}});
        data.behaviour.calculations.push({item: 'summary', value: {text: {item: 'hours'}}, mode: 'command', override: 'allowed'});
        data.behaviour.commands = {again: {steps: [{do: 'calculate', items: ['summary']}]}};
        data.layout.pages[0].items.push({kind: 'button', command: 'again', label: 'FAKE again'});
        const page = await openData(data);
        await button(page, 'FAKE again').click();
        assert.equal(await dialog(page).count(), 0, 'the result is what it would be');
        await fill(page, {hours: '4'});
        await button(page, 'FAKE again').click();
        await dialog(page).getByText('Summary is locked and was not changed.').waitFor();
        await answer(page, 'OK');
        assert.equal(await field(page, 'summary').inputValue(), '3');
    });

    describe('of a calculated question', () => {
        const FAST = {id: 'fast', items: ['speed'], valid: {le: [{item: 'speed'}, 7]}, on: ['change', 'save'], scope: 'edited', severity: 'warning', message: 'FAKE That is running.'};
        const opened = async change => {
            const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false}, answers: {values: {distance: ['VALUE', '10'], hours: ['VALUE', '1'], speed: ['VALUE', '10.0']}, rows: {}}});
            data.behaviour.checks = [FAST];
            change?.(data);
            return openData(data);
        };
        const said = page => page.locator('.nf-error', {hasText: 'FAKE That is running.'}).count();

        it('runs its check when the answers behind it are entered, and not in the middle of a number', async () => {
            const page = await opened();
            assert.equal(await said(page), 0, 'nothing has changed');
            await field(page, 'distance').focus();
            await page.keyboard.press('End');
            await page.keyboard.press('Backspace');
            assert.equal(await field(page, 'speed').textContent(), '1');
            await page.keyboard.type('2');
            assert.equal(await field(page, 'speed').textContent(), '12');
            assert.equal(await said(page), 0, 'the number is not finished');
            await page.keyboard.press('Tab');
            assert.equal(await said(page), 1);
            await fill(page, {hours: '3'});
            await field(page, 'guide').focus();
            assert.equal(await said(page), 0);
        });

        it('runs it also when a command has changed them', async () => {
            const page = await opened(data => {
                data.behaviour.commands = {far: {steps: [{do: 'assign', assign: [{item: 'distance', value: 20}]}]}, near: {steps: [{do: 'assign', assign: [{item: 'distance', value: 2}]}]}};
                data.layout.actions = {items: ['far', 'near'].map(command => ({kind: 'button', command, label: 'FAKE ' + command}))};
            });
            await button(page, 'FAKE far').click();
            await eventually(async () => assert.equal(await said(page), 1));
            await button(page, 'FAKE near').click();
            await eventually(async () => assert.equal(await said(page), 0));
        });
    });
});

describe('commands of a package', () => {
    it('asks for one of several values, from the mouse and the keyboard', async () => {
        const page = await openKite();
        await field(page, 'wind').dblclick();
        await dialog(page).getByRole('heading', {name: 'Wind'}).waitFor();
        await answer(page, 'Forty-one');
        await eventualValue(page, 'wind', '41');
        assert.equal(await field(page, 'wind').evaluate(control => control.classList.contains('pk-strong') || control.className.includes('strong')), true);
        assert.match(await page.locator('.nf-page').first().textContent(), /Wind now: 41 knots\./);
        await field(page, 'wind').focus();
        await page.keyboard.press('F2');
        await dialog(page).getByLabel('Another value').fill('12');
        await answer(page, 'OK');
        await eventualValue(page, 'wind', '12');
        await field(page, 'wind').dblclick();
        await page.keyboard.press('Escape');
        await eventually(async () => assert.equal(await dialog(page).count(), 0));
        assert.equal(await field(page, 'wind').inputValue(), '12', 'a cancelled choice changes nothing');
    });

    it('asks for a value, checks it and confirms before it replaces an answer', async () => {
        const page = await openKite();
        await page.getByRole('button', {name: 'Ask for the pull'}).focus();
        await page.keyboard.press('Enter');
        const input = dialog(page).locator('input');
        await input.fill('much');
        await page.keyboard.press('Enter');
        assert.match(await dialog(page).getByRole('alert').textContent(), /number/i);
        await input.fill('5');
        await answer(page, 'OK');
        await eventualValue(page, 'pull', '5');
        await eventually(async () => assert.equal(await focused(page), 'pull'));
        await page.getByRole('button', {name: 'Ask for the pull'}).click();
        await input.fill('6');
        await answer(page, 'OK');
        await dialog(page).getByText('Replace the pull?').waitFor();
        await answer(page, 'No');
        await eventually(async () => assert.equal(await dialog(page).count(), 0));
        assert.equal(await field(page, 'pull').inputValue(), '5');
    });

    describe('that answers a whole column', () => {
        const ASK = 'FAKE Answer the whole column?';
        const opened = async (assign, values, {change = () => {}, confirmReplace = ASK} = {}) => {
            const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false}, answers: {values: Object.fromEntries(Object.entries(values).map(([item, text]) => [item, ['VALUE', text]])), rows: {}}});
            data.behaviour.commands = {column: {steps: [{do: 'assign', assign: Object.entries(assign).map(([item, value]) => ({item, value})), ...confirmReplace && {confirmReplace}}, {do: 'assign', assign: [{item: 'startTime', value: '10:00'}]}]}};
            data.layout.pages[0].items.push({kind: 'button', command: 'column', label: 'FAKE column'});
            change(data);
            return openData(data);
        };
        const listed = page => dialog(page).getByRole('listitem').allTextContents();
        const ticked = page => page.evaluate(() => [...document.querySelectorAll('#native-form input:checked')].map(({dataset}) => dataset.item));
        const values = async (page, ...items) => Promise.all(items.map(item => field(page, item).inputValue()));

        it('asks once before it replaces answers, whichever box of a choice has them and whatever page they are on, and with no it changes nothing', async () => {
            const page = await opened({bootsLow: true, guide: 'FAKE Ash', hours: '4', homeTown: 'FAKE town', marked: true}, {bootsHigh: 'true', homeTown: 'FAKE other', marked: 'false'});
            await fill(page, {hours: '7x'});
            assert.equal(await field(page, 'homeTown').isVisible(), false);
            await button(page, 'FAKE column').click();
            assert.deepEqual([await dialog(page).locator('p').allTextContents(), await listed(page)],
                [[ASK, 'Answers that would be replaced: 3'], ['High boots: ticked', 'Hours: 7x', 'Town at home: FAKE other']]);
            await answer(page, 'No');
            assert.deepEqual([await ticked(page), await values(page, 'guide', 'hours', 'homeTown', 'startTime')], [['bootsHigh'], ['', '7x', 'FAKE other', '']]);
            await button(page, 'FAKE column').click();
            await answer(page, 'Yes');
            await eventualValue(page, 'startTime', '10:00');
            assert.deepEqual([await ticked(page), await values(page, 'guide', 'hours', 'homeTown')], [['bootsLow', 'marked', 'markedAgain'], ['FAKE Ash', '4', 'FAKE town']]);
            assert.equal(await dialog(page).count(), 0);
        });

        it('asks nothing when it only fills what has no answer yet, or enters what is there', async () => {
            const page = await opened({bootsLow: true, guide: 'FAKE Ash', homeTown: 'FAKE town', marked: true}, {bootsNone: 'false', bootsLow: 'false', bootsHigh: 'false', homeTown: 'FAKE town', marked: 'false'});
            await button(page, 'FAKE column').click();
            await eventualValue(page, 'startTime', '10:00');
            assert.deepEqual([await ticked(page), await values(page, 'guide', 'homeTown'), await dialog(page).count()], [['bootsLow', 'marked', 'markedAgain'], ['FAKE Ash', 'FAKE town'], 0]);
        });

        it('does not count an answer with which the package begins every new record, in a saved record either', async () => {
            const begins = data => { data.behaviour.prefill = [{item: 'bootsNone', value: true}, {item: 'homeTown', value: 'FAKE town'}]; };
            const page = await opened({bootsLow: true, guide: 'FAKE Ash', homeTown: 'FAKE village'}, {bootsNone: 'true', homeTown: 'FAKE town'}, {change: begins});
            await button(page, 'FAKE column').click();
            await eventualValue(page, 'startTime', '10:00');
            assert.deepEqual([await ticked(page), await values(page, 'guide', 'homeTown'), await dialog(page).count()], [['bootsLow'], ['FAKE Ash', 'FAKE village'], 0]);
            const other = await opened({bootsLow: true, homeTown: 'FAKE village'}, {bootsHigh: 'true', homeTown: 'FAKE town'}, {change: begins});
            await button(other, 'FAKE column').click();
            assert.deepEqual(await listed(other), ['High boots: ticked'], 'what somebody has recorded instead counts');
        });

        it('changes nothing when one of its questions is locked, and names it', async () => {
            const page = await opened({guide: 'FAKE Ash', summary: 'FAKE sum', homeTown: 'FAKE town'}, {sealed: 'true', summary: 'FAKE old', homeTown: 'FAKE other'});
            await button(page, 'FAKE column').click();
            assert.deepEqual([await dialog(page).locator('p').allTextContents(), await listed(page)], [['Nothing was changed, because these questions cannot be changed now:'], ['Summary']]);
            await answer(page, 'OK');
            assert.deepEqual([await values(page, 'guide', 'summary', 'homeTown', 'startTime'), await dialog(page).count(), await state(page).textContent()], [['', 'FAKE old', 'FAKE other', ''], 0, '']);
        });

        it('changes nothing either when the answer that would have to go is locked', async () => {
            const lock = data => data.behaviour.dependencies.push({items: ['bootsHigh'], when: {item: 'sealed'}, effect: 'lock'});
            const page = await opened({guide: 'FAKE Ash', bootsLow: true}, {sealed: 'true', bootsHigh: 'true'}, {change: lock});
            await button(page, 'FAKE column').click();
            assert.deepEqual(await listed(page), ['High boots']);
            await answer(page, 'OK');
            assert.deepEqual([await ticked(page), await values(page, 'guide', 'startTime')], [['bootsHigh', 'sealed'], ['', '']]);
        });

        it('is not stopped by a locked question that has the answer already', async () => {
            const page = await opened({guide: 'FAKE Ash', summary: 'FAKE old'}, {sealed: 'true', summary: 'FAKE old'});
            await button(page, 'FAKE column').click();
            await eventualValue(page, 'startTime', '10:00');
            assert.deepEqual([await values(page, 'guide'), await dialog(page).count()], [['FAKE Ash'], 0]);
        });

        it('enters the rest beside a locked question, without a question before it, when the package does not ask', async () => {
            const page = await opened({guide: 'FAKE Ash', summary: 'FAKE sum', homeTown: 'FAKE town'}, {sealed: 'true', summary: 'FAKE old', homeTown: 'FAKE other'}, {confirmReplace: null});
            await button(page, 'FAKE column').click();
            await dialog(page).getByText('Summary is locked and was not changed.').waitFor();
            await answer(page, 'OK');
            await eventualValue(page, 'startTime', '10:00');
            assert.deepEqual(await values(page, 'guide', 'summary', 'homeTown'), ['FAKE Ash', 'FAKE old', 'FAKE town']);
        });
    });

    it('applies several assignments together, clears after a question, and can be stopped', async () => {
        const page = await openKite();
        await fill(page, {line1: 'left'});
        await button(page, 'Swap lines').click();
        await eventualValue(page, 'line2', 'left');
        assert.equal(await field(page, 'line1').inputValue(), '');
        assert.equal(await button(page, 'Wipe lines').isDisabled(), true);
        await fill(page, {line1: 'right'});
        await button(page, 'Wipe lines').click();
        await answer(page, 'Cancel');
        assert.equal(await field(page, 'line1').inputValue(), 'right');
        await button(page, 'Wipe lines').click();
        await answer(page, 'Continue');
        await dialog(page).getByText('The lines are empty.').waitFor();
        await answer(page, 'OK');
        await eventualValue(page, 'line1', '');
        await button(page, 'Calculate pull').click();
        await dialog(page).getByText('There is no wind.').waitFor();
        await answer(page, 'OK');
        await fill(page, {wind: '7'});
        await button(page, 'Calculate pull').click();
        await eventualValue(page, 'pull', '14');
    });

    it('reacts to events and shortcuts', async () => {
        const page = await openKite();
        await fill(page, {wind: '61'});
        await field(page, 'gust').focus();
        await dialog(page).getByText('Very strong wind.').waitFor();
        await answer(page, 'OK');
        await page.getByText('Do not fly.').waitFor();
        await page.keyboard.press('Alt+R');
        await eventually(async () => assert.equal(await focused(page), 'remark'));
        assert.equal(await field(page, 'wind').isVisible(), false);
        await page.keyboard.type('one');
        await page.keyboard.press('Enter');
        await page.keyboard.press('Shift+Enter');
        await page.keyboard.type('two');
        assert.equal(await field(page, 'remark').inputValue(), 'one\ntwo');
        assert.equal(await page.locator('.nf-lines').textContent(), 'one\ntwo');
        await page.keyboard.press('Control+S');
        await saved(page);
        assert.equal(backend.bodies('nativeSave')[0].set.wind, '61');
    });

    it('shows the lines while somebody types, and one line afterwards where the answer is one', async () => {
        const data = pageData(directory('kite-club'), KITE);
        Object.assign(data.layout.controls.remark, {newline: 'blank'});
        const page = await openData(data, {assets: directory('kite-club')});
        const remark = field(page, 'remark');
        await page.keyboard.press('Alt+R');
        await eventually(async () => assert.equal(await focused(page), 'remark'));
        await page.keyboard.type('one\ntwo');
        assert.equal(await remark.inputValue(), 'one\ntwo');
        await page.keyboard.press('Control+S');
        await saved(page);
        assert.equal(backend.bodies('nativeSave')[0].set.remark, 'one two');
        await remark.blur();
        assert.equal(await remark.inputValue(), 'one two');
    });

    it('opens pages under a condition, regions and help', async () => {
        const page = await openKite();
        const about = page.locator('nav').first().getByRole('button', {name: 'About'});
        assert.equal(await about.isVisible(), false);
        await field(page, 'tail').check();
        await about.click();
        await page.getByText('About tails.').waitFor();
        assert.equal(await about.getAttribute('aria-current'), 'page');
        await button(page, 'Back to the flight').click();
        await field(page, 'tail').waitFor();
        await button(page, 'Next').click();
        const more = button(page, 'More');
        await eventually(async () => assert.equal(await more.getAttribute('aria-expanded'), 'false'));
        assert.equal(await field(page, 'secret').isVisible(), false);
        await more.click();
        await field(page, 'secret').fill('unfolded');
        assert.equal(await more.getAttribute('aria-expanded'), 'true');
        await more.click();
        await page.locator('.nf-notice').getByText('unfolded').waitFor();
        await page.locator('.nf-notice').getByRole('button', {name: 'Show'}).click();
        await eventually(async () => assert.equal(await focused(page), 'secret'));
        await button(page, 'Previous').click();
        await page.getByRole('button', {name: 'Board'}).click();
        await dialog(page).getByText('The board shows the wind.').waitFor();
    });

    it('keeps help open beside the form in a window of its own, which follows the answers', async () => {
        const data = pageData(directory('kite-club'), {...KITE, record: {id: '7', isNew: false, isReadOnly: false}});
        Object.assign(data.behaviour.commands.about.steps[0], {window: {width: 400, height: 300}});
        data.behaviour.commands.about.steps[0].items.push({kind: 'element', tag: 'p', classes: ['shown'], items: ['Wind now: ', {kind: 'value', value: {item: 'wind'}, empty: 'none'}]});
        data.layout.styles.push({select: 'p.shown', set: {'color': 'rgb(1, 2, 3)'}});
        const page = await openData(data, {assets: directory('kite-club')});
        const board = page.getByRole('button', {name: 'Board'});
        const opened = page.waitForEvent('popup');
        await board.click();
        const help = await opened;
        const line = help.locator('p', {hasText: 'Wind now'});
        assert.match(await line.textContent(), /none/);
        assert.deepEqual([await help.title(), await help.locator('h1').textContent()], ['About the board', 'About the board']);
        assert.equal(await line.evaluate(element => element.ownerDocument.defaultView.getComputedStyle(element).color), 'rgb(1, 2, 3)');
        assert.doesNotMatch(await help.locator('body').textContent(), /FAKE-Moss/, 'a patient may look at it');
        await fill(page, {wind: '12', gust: '20'});
        await eventually(async () => assert.match(await line.textContent(), /12/));
        assert.equal(await dialog(page).count(), 0);
        await page.getByRole('button', {name: 'Next'}).first().click();
        await page.getByRole('button', {name: 'Previous'}).first().click();
        await board.click();
        assert.equal(context.pages().length, 2, 'the same window again');
        assert.equal(await help.locator('main').count(), 1);
        await fill(page, {wind: '13'});
        await eventually(async () => assert.match(await line.textContent(), /13/));
        await help.close();
        await board.click();
        await eventually(async () => assert.equal(context.pages().length, 2));
        await button(page, 'Save').click();
        await saved(page);
        await page.goto('about:blank');
        await eventually(async () => assert.equal(context.pages().length, 1));
    });

    it('shows that help in a dialog when the browser opens no window, also in a record that is only read', async () => {
        const data = pageData(directory('kite-club'), {...KITE, record: {id: '7', isNew: false, isReadOnly: true}, editor: {token: null}});
        Object.assign(data.behaviour.commands.about.steps[0], {window: {width: 400, height: 300}});
        const page = await openData(data, {assets: directory('kite-club')});
        const opened = page.waitForEvent('popup');
        await page.getByRole('button', {name: 'Board'}).click();
        await (await opened).close();
        await page.evaluate(() => { window.open = () => null; });
        await page.getByRole('button', {name: 'Board'}).click();
        await dialog(page).getByText('The board shows the wind.').waitFor();
    });

    it('reads from CARLOS, offers what was found and fills the form', async () => {
        const page = await openKite();
        backend.invoked.judges = {state: 'ok', rows: [{name: 'Heron', formattedName: 'FAKE Heron, H', phone: '555-0101'}, {name: 'Swift', formattedName: 'FAKE Swift, S', phone: '555-0102'}], message: null};
        await button(page, 'Next').click();
        await fill(page, {judge: 'FAKE S', judgePhone: '  '});
        await button(page, 'Find a judge').click();
        await answer(page, 'FAKE Swift, S');
        await eventualValue(page, 'judge', 'FAKE Swift, S');
        assert.equal(await field(page, 'judgePhone').inputValue(), '555-0102');
        const [body] = backend.bodies('nativeInvoke');
        assert.deepEqual([body.operation, body.input, body.token], ['judges', {query: 'FAKE S'}, 'token-0']);
        assert.match(body.receipt, /^[0-9a-f-]{36}$/);
        await button(page, 'Fill crew').click();
        await eventually(async () => assert.equal(await page.locator('[data-item=crewName]').count(), 2));
        assert.deepEqual(await page.locator('[data-item=crewName]').evaluateAll(controls => controls.map(({value}) => value)), ['30', '55']);
        await field(page, 'crewRole').dblclick();
        await dialog(page).getByLabel('Flyer').check();
        await dialog(page).getByLabel('Other').fill('Cook');
        await answer(page, 'OK');
        await eventualValue(page, 'crewRole', 'Flyer/Cook');
    });

    it('shows a reference without an address as plain text, and no button for anything else that has none', async () => {
        const looks = {'FAKE Rules': 'element', 'FAKE Handbook': 'link', 'FAKE Guide': 'button'};
        const make = async (to, links, ...before) => {
            const data = pageData(directory('kite-club'), {...KITE, links});
            data.behaviour.links = {...data.behaviour.links, rules: {to}};
            data.behaviour.commands.read = {readOnly: true, steps: [...before, {do: 'open', link: 'rules'}]};
            data.behaviour.events.push({on: 'key', key: 'Alt+L', command: 'read'});
            data.layout.pages[0].items.unshift(...Object.entries(looks).map(([name, look]) => look === 'element'
                ? {kind: 'element', tag: 'span', attributes: {role: 'button', tabindex: '0'}, command: 'read', classes: ['rules'], items: [name]}
                : {kind: 'button', appearance: look, command: 'read', label: name}));
            data.layout.styles = [...data.layout.styles ?? [], {select: '.rules', set: {color: '#0000ee', cursor: 'pointer', 'text-decoration': 'underline'}}];
            return openData(data, {assets: directory('kite-club')});
        };
        const isButton = (page, name) => page.getByRole('button', {name, exact: true}).count();
        const page = await make('reference', {});
        for (const name of Object.keys(looks)) {
            assert.equal(await isButton(page, name), 0, name);
            const place = page.getByText(name, {exact: true});
            const {own, around, index, tag} = await place.evaluate(node => {
                const look = element => { const {color, textDecorationLine: line} = getComputedStyle(element); return {color, line}; };
                return {own: {...look(node), cursor: getComputedStyle(node).cursor}, around: look(node.parentElement), index: node.tabIndex, tag: node.localName};
            });
            assert.deepEqual({own, index, tag}, {own: {color: around.color, line: 'none', cursor: 'auto'}, index: -1, tag: 'span'}, name);
            await place.click();
            assert.equal(await dialog(page).count(), 0, name);
        }
        const linked = await make('reference', {rules: {url: '/carlos/lookup'}});
        for (const name of Object.keys(looks)) assert.equal(await isButton(linked, name), 1, name);
        // A form that the province does not have, behind a message that says that it opens.
        const promise = {do: 'alert', message: 'FAKE a window opens now'};
        for (const before of [[], [promise]]) {
            const without = await make('form', {}, ...before);
            for (const [name, look] of Object.entries(looks)) {
                assert.equal(await isButton(without, name), 0, name);
                assert.equal(await without.getByText(name, {exact: true}).isVisible(), look === 'element', 'what stands on the page as a text stays');
            }
            const known = await make('form', {rules: {url: '/carlos/lookup'}}, ...before);
            for (const name of Object.keys(looks)) assert.equal(await isButton(known, name), 1, name);
        }
        // Without a button, such as with a key, the page still answers.
        const denied = await make('lab.results', {});
        await denied.keyboard.press('Alt+L');
        await dialog(denied).getByText('This is not available for this record.').waitFor();
    });

    it('follows the addresses that a save gives, and offers what opens the record before there is one', async () => {
        const data = pageData(directory('kite-club'), {...KITE, links: {}});
        data.behaviour.links = {...data.behaviour.links, bill: {to: 'billing.new'}};
        data.behaviour.commands = {...data.behaviour.commands, bill: {steps: [{do: 'open', link: 'bill', saved: true}]},
            mayBill: {steps: [{do: 'open', link: 'bill', saved: true, when: {eq: [1, 1]}}]}};
        data.layout.pages[0].items.push({kind: 'button', command: 'bill', label: 'FAKE bill'}, {kind: 'button', command: 'mayBill', label: 'FAKE bill now and then'});
        const page = await openData(data, {assets: directory('kite-club')});
        const offered = async () => [await button(page, 'FAKE bill').isVisible(), await button(page, 'FAKE bill now and then').isVisible()];
        assert.deepEqual(await offered(), [true, true]);
        const save = async links => {
            backend.next('nativeSave', async carryOut => {
                const [status, reply] = await carryOut();
                return [status, {...reply, links}];
            });
            await fill(page, {line1: 'FAKE ' + Object.keys(links).length});
            await button(page, 'Save').click();
            await saved(page);
        };
        await save({});
        await eventually(async () => assert.deepEqual(await offered(), [false, true]));
        await save({bill: {url: '/carlos/lookup'}});
        await eventually(async () => assert.deepEqual(await offered(), [true, true]));
    });

    it('tells the window that opened it which record was saved, and nothing to a window of another site', async () => {
        await openWalk();
        const opener = await context.newPage();
        await opener.goto(server.origin + '/carlos/lookup');
        await opener.evaluate(() => {
            window.told = [];
            addEventListener('carlos:form-saved', ({detail}) => window.told.push({...detail}));
        });
        const data = pageData(directory('river-walk'));
        const opened = opener.waitForEvent('popup');
        await opener.evaluate(address => { window.open(address); }, server.origin + backend.add(data));
        const page = await opened;
        await page.waitForSelector('#native-form[data-state]');
        const save = async words => {
            await fill(page, {guide: words});
            await button(page, 'Save').click();
            await saved(page);
        };
        await save('FAKE one');
        const first = {form: data.form.id, record: '501', demographicNo: '1'};
        assert.deepEqual(await opener.evaluate(() => window.told), [first]);
        await save('FAKE two');
        assert.deepEqual(await opener.evaluate(() => window.told), [first, {...first, record: '502'}]);
        const otherSite = await new Promise((resolve, reject) => {
            const http = require('node:http');
            const other = http.createServer((req, res) => {
                res.writeHead(200, {'Content-Type': 'text/html; charset=utf-8'});
                res.end('<!doctype html><title>FAKE other site</title>');
            });
            other.once('error', reject);
            other.listen(0, '127.0.0.1', () => resolve({
                origin: `http://127.0.0.1:${other.address().port}`,
                stop: () => new Promise(done => other.close(done))
            }));
        });
        try {
            // nosemgrep: javascript.playwright.security.audit.playwright-goto-injection.playwright-goto-injection -- test-owned server bound to literal 127.0.0.1 with fixed root path
            await opener.goto(otherSite.origin + '/');
            await opener.evaluate(() => {
                window.told = [];
                addEventListener('carlos:form-saved', ({detail}) => window.told.push({...detail}));
            });
            await save('FAKE three');
            assert.deepEqual(await opener.evaluate(() => window.told), []);
        } finally {
            await otherSite.stop();
        }
        await opener.close();
        await save('FAKE four');
        assert.equal(await page.locator('.nf-notice').count(), 0);
        await page.close();
    });

    it('has the chart window refresh its lists after a save, and of the saves in time after the first one', async () => {
        const data = pageData(directory('kite-club'), KITE);
        data.behaviour.lifecycle.autosave.seconds = 1;
        const page = await openData(data, {assets: directory('kite-club')});
        const calls = () => page.evaluate(() => window.calls);
        await page.evaluate(() => {
            window.calls = [];
            window.refreshEncounterForms = (own, patient, onFailure) => {
                window.calls.push([own === window, patient]);
                window.failLater = onFailure;
                return window.outcome;
            };
        });
        const outdated = page.locator('[data-notice=chart-window]');
        /** Enters a text and presses the button in one moment, so that no save in time can come between. */
        const save = text => button(page, 'Save').evaluate((pressed, line) => {
            const input = document.querySelector('#native-form [data-item=line1]');
            input.value = line;
            for (const type of ['input', 'change']) input.dispatchEvent(new Event(type, {bubbles: true}));
            pressed.click();
        }, text);
        await fill(page, {line1: 'FAKE one'});
        await saved(page);
        assert.deepEqual(await calls(), [[true, '1']], 'the first save made the record');
        await fill(page, {line1: 'FAKE two'});
        await eventually(async () => assert.equal(backend.bodies('nativeSave').length, 2), 5000);
        await saved(page);
        assert.equal((await calls()).length, 1, 'not every few seconds');
        await save('FAKE three');
        await eventually(async () => assert.equal((await calls()).length, 2));
        assert.equal(await outdated.count(), 0);
        await page.evaluate(() => window.failLater());
        await outdated.waitFor();
        await outdated.getByRole('button').click();
        await page.evaluate(() => { window.outcome = false; });
        await save('FAKE four');
        await outdated.waitFor();
        await page.evaluate(() => { window.outcome = true; });
        await save('FAKE five');
        await eventually(async () => assert.equal((await calls()).length, 4));
        assert.equal(await outdated.count(), 0, 'the chart shows it now');
    });

    it('tells a page of another site nothing about the form, and leaves it no way back to it', async () => {
        const other = await start();
        try {
            const data = pageData(directory('kite-club'), {...KITE, links: {away: {url: other.origin + '/carlos/lookup'}, own: {url: '/carlos/lookup'}}});
            for (const command of ['away', 'own']) {
                data.behaviour.links[command] = {to: 'specialist.lookup'};
                data.behaviour.commands[command] = {steps: [{do: 'open', link: command}, {do: 'alert', message: 'FAKE opened'}]};
                data.layout.pages[0].items.push({kind: 'button', command, label: command});
            }
            const page = await openData(data, {assets: directory('kite-club')});
            const seen = [];
            for (const command of ['away', 'own']) {
                const popup = page.context().waitForEvent('page');
                await button(page, command).click();
                const opened = await popup;
                await opened.waitForLoadState();
                seen.push(await opened.evaluate(() => [window.opener !== null, document.referrer !== '']));
                await dialog(page).getByText('FAKE opened').waitFor();
                await answer(page, 'OK');
                await opened.close();
            }
            assert.deepEqual(seen, [[false, false], [true, true]]);
        } finally {
            await other.stop();
        }
    });

    it('opens the window of a record with the number of its last save, and not before there is one', async () => {
        const url = '/carlos/lookup?name=FAKE%20a%26b';
        const linksOf = id => ({...id && {ofRecord: {url: url + '&formId=' + id}}, alsoWithout: {url: url + '&formId=' + (id ?? 0)}});
        const data = pageData(directory('kite-club'), {...KITE, links: linksOf(null)});
        for (const command of ['ofRecord', 'alsoWithout']) {
            data.behaviour.links[command] = {to: 'specialist.lookup'};
            data.behaviour.commands[command] = {steps: [{do: 'open', link: command, ...command === 'ofRecord' ? {saved: true} : {}}]};
            data.layout.pages[0].items.push({kind: 'button', command, label: command});
        }
        const page = await openData(data, {assets: directory('kite-club')});
        [...backend.forms.values()].at(-1).linksOf = linksOf;
        const opened = async name => {
            const popup = page.waitForEvent('popup');
            await button(page, name).click();
            const other = await popup;
            await other.waitForLoadState();
            const {searchParams} = new URL(other.url());
            await other.close();
            return [searchParams.get('formId'), searchParams.get('name')];
        };
        await button(page, 'ofRecord').click();
        await dialog(page).getByText('Save the form first.').waitFor();
        await answer(page, 'OK');
        assert.deepEqual(await opened('alsoWithout'), ['0', 'FAKE a&b'], 'its address says what stands for a form without a record');
        for (const number of ['501', '502']) {
            await fill(page, {line1: 'FAKE ' + number});
            await button(page, 'Save').click();
            await eventually(() => assert.equal(backend.bodies('nativeSave').length, Number(number) - 500));
            await saved(page);
            for (const name of ['ofRecord', 'alsoWithout']) assert.deepEqual(await opened(name), [number, 'FAKE a&b']);
        }
    });

    it('takes a value from another window', async () => {
        const data = pageData(directory('kite-club'), {...KITE, links: {clubList: {url: '/carlos/lookup', width: 500, height: 400}}});
        const page = await openData(data, {assets: directory('kite-club')});
        await button(page, 'Next').click();
        const popup = page.waitForEvent('popup');
        await button(page, 'Club list').click();
        await (await popup).locator('#choose').click().catch(() => {});
        await eventualValue(page, 'judge', 'FAKE Kestrel');
        assert.equal(await dialog(page).count(), 0);
        const second = page.waitForEvent('popup');
        await button(page, 'Club list').click();
        await (await second).close();
        await eventually(async () => assert.equal(await dialog(page).count(), 0));
        assert.equal(await field(page, 'judge').inputValue(), 'FAKE Kestrel');
        assert.equal(await page.evaluate(() => 'receiveNativeReferral' in window), false);
    });

    it('takes one value, and only from the window that it opened', async () => {
        const page = await openData(pageData(directory('kite-club'), {...KITE, links: {clubList: {url: '/carlos/lookup?x=1', width: 500, height: 400}}}), {assets: directory('kite-club')});
        await button(page, 'Next').click();
        await page.evaluate(() => {
            const {open} = window;
            window.open = (...given) => window.picker = open.apply(window, given);
        });
        const popup = page.waitForEvent('popup');
        await button(page, 'Club list').click();
        const isGone = (await popup).waitForEvent('close');
        await dialog(page).waitFor();
        const choice = name => ['77', name, 'FAKE street', '555-0100', ''];
        assert.equal(await page.evaluate(given => window.receiveNativeReferral(window, given), choice('FAKE Owl')), false, 'from the form itself');
        await page.evaluate(() => { window.postMessage({type: 'carlos-form-lookup', fields: {formattedName: 'FAKE Owl'}}, location.origin); });
        await page.waitForTimeout(300);
        assert.equal(await dialog(page).count(), 1, 'it still waits');
        assert.deepEqual(await page.evaluate(all => all.map(given => window.receiveNativeReferral(window.picker, given)), ['FAKE Kestrel', 'FAKE Merlin'].map(choice)), [true, false]);
        await eventualValue(page, 'judge', 'FAKE Kestrel');
        await isGone;
        assert.equal(await dialog(page).count(), 0);
    });

    it('can still save after a command that failed', async () => {
        const data = pageData(directory('kite-club'), KITE);
        data.behaviour.commands.report.steps[0].report = 'nowhere';
        const page = await openData(data, {assets: directory('kite-club')});
        await fill(page, {line1: 'x'});
        await button(page, 'PDF').click();
        await page.getByRole('alert').getByText(/nowhere/).waitFor();
        await button(page, 'Save').click();
        await saved(page);
        assert.equal(faults.length, 1);
        faults = [];
    });

    it('leaves what somebody has typed in a question that it only fills when it is empty, also when that is no value yet', async () => {
        const data = pageData(directory('river-walk'));
        data.behaviour.commands = {suggest: {steps: [{do: 'assign', assign: [{item: 'distance', value: '5', ifEmpty: true}, {item: 'hours', value: '2', ifEmpty: true}]}]}};
        data.layout.pages[0].items.push({kind: 'button', command: 'suggest', label: 'FAKE suggest'});
        const page = await openData(data);
        await fill(page, {distance: '7x'});
        await button(page, 'FAKE suggest').click();
        await eventualValue(page, 'hours', '2');
        assert.equal(await field(page, 'distance').inputValue(), '7x');
    });

    it('ticks and clears a long list with one click, but ticks nothing that a filter has taken off the screen', async () => {
        const data = pageData(directory('kite-club'), KITE);
        const names = [...Array(13).keys()].map(number => (number < 5 ? 'FAKE red ' : 'FAKE blue ') + number);
        data.behaviour.commands.pickMany = {steps: [{do: 'choose', options: names, multiple: true, as: 'many'}, {do: 'assign', assign: [{item: 'remark', value: {join: ['/', {var: 'many'}]}}]}]};
        data.layout.pages[0].items.push({kind: 'button', command: 'pickMany', label: 'FAKE many'});
        const page = await openData(data, {assets: directory('kite-club')});
        const pick = async (...steps) => {
            await button(page, 'FAKE many').click();
            assert.equal(await dialog(page).getByRole('searchbox').evaluate(input => input === document.activeElement), true);
            for (const step of steps) await (step.startsWith('FAKE') ? dialog(page).getByRole('searchbox').fill(step) : dialog(page).getByRole('button', {name: step, exact: true}).click());
            await answer(page, 'OK');
        };
        await pick('FAKE red', 'Select all');
        await eventualValue(page, 'remark', names.slice(0, 5).join('/'));
        await pick('Select all', 'FAKE red', 'None', 'Select all');
        await eventualValue(page, 'remark', names.slice(0, 5).join('/'));
        await pick('Select all');
        await eventualValue(page, 'remark', names.join('/'));
    });

    it('stops saving after an error in the middle of an edit, and shows what was not saved', async () => {
        const page = await openKite();
        // Any part of the page that fails while an edit is shown: what is on the page may differ from the answers.
        await page.evaluate(() => {
            const original = SVGElement.prototype.setAttribute;
            document.querySelector('.nf-plot').ownerDocument.createElementNS = () => { SVGElement.prototype.setAttribute = original; throw new Error('FAKE fault'); };
        });
        await fill(page, {wind: '50'});
        await page.getByRole('alert').getByText(/The form stopped because of an error.*FAKE fault/).waitFor();
        await page.getByRole('alert').getByText('Your unsaved answers').click();
        await page.getByRole('alert').getByText('Wind: 50').waitFor();
        await page.keyboard.press('Tab');
        const save = button(page, 'Save');
        if (await save.isEnabled()) await save.click();
        await page.waitForTimeout(200);
        assert.equal(backend.bodies('save').length, 0);
        assert.ok(faults.length > 0 && faults.every(text => text.includes('FAKE fault')), faults.join('; '));
        faults = [];
    });

    it('draws the plot with its points and says the values in words', async () => {
        const page = await openKite();
        const plot = page.locator('.nf-plot');
        const before = await plot.locator('svg *').count();
        await fill(page, {wind: '50', gust: '60'});
        assert.ok(await plot.locator('svg *').count() > before);
        assert.match(await plot.textContent(), /This flight/);
        await fill(page, {gust: '95', wind: '90'});
        await eventually(async () => assert.match(await plot.textContent(), /Not on the chart: .*This flight/));
    });

    it('draws a point under a condition when an answer makes it true, and names it nowhere before', async () => {
        const data = pageData(directory('kite-club'), KITE);
        const [plot] = Object.values(data.plots);
        plot.series = [{points: [{x: {item: 'wind'}, y: {item: 'gust'}, label: 'FAKE point', when: {eq: [{item: 'line1'}, 'draw']}}]}];
        const page = await openData(data, {assets: directory('kite-club')});
        await fill(page, {wind: '50', gust: '60'});
        assert.doesNotMatch(await page.locator('.nf-plot').textContent(), /FAKE point/);
        await fill(page, {line1: 'draw'});
        await eventually(async () => assert.equal(await page.locator('.nf-plot-point').count(), 1));
        assert.match(await page.locator('.nf-plot').textContent(), /FAKE point/);
    });

    describe('with a picture that cannot be loaded', () => {
        const WORDS = 'A picture of this form could not be loaded. Do not use this part without it.';
        const BOARD = 'assets/board.png';
        const opened = async (change = () => {}, options) => {
            backend.lostAssets.add(BOARD);
            const data = pageData(directory('kite-club'), {...KITE, record: {id: '7', isNew: false}, answers: {values: {wind: ['VALUE', '50'], gust: ['VALUE', '60']}, rows: {}}});
            const picture = data.layout.pages.flatMap(({items}) => items).find(({kind}) => kind === 'image');
            for (const page of data.layout.pages) page.items = page.items.filter(item => item !== picture);
            data.layout.pages[0].items.push(picture);
            delete picture.command;
            change(data, picture);
            return openData(data, {assets: directory('kite-club'), ...options});
        };
        const atPlace = page => page.locator('.nf-sheet .nf-no-picture');
        const again = place => place.getByRole('button', {name: /Load it again$/});

        for (const where of ['beside it', 'of the notice']) it('says so at its place and in a notice, and has it after the button ' + where + ' was pressed, which is no edit', async () => {
            const page = await opened();
            const told = notice(page, WORDS);
            await told.waitFor();
            assert.deepEqual([await told.getByRole('listitem').allTextContents(), await atPlace(page).allTextContents()], [['Board'], [WORDS + ' Load it again']]);
            assert.equal(await page.getByRole('img', {name: 'Board'}).count(), 0);
            const button = again(where === 'beside it' ? atPlace(page) : told);
            const answered = page.waitForResponse(response => response.url().includes(encodeURIComponent(BOARD)));
            await button.click();
            assert.equal((await answered).status(), 404);
            await eventually(async () => assert.deepEqual([await told.count(), await atPlace(page).isVisible(), await button.isEnabled()], [1, true, true]));
            backend.lostAssets.clear();
            await button.click();
            await told.waitFor({state: 'detached'});
            assert.equal(await atPlace(page).isVisible(), false);
            assert.ok(await page.getByRole('img', {name: 'Board'}).evaluate(image => image.naturalWidth) > 0);
            assert.equal(await state(page).textContent(), '');
            await fill(page, {line1: 'FAKE typed'});
            await button.waitFor({state: 'hidden'});
            await page.getByRole('button', {name: 'Save', exact: true}).first().click();
            await saved(page);
            assert.deepEqual(backend.bodies('nativeSave').map(({set}) => set), [{line1: 'FAKE typed'}]);
        });

        it('lets the clinician save meanwhile, and has the words on paper, without the button', async () => {
            const page = await opened();
            await atPlace(page).waitFor();
            await fill(page, {line1: 'FAKE typed'});
            await button(page, 'Save').click();
            await saved(page);
            await page.emulateMedia({media: 'print'});
            assert.equal(await atPlace(page).innerText(), WORDS);
            assert.equal(await notice(page, WORDS).isVisible(), false);
            await page.emulateMedia({media: 'screen'});
            backend.lostAssets.clear();
            await again(atPlace(page)).click();
            await atPlace(page).waitFor({state: 'hidden'});
            await page.emulateMedia({media: 'print'});
            assert.equal(await atPlace(page).isVisible(), false);
        });

        it('says nothing about a decoration', async () => {
            const page = await opened((data, picture) => { picture.alt = ''; });
            await page.waitForLoadState('networkidle');
            assert.ok(await page.locator('.nf-sheet img').evaluate(image => image.complete && !image.naturalWidth));
            assert.deepEqual([await page.locator('.nf-no-picture').count(), await notice(page, WORDS).count()], [0, 0]);
        });

        it('keeps the condition of its place', async () => {
            const page = await opened((data, picture) => { picture.when = {eq: [{item: 'line1'}, 'show']}; });
            await notice(page, WORDS).waitFor();
            assert.equal(await atPlace(page).isVisible(), false);
            await fill(page, {line1: 'show'});
            await atPlace(page).waitFor();
        });

        it('draws no points of a chart without the curves behind them, and lists their values instead', async () => {
            const page = await opened((data, picture) => {
                picture.alt = '';
                data.plots.windPlot.background = {asset: BOARD};
            });
            const plot = page.locator('.nf-plot');
            const values = plot.getByRole('list').filter({hasText: 'This flight'});
            const seen = async () => [await atPlace(page).isVisible(), await plot.locator('.nf-plot-area').isVisible(), (await values.boundingBox()).height > 5, await field(page, 'wind').inputValue()];
            await atPlace(page).waitFor();
            assert.deepEqual(await notice(page, WORDS).getByRole('listitem').allTextContents(), ['Wind and gust']);
            assert.deepEqual(await seen(), [true, false, true, '50']);
            await page.emulateMedia({media: 'print'});
            assert.deepEqual([await atPlace(page).innerText(), await plot.locator('.nf-plot-area').isVisible()], [WORDS, false]);
            await page.emulateMedia({media: 'screen'});
            backend.lostAssets.clear();
            await again(atPlace(page)).click();
            await atPlace(page).waitFor({state: 'hidden'});
            assert.deepEqual(await seen(), [false, true, false, '50']);
            assert.ok(await plot.locator('svg').isVisible());
            assert.ok(await plot.locator('.nf-plot-point').count() > 0);
        });

        it('says it in the window of a help text as well, and not longer than that is open', async () => {
            const page = await opened(data => {
                data.behaviour.commands.board = {readOnly: true, steps: [{do: 'help', title: 'FAKE board', asset: BOARD}]};
                data.layout.pages[0].items = [{kind: 'button', command: 'board', label: 'FAKE help'}, ...data.layout.pages[0].items.filter(({kind}) => kind !== 'image')];
            });
            await button(page, 'FAKE help').click();
            await dialog(page).getByText(WORDS).waitFor();
            await answer(page, 'Close');
            await eventually(async () => assert.equal(await notice(page, WORDS).count(), 0));
        });
    });
});

const notice = (page, text) => page.locator('.nf-notice', {hasText: text});
const unavailable = () => [503, {error: {code: 'unavailable', message: 'The database is busy.'}}];
/** The server carries the request out, and its answer never arrives. */
const lost = async (carryOut, body, response) => {
    await carryOut();
    // With a part of the answer the browser does not repeat the request by itself.
    response.writeHead(200, {'Content-Type': 'application/json'});
    response.write('{');
    setTimeout(() => response.destroy(), 20);
};

describe('a record that is made together with something else in the chart', () => {
    const openEpisode = more => openData(pageData(EPISODE, {results: {episodes: {state: 'ok', rows: [], message: null}}, ...more}));

    it('has the answers and the addresses of its save at once', async () => {
        const page = await openEpisode();
        backend.next('nativeSave', async carryOut => {
            const [status, reply] = await carryOut();
            return [status, {...reply, assigned: {episode: ['VALUE', '17']}, links: {bill: {url: '/carlos/lookup?claimReport=' + reply.record.id}}}];
        });
        await fill(page, {note: 'FAKE note'});
        const popup = page.waitForEvent('popup');
        await button(page, 'FAKE save and bill').click();
        const other = await popup;
        await other.waitForLoadState();
        assert.equal(new URL(other.url()).searchParams.get('claimReport'), '501');
        await other.close();
        assert.equal(await field(page, 'episode').textContent(), '17');
        await saved(page);
        // Nothing is left to be saved, so the second press goes on without another version.
        const again = page.waitForEvent('popup');
        await button(page, 'FAKE save and bill').click();
        await again;
        assert.equal(backend.bodies('nativeSave').length, 1);
        await fill(page, {note: 'FAKE more'});
        await button(page, 'Save').click();
        await eventually(() => assert.equal(backend.bodies('nativeSave').length, 2));
        assert.deepEqual(backend.bodies('nativeSave')[1].set, {note: 'FAKE more'});
    });

    it('offers an entry as soon as its save has made the episode, and leaves the number of it to the server', async () => {
        const page = await openEpisode({results: {episodes: {state: 'ok', rows: [], message: null}, colleagues: {state: 'ok', rows: [{number: '101', formattedName: 'FAKE-Fern, Ann'}], message: null}},
            facts: {'provider.number': '101'}, types: {facts: {today: 'date', 'provider.number': 'text'}}});
        const entry = button(page, 'FAKE add entry');
        assert.equal(await entry.count(), 0, 'no episode yet');
        backend.next('nativeSave', async carryOut => {
            const [status, reply] = await carryOut();
            return [status, {...reply, assigned: {episode: ['VALUE', '17']}}];
        });
        await fill(page, {note: 'FAKE note'});
        await button(page, 'Save').click();
        await saved(page);
        await entry.click();
        await dialog(page).getByRole('combobox', {name: 'FAKE provider', exact: true}).selectOption('FAKE-Fern, Ann');
        await dialog(page).getByRole('button', {name: 'FAKE save entry', exact: true}).click();
        await eventually(async () => assert.equal(await dialog(page).count(), 0));
        const asked = backend.bodies('nativeInvoke');
        assert.equal(asked.some(({operation}) => operation === 'episodes'), false, 'the number is known without another read');
        const [{input, token}] = asked.filter(({operation}) => operation === 'addEntry');
        assert.deepEqual([token, input], ['token-1', {status: 'given', date: '2026-06-15', provider: '101', never: false, 'extension.amount': null}]);
    });

    it('says before the first save that it has no address yet', async () => {
        const data = pageData(EPISODE);
        assert.deepEqual(data.links, {});
        data.behaviour.commands.bill = {steps: [{do: 'open', link: 'bill', saved: true}]};
        data.layout.pages[0].items.push({kind: 'button', command: 'bill', label: 'FAKE bill'});
        const page = await openData(data);
        await button(page, 'FAKE bill').click();
        await dialog(page).getByText('Save the form first.').waitFor();
        await answer(page, 'OK');
    });

    it('offers no entry in the chart in a record that is only read, or to a user who may not make it', async () => {
        const open = {results: {episodes: {state: 'ok', rows: [{id: '17'}], message: null}}, types: {results: {episodes: {id: 'text'}}}};
        const entry = page => page.getByRole('button', {name: 'FAKE add entry', includeHidden: true});
        for (const [more, isOffered] of [[{}, true], [{denied: []}, true], [{denied: ['other']}, true], [{denied: ['addEntry']}, false],
            [{record: {id: '7', isNew: false, isReadOnly: true}}, false]]) {
            const page = await openEpisode({...open, ...more});
            assert.equal(await entry(page).isVisible(), isOffered, JSON.stringify(more));
            await page.context().close();
        }
        // Also when a save has ended the work on the record.
        const page = await openEpisode(open);
        backend.next('nativeSave', async carryOut => {
            const [status, reply] = await carryOut();
            return [status, {...reply, record: {...reply.record, isReadOnly: true}, token: null, notices: [{severity: 'warning', text: 'FAKE read this'}]}];
        });
        await fill(page, {note: 'FAKE note'});
        await button(page, 'Save').click();
        await notice(page, 'FAKE read this').waitFor();
        await eventually(async () => assert.equal(await entry(page).isVisible(), false));
        // And after an error in the middle of an edit: what the page shows may differ from what an entry would take.
        const faulty = await openEpisode(open);
        await faulty.evaluate(() => {
            const {classList} = document.querySelector('.nf-state');
            classList.toggle = () => { delete classList.toggle; throw new Error('FAKE fault'); };
        });
        await fill(faulty, {note: 'FAKE note'});
        await faulty.getByRole('alert').getByText(/The form stopped because of an error.*FAKE fault/).waitFor();
        assert.equal(await entry(faulty).isVisible(), false);
        assert.equal(backend.bodies('nativeInvoke').length, 0);
        assert.ok(faults.length > 0 && faults.every(text => text.includes('FAKE fault')), faults.join('; '));
        faults = [];
    });
});

describe('leaving the form with the browser', () => {
    /** The form after another page of CARLOS, so that there is a way back. */
    const openAfter = async mode => {
        const data = pageData(directory('river-walk'));
        data.behaviour.lifecycle.autosave = {mode, seconds: 60};
        data.questions.summary.maxLength = 100000;
        const page = await openData(data);
        const address = page.url();
        await page.goto(server.origin + '/carlos/lookup');
        await page.goto(address);
        await page.waitForSelector('#native-form[data-state="open"]');
        return page;
    };
    const isAway = page => page.url().endsWith('/carlos/lookup');
    const WAYS = {back: page => page.evaluate(() => { setTimeout(() => history.back()); }), close: page => page.close({runBeforeUnload: true}),
        reload: page => page.evaluate(() => { setTimeout(() => location.reload()); })};
    /** Leaves in one way. @return whether the browser asked */
    const leave = async (page, way, isSure) => {
        let guard;
        const come = page.waitForEvent('dialog', {timeout: 3000}).then(dialog => { guard = dialog; });
        await WAYS[way](page);
        await come.catch(() => {});
        assert.equal(guard?.type() ?? 'beforeunload', 'beforeunload');
        await (isSure ? guard?.accept() : guard?.dismiss());
        // Chromium ignores another way out while it still deals with the answer to this one.
        if (guard && !isSure) await page.waitForTimeout(200);
        return guard !== undefined;
    };
    const asksAlways = async page => { for (const way of Object.keys(WAYS)) assert.equal(await leave(page, way, false), true, way); };

    for (const mode of ['draft', 'off']) {
        it(`asks while an answer is not saved, also after another page of the form was opened, drafts ${mode}`, async () => {
            const page = await openAfter(mode);
            await fill(page, {guide: 'FAKE guide'});
            await asksAlways(page);
            await page.getByRole('tab', {name: 'Notes'}).click();
            await asksAlways(page);
            await page.getByRole('tab', {name: 'Walk', exact: true}).click();
            assert.equal(await field(page, 'guide').inputValue(), 'FAKE guide');
        });

        it(`asks while a text is no answer yet, drafts ${mode}`, async () => {
            const page = await openAfter(mode);
            await field(page, 'walkDate').pressSequentially('14/0');
            await asksAlways(page);
            assert.equal(await field(page, 'walkDate').inputValue(), '14/0');
        });

        for (const [what, text] of [['', 'FAKE guide'], [' that would only make the record', null]]) it(`asks while a save${what} is running, and no longer after it, drafts ${mode}`, async () => {
            const page = await openAfter(mode);
            if (text) await fill(page, {guide: text});
            let release;
            const held = new Promise(resolve => { release = resolve; });
            backend.next('nativeSave', async carryOut => { await held; return carryOut(); });
            await button(page, 'Save').click();
            await waitForState(page, 'Saving');
            await asksAlways(page);
            release();
            await saved(page);
            assert.equal(backend.bodies('nativeSave').length, 1);
            assert.equal(await leave(page, 'back', true), false);
            await eventually(() => assert.equal(isAway(page), true));
        });
    }

    it('asks nothing when nothing is lost', async () => {
        const page = await openAfter('off');
        await fill(page, {guide: 'FAKE guide'});
        await fill(page, {guide: ''});
        assert.equal(await leave(page, 'back', false), false);
        await eventually(() => assert.equal(isAway(page), true));
    });

    it('offers the answers again to somebody who left all the same, with the last ones that were typed', async () => {
        const page = await openAfter('draft');
        const address = page.url();
        await fill(page, {guide: 'FAKE guide'});
        await field(page, 'guide').press('End');
        await field(page, 'guide').pressSequentially(' two');
        assert.equal(await leave(page, 'back', true), true);
        await eventually(() => assert.equal(isAway(page), true));
        await eventually(() => assert.equal(backend.bodies('nativeDraft').at(-1)?.set.guide, 'FAKE guide two'));
        await page.goto(address);
        await page.locator('.nf-notice', {hasText: 'unsaved answers from'}).getByRole('button', {name: 'Use them'}).click();
        await eventualValue(page, 'guide', 'FAKE guide two');
    });

    it('keeps also a long text when the clinician looks at another window', async () => {
        const page = await openAfter('draft');
        // More than a browser sends for a page that is being closed.
        const text = 'FAKE word '.repeat(7000).trim();
        await page.getByRole('tab', {name: 'Notes'}).click();
        await fill(page, {summary: text});
        await page.evaluate(() => {
            Object.defineProperty(document, 'visibilityState', {value: 'hidden', configurable: true});
            document.dispatchEvent(new Event('visibilitychange'));
        });
        await waitForState(page, 'kept privately');
        assert.equal(backend.bodies('nativeDraft')[0].set.summary, text);
    });
});

describe('words in the language of the reader', () => {
    const openFrench = change => {
        const data = pageData(VISIT);
        data.messages = JSON.parse(fs.readFileSync(path.join(VISIT, 'locale/fr.json'), 'utf8')).messages;
        data.form.language = 'fr';
        change?.(data);
        return openData(data);
    };

    it('name a button of a table with its question and its answer, because the word beside it says only the answer', async () => {
        const data = pageData(directory('river-walk'));
        // The words of the engine as CARLOS sends them.
        const bundle = Object.fromEntries(fs.readFileSync(path.join(__dirname, '../../src/main/resources/oscarResources_fr.properties'), 'utf8').split('\n')
            .filter(line => line.startsWith('form.engine.')).map(line => [line.slice(0, line.indexOf('=')), JSON.parse('"' + line.slice(line.indexOf('=') + 1).replaceAll('"', '\\"') + '"')]));
        Object.assign(data.messages, bundle);
        data.form.language = 'fr';
        Object.assign(data.questions.wet, {text: 'FAKE Pluie ?'});
        Object.assign(data.questions.path, {text: 'FAKE Chemin', options: [{code: 'G', display: 'Gravier'}, {code: 'B', display: 'Bois'}]});
        const cell = (item, option) => ({kind: 'element', tag: 'td', items: [{kind: 'field', item, option}]});
        const row = (...items) => ({kind: 'element', tag: 'tr', items});
        const own = [{kind: 'element', tag: 'table', items: [{kind: 'element', tag: 'tbody', items: [
            row({kind: 'element', tag: 'td', items: ['FAKE Pluie ?']}, cell('wet', 'yes'), cell('wet', 'no')), row({kind: 'element', tag: 'td', items: ['FAKE Chemin']}, cell('path', 'G'), cell('path', 'B'))]}]}];
        data.layout.pages = [{id: 'walk', label: 'FAKE', items: own}];
        for (const item of ['wet', 'path']) data.layout.controls[item] = {control: 'radio'};
        const page = await openData(data);
        const names = [];
        for (const name of ['FAKE Pluie ? : Oui', 'FAKE Pluie ? : Non', 'FAKE Chemin : Gravier', 'FAKE Chemin : Bois']) names.push([name, await page.getByRole('radio', {name, exact: true}).count()]);
        assert.deepEqual(names, names.map(([name]) => [name, 1]));
    });

    /** The words that begin on another line than the circle or box before them, or end on another one than the box after them, at every width of the element. */
    const apart = (line, isBefore = false) => line.evaluate((element, isBefore) => {
        const found = [];
        for (let width = 60; width < 700; width += 3) {
            element.style.width = width + 'px';
            for (const box of element.querySelectorAll('input:is([type="radio"], [type="checkbox"])')) {
                const texts = document.createTreeWalker(element, NodeFilter.SHOW_TEXT, text => /\S/.test(text.data) ? NodeFilter.FILTER_ACCEPT : NodeFilter.FILTER_SKIP);
                texts.currentNode = box;
                const text = isBefore ? texts.previousNode() : texts.nextNode();
                const at = text.data.search(isBefore ? /\S\s*$/ : /\S/);
                const letter = new Range();
                letter.setStart(text, at);
                letter.setEnd(text, at + 1);
                const [one, other] = [letter.getBoundingClientRect(), box.getBoundingClientRect()];
                if (one.top >= other.bottom - 1 || one.bottom <= other.top + 1) found.push(`${width}: ${text.data}`);
            }
        }
        element.style.width = '';
        return found;
    }, isBefore);

    for (const look of ['carlos', 'plain']) it('begin on the line of their circle, however narrow the column is: look ' + look, async () => {
        const data = pageData(directory('river-walk'), {answers: {values: {wet: ['VALUE', 'true'], path: ['VALUE', 'B']}, rows: {}}, record: {id: '7', isNew: false}});
        data.questions.path.options = [{code: 'G', display: 'FAKE Gravel'}, {code: 'B', display: 'FAKE Boards, and in the wood the bare ground'}];
        const place = (item, text) => ({kind: 'element', tag: 'p', items: [text + ' ', {kind: 'field', item}]});
        data.layout.pages = [{id: 'walk', label: 'FAKE', items: [place('wet', 'FAKE Has there been rain when walking in the last 7 days?'), place('path', 'FAKE What was the path made of?')]}];
        Object.assign(data.layout.controls, {wet: {control: 'yesno'}, path: {control: 'radio'}});
        data.layout.sheet = {...data.layout.sheet, look};
        const page = await openData(data);
        for (const media of ['screen', 'print']) {
            await page.emulateMedia({media});
            // Otherwise a filled circle at the end of a line stands beside the word of the answer before it.
            assert.deepEqual(await apart(page.locator('.nf-page')), [], media);
        }
        assert.deepEqual(await page.getByRole('radio').evaluateAll(radios => radios.map(({labels}) => labels[0].textContent.trim())), ['Yes', 'No', 'FAKE Gravel', 'FAKE Boards, and in the wood the bare ground']);
    });

    for (const look of ['carlos', 'plain']) it('begin on the line of their circle in the table of a page that has no design of its own: look ' + look, async () => {
        const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false}, answers: {values: {}, rows: {birds: [{key: '1', values: {birdName: ['VALUE', 'FAKE wren']}}]}}});
        const options = [{code: 'E', display: 'FAKE Egg shells beside the river'}, {code: 'N', display: 'FAKE Nest'}];
        Object.assign(data.questions.birdYoung, {type: 'choice', options});
        data.layout.controls.birdYoung = {control: 'radio'};
        // As DefaultPages.buttons() writes the answers of a choice into the cell of a row.
        const cells = data.layout.pages[1].items.find(({tag}) => tag === 'table').items.find(({tag}) => tag === 'tbody').items[0].items[0].items;
        cells.find(({items}) => items[0].item === 'birdYoung').items = options.map(({code, display}) => ({kind: 'element', tag: 'label', classes: ['nf-option'], items: [{kind: 'field', item: 'birdYoung', option: code}, ' ' + display]}));
        data.layout.sheet = {...data.layout.sheet, look};
        const page = await openData(data);
        await page.getByRole('tab', {name: 'Birds'}).click();
        const row = page.locator('.nf-rows tbody');
        assert.deepEqual(await row.getByRole('radio').evaluateAll(radios => radios.map(({labels}) => labels[0].textContent.trim())), options.map(({display}) => display));
        for (const media of ['screen', 'print']) {
            await page.emulateMedia({media});
            assert.deepEqual(await apart(page.locator('.nf-page', {has: page.locator('.nf-rows')})), [], media);
        }
    });

    // How a package holds a box and its own words together: the outer element does not break, the inner one does.
    for (const look of ['carlos', 'plain']) it('stay with a box in a package that asks for it, and a message about the answer still breaks its lines: look ' + look, async () => {
        const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false}});
        const span = (space, ...items) => ({kind: 'element', tag: 'span', style: {'white-space': space}, items});
        const line = together => ({kind: 'element', tag: 'p', items: [together({kind: 'field', item: 'marked'}, span('normal', 'FAKE marked by the river')), ' ', together({kind: 'field', item: 'birdsSeen'}, span('normal', 'FAKE birds'))]});
        data.layout.pages = [{id: 'walk', label: 'FAKE', items: [line((box, words) => span('nowrap', box, '\u00a0', words)), line((box, words) => span('nowrap', words, '\u00a0', box))]}];
        data.questions.birdsSeen = {...data.questions.marked, text: 'FAKE birds'};
        for (const item of ['marked', 'birdsSeen']) data.layout.controls[item] = {control: 'checkbox'};
        data.layout.sheet = {...data.layout.sheet, look};
        const LONG = 'FAKE The river is only marked where the walk was led by somebody who knows the way and has said so before the first day of the walk.';
        data.behaviour.checks = [{id: 'river', items: ['marked'], valid: {ne: [{item: 'marked'}, true]}, on: ['change'], scope: 'edited', severity: 'error', message: LONG}];
        const page = await openData(data);
        assert.deepEqual([await apart(page.locator('.nf-page p').first()), await apart(page.locator('.nf-page p').last(), true)], [[], []]);
        await field(page, 'marked').click();
        const message = page.locator('.nf-error', {hasText: LONG});
        await field(page, 'marked').hover();
        await message.waitFor();
        assert.equal(await message.evaluate(error => {
            const text = new Range();
            text.selectNodeContents(error);
            return text.getBoundingClientRect().right <= error.getBoundingClientRect().right + 1;
        }), true, 'the message is wider than its place');
    });

    it('come from the messages for options, the empty choice, a tooltip and a suggestion, and the answer stays its code', async () => {
        const page = await openFrench(({layout}) => {
            layout.navigation = {...layout.navigation, show: 'all'};
            layout.controls.comments = {...layout.controls.comments, suggestions: [{label: {text: 'byLetter'}, value: 'FAKE literal'}]};
            layout.pages.at(-1).items.push({kind: 'element', tag: 'p', attributes: {'aria-label': {text: 'byTelephone'}}, items: [{kind: 'mirror', item: 'contactMethod'}]});
        });
        const method = field(page, 'contactMethod');
        assert.deepEqual((await method.locator('option').allTextContents()).slice(0, 3), ['Aucun choix', 'Téléphone', 'Lettre']);
        assert.equal(await page.locator('label[title="Le jour où le patient a été vu"]').count(), 1);
        await method.selectOption('Téléphone');
        assert.equal(await method.inputValue(), 'phone');
        const copy = page.locator('p[aria-label="Téléphone"] [data-item="contactMethod"]');
        assert.equal(await copy.evaluate(node => node.selectedOptions?.[0].textContent ?? node.textContent), 'Téléphone');
        await field(page, 'comments').click();
        await page.getByRole('option', {name: 'Lettre', exact: true}).last().click();
        await eventualValue(page, 'comments', 'FAKE literal');
        assert.doesNotMatch(await page.locator('#native-form').textContent(), /object Object/);
    });
});

describe('a window for entries', () => {
    const ok = (...rows) => ({state: 'ok', rows, message: null});
    const LISTS = {episodes: ok({id: '17'}), entries: ok({dateText: 'FAKE 1 June', status: 'given'}),
        colleagues: ok({number: '101', formattedName: 'FAKE-Fern, Ann'}, {number: '102', formattedName: 'FAKE-Moss, Bo'})};
    const start = async (change = () => {}, more = {}) => {
        const data = pageData(EPISODE, {facts: {'provider.number': '102'}, types: {facts: {today: 'date', 'provider.number': 'text'}}, ...more, results: {...LISTS, ...more.results}});
        change(data);
        return openData(data);
    };
    const opened = async (change, more) => {
        const page = await start(change, more);
        await button(page, 'FAKE add entry').click();
        await dialog(page).waitFor();
        return page;
    };
    const enter = page => dialog(page).last().getByRole('button', {name: 'FAKE save entry', exact: true}).click();
    const entry = (page, name, role = 'textbox') => dialog(page).first().getByRole(role, {name, exact: true});
    const writes = () => backend.bodies('nativeInvoke').filter(({operation}) => operation === 'addEntry');
    const status = page => dialog(page).first().locator('.nf-entry-status');
    const gone = async page => {
        await eventually(async () => assert.equal(await dialog(page).count(), 0));
        if (!page.isClosed()) await page.evaluate(() => new Promise(resolve => setTimeout(resolve, 0))).catch(() => {});
    };
    const wrong = (page, name, role) => entry(page, name, role).evaluate(input => input.getAttribute('aria-invalid') === 'true'
        ? input.getAttribute('aria-describedby').split(' ').map(id => document.getElementById(id)).filter(node => node.getAttribute('role') === 'alert').map(node => node.textContent).join() : null);

    it('enters what is offered in the chart, reads the list again and leaves the record alone', async () => {
        const page = await opened();
        assert.equal(await dialog(page).getByRole('heading').textContent(), 'FAKE entry');
        assert.equal(await entry(page, 'FAKE done', 'radio').isChecked(), true);
        assert.equal(await entry(page, 'FAKE date').inputValue(), '2026-06-15');
        const provider = entry(page, 'FAKE provider', 'combobox');
        assert.deepEqual(await provider.locator('option').allTextContents(), ['', 'FAKE-Fern, Ann', 'FAKE-Moss, Bo', 'FAKE other person']);
        assert.equal(await provider.locator('option:checked').textContent(), 'FAKE-Moss, Bo');
        const name = entry(page, 'FAKE name');
        assert.equal(await name.count(), 0);
        await provider.selectOption('FAKE other person');
        await name.fill(' FAKE Person ');
        await provider.selectOption('FAKE-Fern, Ann');
        assert.equal(await name.count(), 0);
        await provider.selectOption('FAKE other person');
        assert.equal(await name.inputValue(), ' FAKE Person ', 'a changed mind costs nothing');
        await provider.selectOption('FAKE-Fern, Ann');
        await entry(page, 'FAKE amount').fill('1.50');
        await dialog(page).getByLabel('FAKE last one').check();
        backend.invoked.entries = ok({dateText: 'FAKE 15 June', status: 'given'});
        await enter(page);
        await gone(page);
        await page.getByText('FAKE 15 June').waitFor();
        await notice(page, 'CARLOS has confirmed this step').waitFor();
        const [{input}] = writes();
        assert.deepEqual(input, {status: 'given', date: '2026-06-15', provider: '101', never: true, 'extension.amount': '1.50'});
        assert.equal(await state(page).textContent(), '');
        assert.equal(await page.evaluate(() => document.activeElement.textContent), 'FAKE add entry');
        // The next window knows nothing of the one before.
        await button(page, 'FAKE add entry').click();
        assert.equal(await entry(page, 'FAKE amount').inputValue(), '');
        await provider.selectOption('FAKE other person');
        await name.fill(' FAKE Person ');
        await enter(page);
        await gone(page);
        assert.deepEqual([writes()[1].input.provider, writes()[1].input['extension.providerName']], ['-1', 'FAKE Person']);
        assert.equal(backend.chart.size, 2);
        assert.deepEqual([backend.bodies('nativeSave').length, backend.bodies('nativeDraft').length], [0, 0]);
    });

    it('ties every error to its field and sends nothing until all of them are gone', async () => {
        const page = await opened();
        const provider = entry(page, 'FAKE provider', 'combobox');
        await entry(page, 'FAKE date').fill('2026-13-01');
        assert.equal(await wrong(page, 'FAKE date'), null, 'not while somebody is typing');
        await entry(page, 'FAKE date').press('Tab');
        await provider.selectOption('');
        assert.equal(await wrong(page, 'FAKE date'), 'Enter a valid date as YYYY-MM-DD.');
        assert.equal(await wrong(page, 'FAKE provider', 'combobox'), 'Answer this question.');
        await provider.selectOption('FAKE other person');
        await entry(page, 'FAKE amount').fill('1,5');
        await enter(page);
        assert.equal(await wrong(page, 'FAKE name'), 'Answer this question.');
        assert.equal(await wrong(page, 'FAKE amount'), 'Enter a number, with a point for decimals.');
        assert.equal(await entry(page, 'FAKE date').evaluate(input => input === document.activeElement), true, 'the first one');
        await entry(page, 'FAKE date').fill('2026-06-01');
        assert.equal(await wrong(page, 'FAKE date'), null, 'gone with the last key');
        await entry(page, 'FAKE amount').fill('');
        await entry(page, 'FAKE name').fill('é'.repeat(61));
        await enter(page);
        assert.equal(await wrong(page, 'FAKE name'), 'This answer has 61 characters. At most 60 can be saved.');
        assert.equal(await wrong(page, 'FAKE amount'), null);
        await entry(page, 'FAKE name').fill('FAKE \u0001');
        await enter(page);
        assert.equal(await wrong(page, 'FAKE name'), 'This answer contains a character that cannot be saved.');
        assert.equal(writes().length, 0);
        await provider.selectOption('FAKE-Fern, Ann');
        await enter(page);
        await gone(page);
        assert.deepEqual(writes()[0].input, {status: 'given', date: '2026-06-01', provider: '101', never: false, 'extension.amount': null});
    });

    it('takes a year or a month where less than a whole day is known, and sends it in one form', async () => {
        const page = await opened(({behaviour: {commands}}) => {
            const {sections: [{fields}]} = Object.values(commands).flatMap(({steps}) => steps).find(step => step.do === 'enter');
            Object.assign(fields.find(({id}) => id === 'date'), {type: 'partialDate', value: {text: '2015-03'}});
        });
        const date = entry(page, 'FAKE date');
        assert.deepEqual(await date.evaluate(input => [input.value, input.placeholder]), ['2015-03', 'YYYY-MM-DD, YYYY-MM or YYYY']);
        const [room, needed] = await date.evaluate(input => {
            const [style, brush] = [getComputedStyle(input), document.createElement('canvas').getContext('2d')];
            brush.font = style.font;
            return [input.clientWidth - parseFloat(style.paddingLeft) - parseFloat(style.paddingRight), brush.measureText(input.placeholder).width];
        });
        assert.ok(room >= needed, `${needed}px of words in ${room}px`);
        await dialog(page).getByRole('button', {name: 'Choose a date: FAKE date'}).click();
        const picker = dialog(page).last();
        assert.deepEqual([await picker.getByLabel('Month', {exact: true}).inputValue(), await picker.getByLabel('Year', {exact: true}).inputValue()], ['2', '2015']);
        await picker.getByRole('button', {name: /March 9, 2015/}).click();
        await eventually(async () => assert.equal(await date.inputValue(), '2015-03-09'));
        for (const text of ['2015-13', '3/2015', '15', '2015-02-30']) {
            await date.fill(text);
            await date.press('Tab');
            assert.equal(await wrong(page, 'FAKE date'), 'Enter a valid date as YYYY-MM-DD, or only the year, or the year followed by the month.', text);
        }
        const found = {};
        for (const text of ['2015', '2015-03', '2015/3', '2015.3', '2015/3/9', ' 2015-03-09 ']) {
            await date.fill(text);
            await enter(page);
            await gone(page);
            found[text] = writes().at(-1).input.date;
            // After an entry the list is read again. Until then the button that opened the window does nothing.
            await eventually(async () => {
                if (!await dialog(page).count()) await button(page, 'FAKE add entry').click();
                assert.equal(await dialog(page).count(), 1);
            });
        }
        assert.deepEqual(found, {2015: '2015', '2015-03': '2015-03', '2015/3': '2015-03', '2015.3': '2015-03', '2015/3/9': '2015-03-09', ' 2015-03-09 ': '2015-03-09'});
    });

    it('asks before entries are lost, whichever way the window is left, and otherwise does not', async () => {
        const page = await opened();
        await page.keyboard.press('Escape');
        await gone(page);
        await button(page, 'FAKE add entry').click();
        await answer(page, 'Cancel');
        await button(page, 'FAKE add entry').click();
        await entry(page, 'FAKE amount').fill('5');
        for (const leave of [() => page.keyboard.press('Escape'), () => page.keyboard.press('Escape'), () => dialog(page).getByRole('button', {name: 'Cancel', exact: true}).click(),
            () => dialog(page).evaluate(box => { if (box.requestClose) box.requestClose(); else box.close(); }), () => dialog(page).evaluate(box => box.close())]) {
            await leave();
            await dialog(page).last().getByText('What you entered in this window is lost').waitFor();
            await answer(page, 'Stay');
            assert.equal(await dialog(page).count(), 1);
            assert.equal(await entry(page, 'FAKE amount').inputValue(), '5');
        }
        let asked = false;
        page.once('dialog', async guard => { asked = guard.type() === 'beforeunload'; await guard.dismiss(); });
        await page.close({runBeforeUnload: true});
        await eventually(async () => assert.equal(asked, true));
        await page.keyboard.press('Escape');
        await answer(page, 'Close');
        await gone(page);
        assert.equal(backend.requests.length, 0);
    });

    it('keeps the focus inside, starts at the first field and does not enter anything by a key in a field', async () => {
        const page = await opened();
        const isInside = () => page.evaluate(() => document.activeElement === document.body || document.querySelector('dialog[open]').contains(document.activeElement));
        assert.equal(await entry(page, 'FAKE done', 'radio').evaluate(input => input === document.activeElement), true);
        for (let index = 0; index < 12; index++) {
            await page.keyboard.press('Tab');
            assert.equal(await isInside(), true);
        }
        await entry(page, 'FAKE amount').press('Enter');
        await entry(page, 'FAKE date').press('Enter');
        assert.equal(await dialog(page).count(), 1);
        assert.equal(backend.requests.length, 0);
        await dialog(page).getByRole('button', {name: 'Choose a date: FAKE date'}).click();
        await dialog(page).last().getByRole('button', {name: /June 9, 2026/}).click();
        await eventually(async () => assert.equal(await entry(page, 'FAKE date').inputValue(), '2026-06-09'));
    });

    it('stays open with everything in it when CARLOS refuses, and makes another request of the corrected one', async () => {
        const page = await opened();
        await entry(page, 'FAKE amount').fill('5');
        backend.next('nativeInvoke', () => [422, {error: {code: 'check', message: 'FAKE The date is in the future.', items: []}}]);
        await enter(page);
        await eventually(async () => assert.equal(await status(page).textContent(), 'The entry was not saved. FAKE The date is in the future.'));
        assert.equal(await status(page).getAttribute('role'), 'alert');
        assert.equal(await entry(page, 'FAKE amount').isEnabled(), true);
        assert.equal(await entry(page, 'FAKE amount').inputValue(), '5');
        await entry(page, 'FAKE date').fill('2026-06-02');
        await enter(page);
        await gone(page);
        const [first, second] = writes();
        assert.notEqual(first.receipt, second.receipt);
        assert.deepEqual([backend.chart.size, second.input.date], [1, '2026-06-02']);
        assert.equal(await notice(page, 'The entry was not saved').count(), 0);
    });

    it('repeats only the same request after a lost answer, and locks what was entered', async () => {
        const page = await opened();
        await entry(page, 'FAKE amount').fill('5');
        backend.next('nativeInvoke', lost, lost, lost, lost);
        await enter(page);
        await eventually(async () => assert.match(await status(page).textContent(), /did not confirm this step/), 6000);
        assert.deepEqual(await dialog(page).locator('.nf-entries :is(input, select, button)').evaluateAll(all => all.filter(({disabled}) => !disabled).length), 0);
        assert.equal(await dialog(page).getByRole('button', {name: 'FAKE save entry'}).count(), 0);
        await dialog(page).getByRole('button', {name: 'Try again'}).click();
        await eventually(async () => assert.equal(writes().length, 4), 6000);
        await eventually(async () => assert.match(await status(page).textContent(), /did not confirm this step/), 6000);
        await dialog(page).getByRole('button', {name: 'Try again'}).click();
        await gone(page);
        assert.equal(writes().length, 5);
        for (const body of writes()) assert.deepEqual(body, writes()[0]);
        assert.equal(backend.chart.size, 1);
        assert.equal(await notice(page, 'did not confirm').count(), 0);
        await eventually(async () => assert.equal(backend.bodies('nativeInvoke').at(-1).operation, 'entries'));
    });

    it('goes on with the steps after it when the entry is confirmed only after the window was closed', async () => {
        const page = await opened();
        await entry(page, 'FAKE amount').fill('5');
        backend.next('nativeInvoke', lost, lost);
        await enter(page);
        await eventually(async () => assert.match(await status(page).textContent(), /did not confirm this step/), 6000);
        await dialog(page).getByRole('button', {name: 'Close', exact: true}).click();
        await gone(page);
        backend.invoked.entries = ok({dateText: 'FAKE 15 June', status: 'given'});
        await notice(page, 'did not confirm this step').getByRole('button', {name: 'Try again'}).click();
        await page.getByText('FAKE 15 June').waitFor();
        assert.equal(await notice(page, 'did not confirm').count(), 0);
        assert.equal(backend.chart.size, 1);
    });

    it('says that the entry is saved when only the list after it could not be read', async () => {
        const page = await opened();
        backend.next('nativeInvoke', carryOut => carryOut(), () => [200, {state: 'failed', rows: [], message: null}]);
        await enter(page);
        await gone(page);
        const told = notice(page, 'The entry is saved. Do not enter it again.');
        await told.waitFor();
        assert.doesNotMatch(await told.textContent(), /Nothing was changed/);
        assert.equal(await page.getByText('FAKE 1 June').count(), 1, 'the list of before');
        backend.invoked.entries = ok({dateText: 'FAKE 15 June', status: 'given'});
        await told.getByRole('button', {name: 'Try again'}).click();
        await page.getByText('FAKE 15 June').waitFor();
        assert.equal(backend.chart.size, 1);
    });

    it('makes one entry of a double click, and asks when the page is left while it is being made', async () => {
        const page = await opened();
        let release;
        const held = new Promise(resolve => { release = resolve; });
        backend.next('nativeInvoke', async carryOut => { await held; return carryOut(); });
        await dialog(page).getByRole('button', {name: 'FAKE save entry'}).dblclick();
        await page.keyboard.press('Escape');
        await eventually(async () => assert.equal(await status(page).textContent(), 'Saving…'));
        assert.equal(await dialog(page).count(), 1);
        const asked = page.waitForEvent('dialog');
        await page.close({runBeforeUnload: true});
        await (await asked).dismiss();
        release();
        await gone(page);
        assert.equal(writes().length, 1);
    });

    it('says after the end of the session to look in the chart, and keeps the entries readable', async () => {
        const page = await opened();
        await entry(page, 'FAKE amount').fill('5');
        backend.isSignedOut = true;
        await enter(page);
        await eventually(async () => assert.match(await status(page).textContent(), /Look in the chart before you enter it again. You have been signed out/));
        assert.equal(await dialog(page).getByRole('button', {name: 'Try again'}).count(), 0);
        assert.equal(await entry(page, 'FAKE amount').inputValue(), '5');
        await dialog(page).getByRole('button', {name: 'Close', exact: true}).click();
        await answer(page, 'Close');
        await gone(page);
        assert.equal(backend.chart.size, 0);
    });

    it('says which list could not be read and still offers the other choices', async () => {
        const page = await opened(() => {}, {results: {colleagues: {state: 'failed', rows: [], message: null}}});
        const provider = entry(page, 'FAKE provider', 'combobox');
        assert.deepEqual(await provider.locator('option').allTextContents(), ['', 'FAKE other person']);
        assert.equal(await provider.inputValue(), '', 'the provider of the session is not in the list, so nobody is chosen');
        const about = await provider.evaluate(input => input.getAttribute('aria-describedby').split(' ').map(id => document.getElementById(id).textContent).join(' '));
        assert.match(about, /Chart information that this step needs is not available/);
        await enter(page);
        assert.equal(await wrong(page, 'FAKE provider', 'combobox'), 'Answer this question.');
    });

    it('hands its entries to the next steps when it has no operation', async () => {
        const page = await opened(({behaviour: {commands: {addEntry: {steps}}}}) => {
            const [step] = steps;
            delete step.operation;
            delete step.input;
            delete step.accept;
            steps.splice(1, 1, {do: 'assign', assign: [{item: 'note', value: {join: [' ', {var: 'entry', field: 'status'}, {text: {var: 'entry', field: 'date'}}, {var: 'entry', field: 'providerName'}]}}]});
        });
        await entry(page, 'FAKE refused', 'radio').check();
        await entry(page, 'FAKE amount').press('Enter');
        await gone(page);
        await eventualValue(page, 'note', 'refused 2026-06-15');
        assert.equal(backend.requests.length, 0);
    });
});

describe('COR-194: a list with a reading in another unit than the question', () => {
    // What CARLOS gives with "units": ["kg"]: a reading in pounds has no value.
    const readings = [{date: '2026-02-03', otherUnit: 'lbs', reading: '154 in lbs'}, {date: '2026-01-02', value: '70', reading: '70 in kg'}, {date: '2025-12-01', value: '71', reading: '71 without shoes'}];
    const chosen = name => ({var: 'chosen', field: name});
    const take = async (page, name) => {
        await button(page, 'FAKE readings').click();
        await dialog(page).getByRole('button', {name, exact: true}).click();
    };
    const openReadings = async () => {
        const data = pageData(directory('kite-club'), {...KITE, types: {results: {...KITE.types.results, readings: {date: 'date'}}}});
        // The page does not learn the types and the units: they are constants of the package.
        data.behaviour.operations.readings = {load: 'demand', input: {}};
        data.behaviour.commands.readings = {steps: [
            {do: 'invoke', operation: 'readings', as: 'found'},
            {do: 'choose', from: {var: 'found'}, label: {join: [': ', {text: {var: 'row', field: 'date'}}, {var: 'row', field: 'reading'}]}, as: 'chosen'},
            {do: 'alert', when: {answered: chosen('otherUnit')}, stop: true, message: {value: {concat: ['This reading is in ', chosen('otherUnit'), '. This box is in kg.']}}},
            {do: 'assign', assign: [{item: 'gust', value: {number: chosen('value')}}]}
        ]};
        data.layout.pages[0].items.unshift({kind: 'button', command: 'readings', label: 'FAKE readings'});
        const page = await openData(data, {assets: directory('kite-club')});
        backend.invoked.readings = {state: 'ok', rows: readings, message: null};
        await fill(page, {gust: '69.5'});
        return page;
    };

    it('shows it with its unit, says why it is not taken over, and leaves the box as it is', async () => {
        const page = await openReadings();
        await button(page, 'FAKE readings').click();
        await dialog(page).waitFor();
        assert.deepEqual(await dialog(page).locator('.nf-choice-button').allTextContents(), ['2026-02-03: 154 in lbs', '2026-01-02: 70 in kg', '2025-12-01: 71 without shoes']);
        await dialog(page).getByRole('button', {name: '2026-02-03: 154 in lbs', exact: true}).click();
        await dialog(page).getByText('This reading is in lbs. This box is in kg.', {exact: true}).waitFor();
        await answer(page, 'OK');
        assert.equal(await field(page, 'gust').inputValue(), '69.5');
    });

    it('takes over the others, also one that names no unit', async () => {
        const page = await openReadings();
        await take(page, '2026-01-02: 70 in kg');
        await eventualValue(page, 'gust', '70');
        await take(page, '2025-12-01: 71 without shoes');
        await eventualValue(page, 'gust', '71');
        assert.equal(await dialog(page).count(), 0);
    });
});

describe('an entry in the chart outside a save', () => {
    const openEntry = async () => {
        const data = pageData(directory('kite-club'), KITE);
        data.behaviour.operations.entry = {operation: 'measurement.append@1', load: 'demand', writes: true, unavailable: 'FAKE The wind is not in the chart.'};
        data.behaviour.commands.enter = {steps: [{do: 'invoke', operation: 'entry', input: {value: {item: 'wind'}}}]};
        data.layout.pages[0].items.unshift({kind: 'button', label: 'Enter the wind', command: 'enter'});
        const page = await openData(data, {assets: directory('kite-club')});
        await fill(page, {wind: '50'});
        return page;
    };
    const enter = page => button(page, 'Enter the wind').click();
    const values = () => [...backend.chart.values()].map(({input}) => input.value);

    it('is repeated with the same receipt until its answer is certain, so that it is never made twice', async () => {
        const page = await openEntry();
        backend.next('nativeInvoke', lost, lost, lost, lost);
        await enter(page);
        const open = notice(page, 'did not confirm this step');
        await open.waitFor();
        assert.doesNotMatch(await page.locator('.nf-notices').textContent(), /not in the chart|Nothing was changed/, 'nobody knows that');
        let asked = false;
        page.once('dialog', async guard => { asked = guard.type() === 'beforeunload'; await guard.dismiss(); });
        await page.close({runBeforeUnload: true});
        await eventually(async () => assert.equal(asked, true));
        await open.getByRole('button', {name: 'Try again'}).click();
        await eventually(async () => assert.equal(backend.bodies('nativeInvoke').length, 4));
        await open.waitFor();
        // The same button, for the same value, is the same step.
        await enter(page);
        await notice(page, 'CARLOS has confirmed this step').waitFor();
        assert.equal(await open.count(), 0);
        const bodies = backend.bodies('nativeInvoke');
        assert.equal(bodies.length, 5);
        for (const body of bodies) assert.deepEqual(body, bodies[0]);
        assert.deepEqual(values(), ['50']);
        await enter(page);
        await eventually(async () => assert.equal(backend.chart.size, 2, 'after the answer it is a new step'));
    });

    it('stays open when the repeat is refused without a word about the first attempt', async () => {
        const page = await openEntry();
        backend.next('nativeInvoke', lost, () => [403, {error: {code: 'denied', message: 'FAKE You may not do this.'}}]);
        await enter(page);
        const open = notice(page, 'did not confirm this step');
        await open.waitFor();
        assert.doesNotMatch(await page.locator('.nf-notices').textContent(), /not in the chart/, 'nobody knows that');
        await open.getByRole('button', {name: 'Try again'}).click();
        await notice(page, 'CARLOS has confirmed this step').waitFor();
        assert.deepEqual(values(), ['50'], 'entered once');
    });

    it('is another one for another value, and the open one keeps its own notice', async () => {
        const page = await openEntry();
        backend.next('nativeInvoke', lost, lost);
        await enter(page);
        const open = notice(page, 'did not confirm this step');
        await open.waitFor();
        await fill(page, {wind: '60'});
        await enter(page);
        await notice(page, 'CARLOS has confirmed this step').waitFor();
        assert.deepEqual(values(), ['50', '60']);
        assert.equal(await open.count(), 1);
        await open.getByRole('button', {name: 'Try again'}).click();
        await eventually(async () => assert.equal(await open.count(), 0));
        const [first, , , last] = backend.bodies('nativeInvoke');
        assert.deepEqual(last, first);
        assert.deepEqual(values(), ['50', '60']);
    });

    it('says what the server knows about it, and not that nothing was done when it was', async () => {
        const page = await openEntry();
        backend.next('nativeInvoke', lost, () => [409, {error: {code: 'conflict', message: 'FAKE An earlier attempt was carried out.'}}]);
        await enter(page);
        await notice(page, 'FAKE An earlier attempt was carried out.').waitFor();
        assert.doesNotMatch(await page.locator('.nf-notices').textContent(), /not in the chart|not carried out/);
        backend.next('nativeInvoke', () => [403, {error: {code: 'denied', message: 'FAKE You may not do this.'}}]);
        await enter(page);
        await notice(page, 'FAKE The wind is not in the chart. FAKE You may not do this.').waitFor();
        assert.equal(await page.getByRole('button', {name: 'Try again'}).count(), 0);
        backend.next('nativeInvoke', unavailable);
        await enter(page);
        await notice(page, 'did not confirm this step').getByRole('button', {name: 'Try again'}).click();
        await notice(page, 'CARLOS has confirmed this step').waitFor();
        const receipts = backend.bodies('nativeInvoke').map(({receipt}) => receipt);
        assert.equal(new Set(receipts).size, 3);
        assert.equal(receipts.at(-1), receipts.at(-2));
    });
});

describe('saving', () => {

    it('sends the changes once, however often the button is pressed, and leaves a record that can be opened again', async () => {
        const page = await openWalk();
        await fill(page, {guide: 'FAKE guide'});
        assert.equal(await state(page).textContent(), 'Unsaved changes');
        await button(page, 'Save').dblclick();
        await saved(page);
        const bodies = backend.bodies('nativeSave');
        assert.equal(bodies.length, 1);
        assert.deepEqual({...bodies[0], receipt: ''}, {token: 'token-0', receipt: '', submission: 'save', page: 'walk', set: {guide: 'FAKE guide'}, rows: {}, accepted: [], refresh: [], timed: false});
        assert.match(page.url(), /formId=501/);
        await button(page, 'Save').click();
        await waitForState(page, 'no changes');
        assert.equal(backend.bodies('nativeSave').length, 1);
        await fill(page, {guide: 'FAKE other'});
        await button(page, 'Save').click();
        await saved(page);
        assert.equal(backend.bodies('nativeSave')[1].token, 'token-1');
    });

    it('requires a complete form only when it is completed, and leads to each question', async () => {
        const page = await openWalk();
        await page.getByRole('tab', {name: 'Notes'}).click();
        await button(page, 'Save and exit').click();
        const problems = page.locator('.nf-problems');
        await problems.waitFor();
        assert.equal(await page.evaluate(() => document.activeElement.className.includes('nf-problems')), true, 'the list has the focus');
        assert.deepEqual((await problems.locator('li').allTextContents()).map(text => text.split(':')[0]), ['Date of the walk', 'Boots']);
        await problems.getByRole('button', {name: 'Date of the walk'}).click();
        await eventually(async () => assert.equal(await focused(page), 'walkDate'));
        assert.match(await errorOf(page, 'walkDate'), /Answer this question/);
        await fill(page, {walkDate: '14/06/2026'});
        assert.equal(await errorOf(page, 'walkDate'), null);
        await page.getByRole('radio', {name: 'Yes'}).check();
        await button(page, 'Save').click();
        await eventually(async () => assert.match(await problems.textContent(), /Say where it rained\./));
        assert.equal(backend.requests.length, 0);
    });

    it('asks about unusual answers and tells the server what was accepted', async () => {
        const page = await openWalk();
        await fill(page, {distance: '20', hours: '5'});
        await button(page, 'Save').click();
        await dialog(page).getByText('More than 12 km. Is that right?').waitFor();
        await answer(page, 'Cancel');
        assert.equal(backend.requests.length, 0);
        await button(page, 'Save').click();
        await answer(page, 'Save anyway');
        await saved(page);
        assert.deepEqual(backend.bodies('nativeSave')[0].accepted, ['longWalk']);
    });

    it('shows a warning and saves, then closes the window', async () => {
        const page = await openWalk();
        await completeWalk(page);
        await button(page, 'Save and exit').click();
        await dialog(page).getByText('No bird is listed.').waitFor();
        await page.evaluate(() => { window.close = () => { document.body.dataset.closed = 'yes'; }; });
        await answer(page, 'OK');
        await page.waitForSelector('body[data-closed]');
        assert.equal(backend.bodies('nativeSave')[0].submission, 'saveExit');
        await notice(page, 'You can close this window now.').waitFor();
    });

    it('repeats a save with the same receipt when the answer was lost', async () => {
        const page = await openWalk();
        await fill(page, {guide: 'FAKE guide'});
        backend.next('nativeSave', lost);
        await button(page, 'Save').click();
        await saved(page);
        const bodies = backend.bodies('nativeSave');
        assert.equal(bodies.length, 2);
        assert.deepEqual(bodies[0], bodies[1]);
        assert.equal([...backend.forms.values()].at(-1).revision, 1, 'saved once');
    });

    it('says what the server refuses in a question that has no visible field, and offers no way to a field that is not there', async () => {
        const page = await openKite();
        const refuse = (...items) => () => [422, {error: {code: 'check', message: '', items: items.map(item => ({item, message: 'FAKE Choose the entry again.'}))}}];
        backend.next('nativeSave', refuse('legacy'), refuse('legacy', 'line1'));
        await fill(page, {line1: 'FAKE'});
        const listed = () => page.locator('.nf-problems li', {hasText: 'FAKE Choose the entry again.'});
        await button(page, 'Save').click();
        await listed().waitFor();
        assert.deepEqual([await listed().count(), await listed().getByRole('button').count(), await page.getByText('FAKE Choose the entry again.').count()], [1, 0, 1]);
        await button(page, 'Save').click();
        await listed().getByRole('button').click();
        assert.equal(await field(page, 'line1').evaluate(input => input === document.activeElement), true, 'the other question of the sentence can be reached');
        assert.equal(await listed().count(), 1);
    });

    it('stops waiting for a server that never answers, keeps the answers, and repeats the same request', async () => {
        const page = await openWalk();
        await page.evaluate(() => {
            const original = AbortSignal.timeout.bind(AbortSignal);
            window.limits = [];
            AbortSignal.timeout = limit => {
                window.limits.push(limit);
                return original(300);
            };
        });
        await fill(page, {guide: 'FAKE guide'});
        const ends = [];
        const silent = () => new Promise(resolve => { ends.push(resolve); });
        backend.next('nativeSave', silent, silent);
        await button(page, 'Save').click();
        await notice(page, 'did not confirm').waitFor();
        assert.equal(await state(page).textContent(), 'Unsaved changes');
        assert.equal(await field(page, 'guide').inputValue(), 'FAKE guide');
        assert.deepEqual(await page.evaluate(() => window.limits), [60000, 60000]);
        await notice(page, 'did not confirm').getByRole('button', {name: 'Try again'}).click();
        await saved(page);
        const bodies = backend.bodies('nativeSave');
        assert.deepEqual([bodies.length, bodies[1], bodies[2]], [3, bodies[0], bodies[0]]);
        for (const end of ends) end([503, {}]);
    });

    it('names the saved record in the address, and leaves the rest of it and the history of the window as they are', async () => {
        const data = pageData(directory('kite-club'), KITE);
        data.behaviour.lifecycle.autosave.seconds = 1;
        const page = await openData(data, {assets: directory('kite-club')});
        // As the chart opens a form: with more than the page itself needs.
        await page.goto(page.url() + '&appointmentNo=21&provNo=FAKE%201');
        await page.waitForSelector('#native-form[data-state]');
        const query = () => page.evaluate(() => Object.fromEntries(new URL(location.href).searchParams));
        const [first, length] = [await query(), await page.evaluate(() => history.length)];
        assert.deepEqual([first.appointmentNo, first.provNo, first.formId], ['21', 'FAKE 1', 'new']);
        for (const [text, id] of [['FAKE one', '501'], ['FAKE two', '502']]) {
            await fill(page, {line1: text});
            await eventually(async () => assert.deepEqual(await query(), {...first, formId: id}));
            assert.equal(await page.evaluate(() => history.length), length);
        }
        assert.deepEqual(backend.bodies('nativeSave').map(({timed}) => timed), [true, true]);
    });

    const record = {id: '501', isNew: false};
    for (const [name, wrong] of Object.entries({
        'nothing': {}, 'no record': {record: null, token: 'token-1'}, 'a record without a number': {record: {id: null}, token: 'token-1'}, 'the record 0': {record: {id: '0'}, token: 'token-1'},
        'markup': {record: {id: '<b>501</b>'}, token: 'token-1'}, 'a number of another type': {record: {id: 501}, token: 'token-1'}, 'no word about the editor': {record},
        'an empty token': {record, token: ''}, 'a list': [record]
    })) it(`does not take ${name} for the confirmation of a save`, async () => {
        const page = await openWalk();
        await fill(page, {guide: 'FAKE guide'});
        const instead = carryOut => { carryOut(); return [200, wrong]; };
        backend.next('nativeSave', instead, instead);
        await button(page, 'Save').click();
        await notice(page, 'did not confirm').getByRole('button', {name: 'Try again'}).click();
        await saved(page);
        const bodies = backend.bodies('nativeSave');
        assert.deepEqual([bodies.length, bodies[1], bodies[2]], [3, bodies[0], bodies[0]]);
        assert.equal([...backend.forms.values()].at(-1).revision, 1, 'saved once');
    });

    it('does not take a text that is no data, or a page, for the confirmation of a save', async () => {
        for (const [contentType, body, text] of [['application/json', '{"record": {"id": "501"', 'did not confirm'], ['text/html', '<h1>FAKE page</h1>', 'You have been signed out.']]) {
            const page = await openWalk();
            await page.route('**/nativeSave*', async route => {
                await route.fetch();
                await route.fulfill({status: 200, contentType, body});
            });
            await fill(page, {guide: 'FAKE guide'});
            await button(page, 'Save').click();
            await notice(page, text).waitFor();
            assert.equal(await state(page).textContent(), 'Unsaved changes');
            const bodies = backend.bodies('nativeSave').slice(-2);
            assert.equal(new Set(bodies.map(({receipt}) => receipt)).size, contentType === 'text/html' ? 2 : 1, 'the same receipt for the same save');
            assert.equal([...backend.forms.values()].at(-1).revision, 1, 'saved once');
        }
    });

    it('counts a save also when the browser refuses the new address, and says what a reload would do', async () => {
        const page = await openWalk();
        const refuse = () => page.evaluate(() => { history.replaceState = () => { throw new DOMException('FAKE too many', 'SecurityError'); }; });
        await refuse();
        await fill(page, {guide: 'FAKE one'});
        await button(page, 'Save').click();
        await saved(page);
        const kept = page.locator('.nf-notice.alert-warning', {hasText: 'this window has kept its old address. Do not reload it'});
        await kept.waitFor();
        await fill(page, {guide: 'FAKE two'});
        await button(page, 'Save').click();
        await eventually(async () => assert.equal(backend.bodies('nativeSave').length, 2));
        await saved(page);
        const [, {token, set}] = backend.bodies('nativeSave');
        assert.deepEqual([token, set], ['token-1', {guide: 'FAKE two'}]);
        assert.match(page.url(), /formId=new/);
        await page.evaluate(() => { delete history.replaceState; });
        await fill(page, {guide: 'FAKE three'});
        await button(page, 'Save').click();
        await eventually(async () => assert.equal(await kept.count(), 0));
        assert.match(page.url(), /formId=503/);
    });

    it('opens the saved record, not the old address, when the window cannot go on after such a save', async () => {
        const page = await openWalk({answers: {values: {}, rows: {birds: [{key: '1', values: {}}]}}, record: {id: '7', isNew: false}});
        await page.evaluate(() => { history.replaceState = () => { throw new DOMException('FAKE too many', 'SecurityError'); }; });
        await fill(page, {guide: 'FAKE one'});
        backend.next('nativeSave', async carryOut => {
            const [status, body] = await carryOut();
            return [status, {...body, rowKeys: undefined}];
        });
        await button(page, 'Save').click();
        await page.getByRole('button', {name: 'Open the saved form'}).click();
        await page.waitForURL(/formId=501/);
        await page.waitForSelector('#native-form[data-state]');
        assert.equal(await field(page, 'guide').inputValue(), 'FAKE one');
        faults.length = 0;
    });

    it('keeps an unconfirmed save and newer edits apart until the server answers', async () => {
        const page = await openWalk();
        await fill(page, {guide: 'FAKE guide'});
        backend.next('nativeSave', lost, lost);
        await button(page, 'Save').click();
        await notice(page, 'did not confirm').waitFor();
        await fill(page, {guide: 'FAKE newer'});
        await notice(page, 'did not confirm').getByRole('button', {name: 'Try again'}).click();
        await eventually(async () => assert.equal(backend.bodies('nativeSave').length, 4));
        await saved(page);
        const bodies = backend.bodies('nativeSave');
        assert.deepEqual(bodies[2], bodies[0], 'first the old request, unchanged');
        assert.deepEqual([bodies[3].token, bodies[3].set], ['token-1', {guide: 'FAKE newer'}]);
        assert.notEqual(bodies[3].receipt, bodies[0].receipt);
        assert.equal(await notice(page, 'did not confirm').count(), 0);
    });

    const denied = () => [403, {error: {code: 'denied', message: 'FAKE not allowed'}}];
    for (const [name, refuse] of [['is too busy for the repeat', unavailable], ['does not let the user in at the repeat', denied], ['is just being started at the repeat', () => [404, '<h1>Not found</h1>']]])
        it(`does not take a save for undone whose answer was lost, when the server ${name}`, async () => {
            const page = await openWalk();
            await fill(page, {guide: 'FAKE guide'});
            backend.next('nativeSave', lost, refuse);
            await button(page, 'Save').click();
            await notice(page, 'did not confirm').waitFor();
            backend.next('nativeSave', refuse);
            await notice(page, 'did not confirm').getByRole('button', {name: 'Try again'}).click();
            await saved(page);
            const bodies = backend.bodies('nativeSave');
            assert.deepEqual(bodies.map(({receipt, token}) => [receipt, token]), bodies.map(() => [bodies[0].receipt, 'token-0']));
            assert.equal([...backend.forms.values()].at(-1).revision, 1, 'saved once');
            assert.equal(await notice(page, 'changed in another window').count(), 0);
        });

    for (const [name, button, change] of [['a form that is saved without a change as well', 'Save', data => { data.behaviour.lifecycle.saveWhen = 'always'; }],
        ['a submission of the form itself', 'FAKE file', data => {
            data.behaviour.lifecycle.submissions = {file: {complete: true}};
            data.behaviour.commands = {...data.behaviour.commands, file: {steps: [{do: 'submit', submission: 'file'}]}};
            data.layout.actions = {items: [...data.layout.actions?.items ?? [], {kind: 'button', command: 'file', label: 'FAKE file'}]};
        }]]) it(`takes a confirmed repeat for the save that was asked for, in ${name}`, async () => {
        const data = pageData(directory('river-walk'));
        change(data);
        const page = await openData(data, {assets: directory('river-walk')});
        await completeWalk(page);
        backend.next('nativeSave', lost, lost);
        await page.getByRole('button', {name: button, exact: true}).click();
        if (name.startsWith('a submission')) await answer(page, 'OK');
        await notice(page, 'did not confirm').waitFor();
        await notice(page, 'did not confirm').getByRole('button', {name: 'Try again'}).click();
        await saved(page);
        await page.waitForTimeout(300);
        assert.equal(new Set(backend.bodies('nativeSave').map(({receipt}) => receipt)).size, 1);
        assert.equal([...backend.forms.values()].at(-1).revision, 1, 'saved once');
        // The next press is another request.
        await page.getByRole('button', {name: button, exact: true}).click();
        if (name.startsWith('a submission')) await answer(page, 'OK');
        await eventually(() => assert.equal([...backend.forms.values()].at(-1).revision, 2));
    });

    it('does not say of a save that nobody has confirmed that its entries are not in the record', async () => {
        const page = await openWalk();
        await page.evaluate(() => { window.close = () => {}; });
        await fill(page, {guide: 'FAKE guide'});
        backend.next('nativeSave', lost, lost);
        await button(page, 'Save').click();
        await notice(page, 'did not confirm').waitFor();
        await button(page, 'Exit').click();
        await dialog(page).getByText('Your entries may already be in the record. Look there before you enter them again.').waitFor();
        assert.equal(await dialog(page).getByText('There are changes that are not saved.').count(), 0);
        await answer(page, 'Stay');
        await fill(page, {guide: 'FAKE newer'});
        await button(page, 'Exit').click();
        await dialog(page).getByText('There are changes that are not saved.').waitFor();
        assert.equal(await dialog(page).getByText('Your entries may already be in the record.').count(), 1);
        await answer(page, 'Leave without saving');
        const closing = notice(page, 'You can close this window now.');
        await closing.waitFor();
        assert.match(await closing.textContent(), /Your entries may already be in the record\. Look there before you enter them again\./);
        assert.doesNotMatch(await closing.textContent(), /were not saved/);
    });

    describe('by the Enter key in a box', () => {
        /** A box whose change sets another answer, and whose end asks a question of the form. */
        const opened = async asks => {
            const data = pageData(directory('kite-club'), KITE);
            const {behaviour} = data;
            behaviour.checks = [];
            behaviour.lifecycle.enterSaves = true;
            behaviour.lifecycle.autosave = {mode: 'off'};
            behaviour.commands = {...behaviour.commands, stamp: {steps: [{do: 'assign', assign: [{item: 'line2', value: 'FAKE stamped'}]}]},
                why: {steps: [{do: 'ask', type: 'decimal', message: 'FAKE Why?', as: 'one'}, {do: 'assign', assign: [{item: 'gust', value: {var: 'one'}}]}]}};
            behaviour.events = [{on: 'change', items: ['line1'], command: 'stamp'}, ...asks ? [{on: 'leave', items: ['line1'], command: 'why'}] : []];
            return openData(data, {assets: directory('kite-club')});
        };
        const caret = page => field(page, 'line1').evaluate(box => [box === document.activeElement, box.selectionStart, box.selectionEnd]);

        it('sends what the button sends, and leaves the caret where it was', async () => {
            const sent = [];
            for (const way of ['key', 'button']) {
                const page = await opened(false);
                await field(page, 'line1').pressSequentially('FAKE');
                await page.keyboard.press('ArrowLeft');
                if (way === 'key') await page.keyboard.press('Enter');
                else await button(page, 'Save').click();
                await saved(page);
                if (way === 'key') assert.deepEqual(await caret(page), [true, 3, 3]);
                sent.push(backend.bodies('nativeSave').map(({set}) => set));
                // Nothing of it comes later.
                await field(page, 'line2').focus();
                await page.waitForTimeout(300);
                assert.match(await state(page).textContent(), /^Saved at/);
                backend.reset();
            }
            assert.deepEqual(sent, [[{line1: 'FAKE', line2: 'FAKE stamped'}], [{line1: 'FAKE', line2: 'FAKE stamped'}]]);
        });

        it('asks what belongs to the end of the entry before the save, and once', async () => {
            const page = await opened(true);
            const asked = async text => {
                await dialog(page).getByText('FAKE Why?').waitFor();
                await dialog(page).locator('input').fill(text);
                await answer(page, 'OK');
            };
            await field(page, 'line1').pressSequentially('FAKE');
            await page.keyboard.press('Enter');
            await asked('7');
            await saved(page);
            // The result that the clinician may type over is sent as the page shows it, also an empty one.
            assert.deepEqual(backend.bodies('nativeSave').map(({set}) => set), [{line1: 'FAKE', line2: 'FAKE stamped', gust: '7', force: null}]);
            assert.deepEqual(await caret(page), [true, 4, 4]);
            await field(page, 'line2').focus();
            await page.waitForTimeout(300);
            assert.equal(await dialog(page).count(), 0, 'nothing was entered since');
            assert.match(await state(page).textContent(), /^Saved at/);
            // Another visit, and another entry, ask again.
            await field(page, 'line1').focus();
            await field(page, 'line2').focus();
            await asked('8');
            await field(page, 'line1').focus();
            await page.keyboard.press('Enter');
            await asked('9');
            await saved(page);
            await eventually(async () => assert.equal(await focused(page), 'line1'));
            await page.keyboard.type(' more');
            assert.equal(await field(page, 'line1').inputValue(), 'FAKE more');
            await field(page, 'line2').focus();
            await asked('10');
            await eventually(async () => assert.equal(await field(page, 'gust').inputValue(), '10'));
        });
    });

    it('says only the words of the server when an earlier attempt of a save was carried out, and lists what came after it', async () => {
        const page = await openWalk();
        await fill(page, {guide: 'FAKE guide'});
        backend.next('nativeSave', lost, lost);
        await button(page, 'Save').click();
        await notice(page, 'did not confirm').waitFor();
        await fill(page, {distance: '5'});
        backend.next('nativeSave', () => [409, {error: {code: 'conflict', message: 'FAKE An earlier attempt of this save was carried out.'}}]);
        await notice(page, 'did not confirm').getByRole('button', {name: 'Try again'}).click();
        const told = notice(page, 'FAKE An earlier attempt of this save was carried out.');
        await told.waitFor();
        await told.locator('summary').click();
        const words = await told.textContent();
        assert.match(words, /Distance.*: 5/);
        assert.doesNotMatch(words, /FAKE guide|answers were different|Save again/);
        assert.deepEqual(await told.getByRole('button').allTextContents(), ['Open the current record']);
        const popup = page.waitForEvent('popup');
        await told.getByRole('button').click();
        assert.match((await popup).url(), /formId=latest/);
        // This window has no editor any more: another attempt would only be refused with other words.
        await page.keyboard.press('Control+s');
        await page.waitForTimeout(300);
        assert.equal(backend.bodies('nativeSave').length, 3);
    });

    it('never throws away what was typed while a slow save was on its way', async () => {
        const page = await openWalk();
        await completeWalk(page);
        await page.evaluate(() => { window.close = () => { document.body.dataset.closed = 'yes'; }; });
        let release;
        const held = new Promise(resolve => { release = resolve; });
        backend.next('nativeSave', async carryOut => { await held; return carryOut(); });
        await button(page, 'Save and exit').click();
        await answer(page, 'OK');
        await waitForState(page, 'Saving');
        await fill(page, {guide: 'FAKE late'});
        await page.getByRole('tab', {name: 'Birds'}).click();
        await button(page, 'Add row').click();
        await field(page, 'birdName').fill('FAKE wren');
        release();
        await notice(page, 'changed other answers while the form was being saved').waitFor();
        assert.equal(await page.locator('body[data-closed]').count(), 0, 'the window stays open');
        assert.equal(await state(page).textContent(), 'Unsaved changes');
        assert.equal(await field(page, 'birdName').inputValue(), 'FAKE wren');
        await button(page, 'Save').click();
        await saved(page);
        const second = backend.bodies('nativeSave')[1];
        assert.deepEqual([second.set, second.rows], [{guide: 'FAKE late'}, {birds: [{key: 'new-1', set: {birdName: 'FAKE wren'}}]}]);
    });

    it('keeps the answers when somebody else changed the record', async () => {
        const page = await openWalk();
        await fill(page, {guide: 'FAKE guide'});
        backend.next('nativeSave', () => [409, {error: {code: 'stale', message: ''}}]);
        await button(page, 'Save').click();
        const stale = notice(page, 'changed in another window');
        await stale.waitFor();
        await stale.locator('summary').click();
        assert.match(await stale.textContent(), /Guide: FAKE guide/);
        const popup = page.waitForEvent('popup');
        await stale.getByRole('button', {name: 'Open the current record'}).click();
        assert.match((await popup).url(), /formId=latest/);
        assert.equal(await field(page, 'guide').inputValue(), 'FAKE guide');
        assert.equal(await stale.count(), 1);
    });

    it('notices in two tabs that the other one has saved', async () => {
        const first = await openWalk();
        const second = await context.newPage();
        await second.goto(first.url());
        await second.waitForSelector('#native-form[data-state=open]');
        await fill(first, {guide: 'FAKE one'});
        await fill(second, {guide: 'FAKE two'});
        await button(first, 'Save').click();
        await saved(first);
        await button(second, 'Save').click();
        await notice(second, 'changed in another window').waitFor();
        assert.equal(await field(second, 'guide').inputValue(), 'FAKE two');
    });

    it('shows what the server found, at the questions', async () => {
        const page = await openWalk();
        await fill(page, {guide: 'FAKE guide'});
        backend.next('nativeSave', () => [422, {error: {code: 'check', message: '', items: [{item: 'guide', message: 'Not this guide.'}, {item: 'homeTown', message: 'Which town?'}], confirm: []}}]);
        await button(page, 'Save').click();
        await page.locator('.nf-problems').getByRole('button', {name: 'Which town?'}).click();
        await eventually(async () => assert.equal(await focused(page), 'homeTown'));
        assert.match(await errorOf(page, 'homeTown'), /Which town\?/);
        assert.match(await description(page, 'guide'), /Not this guide\./);
    });

    it('asks what only the server could check, and sends the answer', async () => {
        const page = await openWalk();
        await fill(page, {guide: 'FAKE guide'});
        backend.next('nativeSave', () => [422, {error: {code: 'check', message: '', items: [], confirm: [{id: 'serverOnly', message: 'Is that so?'}]}}]);
        await button(page, 'Save').click();
        await dialog(page).getByText('Is that so?').waitFor();
        await answer(page, 'Save anyway');
        await saved(page);
        const [first, second] = backend.bodies('nativeSave');
        assert.deepEqual(second.accepted, ['serverOnly']);
        assert.notEqual(second.receipt, first.receipt);
    });

    for (const [name, reply, text, after = /^Unsaved changes$/] of [['the database is not available', unavailable, 'could not save the form now'],
        ['saving is not allowed', () => [403, {error: {code: 'denied', message: ''}}], 'not allowed to save'],
        // Nothing on the page helps, so the answers are kept for the next opening.
        ['the request is too large', () => [413, '<h1>Too large</h1>'], 'did not accept', /^Unsaved answers kept privately at /],
        ['the server fails without an answer of its own', () => [500, '<h1>Error</h1>'], 'did not confirm'],
        ['the server does not know whether it has saved', () => [500, {error: {code: 'failed', message: ''}}], 'did not confirm']]) {
        it('keeps the answers and says so when ' + name, async () => {
            const page = await openWalk();
            await fill(page, {guide: 'FAKE guide'});
            backend.next('nativeSave', reply, reply);
            await button(page, 'Save').click();
            await page.locator('.nf-notice, .nf-problems', {hasText: text}).first().waitFor();
            assert.equal(await field(page, 'guide').inputValue(), 'FAKE guide');
            await eventually(async () => assert.match(await state(page).textContent(), after));
            backend.next('nativeSave');
            await button(page, 'Save').click();
            await saved(page);
            assert.equal([...backend.forms.values()].at(-1).revision, 1);
        });
    }

    it('says after the end of the session that this window can save nothing more, and keeps what was typed readable', async () => {
        const page = await openWalk();
        await fill(page, {guide: 'FAKE guide'});
        backend.isSignedOut = true;
        await button(page, 'Save').click();
        const ended = notice(page, 'You have been signed out.');
        await ended.waitFor();
        assert.match(await ended.textContent(), /This window can no longer save: open the form again and enter there what is missing/);
        assert.equal(await field(page, 'guide').inputValue(), 'FAKE guide');
        await ended.locator('summary').click();
        assert.match(await ended.textContent(), /Guide: FAKE guide/);
        // The editor ended with the session, so a button that tries the same again could never help.
        assert.equal(await ended.getByRole('button', {name: 'Try again'}).count(), 0);
        const popup = page.waitForEvent('popup');
        await ended.getByRole('button', {name: 'Sign in'}).click();
        await popup;
        backend.isSignedOut = false;
        await button(page, 'Save').click();
        await page.getByText('no such editor').first().waitFor();
        assert.equal(await field(page, 'guide').inputValue(), 'FAKE guide');
        assert.equal(await page.getByText('Saved at').count(), 0);
    });

    it('offers no other attempt for a read or an entry in the chart after the end of the session', async () => {
        const data = pageData(directory('kite-club'), {...KITE, results: {drag: {state: 'failed', rows: [], message: null}}});
        data.behaviour.operations.entry = {operation: 'entry', load: 'demand', writes: true, input: {}};
        data.behaviour.commands.enter = {steps: [{do: 'invoke', operation: 'entry'}]};
        data.layout.pages[0].items.push({kind: 'button', command: 'enter', label: 'Enter'});
        const page = await openData(data, {assets: directory('kite-club')});
        const failed = notice(page, 'The chart information could not be read');
        backend.isSignedOut = true;
        await failed.getByRole('button', {name: 'Try again'}).click();
        await notice(page, 'You have been signed out.').waitFor();
        await button(page, 'Enter').click();
        await eventually(async () => assert.equal(await notice(page, 'You have been signed out.').count(), 2));
        assert.equal(await page.locator('.nf-notice').getByRole('button', {name: 'Try again'}).count(), 0);
    });

    it('sends a request again with a new CSRF token when the first one was refused', async () => {
        const page = await openWalk();
        await fill(page, {guide: 'FAKE guide'});
        backend.next('nativeSave', () => [403, '<h1>CSRF</h1>']);
        await button(page, 'Save').click();
        await saved(page);
        assert.equal(backend.bodies('nativeSave').length, 2);
        assert.equal(new Set(backend.bodies('nativeSave').map(({receipt}) => receipt)).size, 1);
    });

    it('tells about work for other systems that is not done yet', async () => {
        const page = await openWalk();
        await fill(page, {guide: 'FAKE guide'});
        backend.next('nativeSave', carryOut => {
            const [status, reply] = carryOut();
            return [status, {...reply, effects: [{id: 'letter', state: 'pending'}, {id: 'copy', state: 'failed'}, {id: 'fine', state: 'done'}], notices: [{severity: 'info', text: 'FAKE notice of the server'}]}];
        });
        await button(page, 'Save').click();
        await notice(page, 'still pending: letter').waitFor();
        await notice(page, 'was not done: copy').waitFor();
        await notice(page, 'FAKE notice of the server').waitFor();
        assert.equal(await notice(page, 'fine').count(), 0);
    });

    it('asks before unsaved answers are lost', async () => {
        const page = await openWalk({draft: {saved: '2026-06-14T08:00:00', page: 'walk', isOlder: false, notice: null, set: {distance: '5'}, rows: {}}});
        await page.evaluate(() => { window.close = () => { document.body.dataset.closed = 'yes'; }; });
        await button(page, 'Use them').click();
        await fill(page, {guide: 'FAKE guide'});
        await button(page, 'Exit').click();
        await answer(page, 'Stay');
        assert.equal(await page.locator('body[data-closed]').count(), 0);
        let asked = false;
        page.once('dialog', async guard => { asked = guard.type() === 'beforeunload'; await guard.dismiss(); });
        await page.close({runBeforeUnload: true});
        await eventually(async () => assert.equal(asked, true));
        await button(page, 'Exit').click();
        await answer(page, 'Leave without saving');
        await page.waitForSelector('body[data-closed]');
        await eventually(async () => assert.deepEqual(backend.bodies('nativeDraft').map(({action}) => action), ['discard']));
        assert.equal(backend.bodies('nativeSave').length, 0);
    });

    it('saves and keeps nothing more after the clinician has left without saving, although the browser leaves the window open', async () => {
        for (const mode of ['revision', 'draft']) {
            const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false, isLatest: true}, answers: {values: {walkDate: ['VALUE', '2026-06-01']}, rows: {}}});
            data.behaviour.lifecycle.autosave = {mode, seconds: 1};
            const page = await openData(data);
            const before = backend.requests.length;
            await page.evaluate(() => { window.close = () => {}; });
            // In one step, so that the timer cannot save in between, which would be right.
            await page.evaluate(() => {
                const box = document.querySelector('#native-form [data-item="guide"]');
                box.value = 'FAKE wrong';
                for (const type of ['input', 'change']) box.dispatchEvent(new Event(type, {bubbles: true}));
                [...document.querySelectorAll('.nf-actions button')].find(({textContent}) => textContent.trim() === 'Exit').click();
            });
            await answer(page, 'Leave without saving');
            await notice(page, 'You can close this window now.').waitFor();
            await page.waitForTimeout(1500);
            await page.evaluate(() => {
                Object.defineProperty(document, 'visibilityState', {value: 'hidden', configurable: true});
                document.dispatchEvent(new Event('visibilitychange'));
            });
            await page.waitForTimeout(200);
            assert.deepEqual(backend.requests.slice(before).filter(({kind}) => kind !== 'nativeWindow').map(({kind}) => kind), [], mode);
            assert.match(await notice(page, 'You can close this window now.').textContent(), /Your last entries were not saved/);
            assert.equal(await state(page).textContent(), '');
            assert.equal(await page.locator('.nf-sheet').evaluate(sheet => sheet.inert), true, 'nothing can be entered that would be lost');
            // Nothing is lost any more, so the browser does not ask again.
            let asked = false;
            page.once('dialog', guard => { asked = true; return guard.accept(); });
            const closed = page.waitForEvent('close');
            await page.close({runBeforeUnload: true});
            await closed;
            assert.equal(asked, false);
        }
    });

    it('makes a record read only after a final submission', async () => {
        const page = await openKite();
        await fill(page, {line1: 'last'});
        await button(page, 'Land').click();
        await page.waitForSelector('#native-form[data-state=open]');
        await eventually(async () => assert.equal(await button(page, 'Save').isVisible(), false));
        assert.deepEqual(backend.bodies('nativeSave').map(({submission}) => submission), ['land']);
    });
});

describe('a window that CARLOS keeps open', () => {
    const opened = async () => {
        const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false}});
        data.isWatched = true;
        return openData(data, {assets: directory('river-walk')});
    };
    const comeBack = page => page.evaluate(() => dispatchEvent(new PageTransitionEvent('pageshow', {persisted: true})));

    it('says that it is still there, and that it is closed', async () => {
        const page = await opened();
        assert.equal(backend.requests.length, 0);
        await comeBack(page);
        await eventually(() => assert.deepEqual(backend.bodies('nativeWindow'), [{token: 'token-0', open: true}]));
        await page.goto('about:blank');
        await eventually(() => assert.deepEqual(backend.bodies('nativeWindow').at(-1), {token: 'token-0', open: false}));
    });

    it('stops at once when CARLOS no longer knows it, with the answers that are not saved', async () => {
        const page = await opened();
        await fill(page, {guide: 'FAKE Moss'});
        backend.isForgetful = true;
        await comeBack(page);
        const notice = page.locator('.nf-notice', {hasText: 'no longer knows this window'});
        await notice.waitFor();
        await notice.locator('summary').click();
        assert.match(await notice.locator('li').innerText(), /Guide.*FAKE Moss/);
        assert.equal(await page.locator('.nf-sheet').evaluate(sheet => sheet.inert), true);
        assert.equal(await notice.getByRole('button', {name: 'Close'}).count(), 0);
    });

    it('says at once that the session has ended, and lists what is typed even after that', async () => {
        const page = await opened();
        await fill(page, {guide: 'FAKE Moss'});
        backend.isSignedOut = true;
        await comeBack(page);
        const ended = page.locator('.nf-notice', {hasText: 'You have been signed out.'});
        await ended.waitFor();
        await fill(page, {guide: 'FAKE Moss and Robin'});
        await ended.locator('summary').click();
        await ended.locator('li', {hasText: /Guide.*FAKE Moss and Robin/}).waitFor();
    });

    it('says nothing about a message that was lost', async () => {
        const page = await opened();
        backend.next('nativeWindow', () => [500, {}]);
        const answered = page.waitForResponse(response => response.status() === 500);
        await comeBack(page);
        await (await answered).finished();
        assert.equal(backend.bodies('nativeWindow').length, 1);
        await fill(page, {guide: 'FAKE Moss'});
        assert.equal(await page.locator('.nf-notice').count(), 0);
    });
});

describe('the question before a save', () => {
    it('is the one of the submission, and a submission without an entry does not ask', async () => {
        const data = pageData(directory('kite-club'), {...KITE, record: {id: '7', isNew: false}});
        data.messages.leave = 'FAKE save it and leave?';
        data.behaviour.lifecycle.confirmSave = {save: 'FAKE save it?', saveExit: {text: 'leave'}};
        data.layout.pages[0].items.push({kind: 'button', command: 'land', label: 'Landed'});
        const page = await openData(data, {assets: directory('kite-club')});
        await fill(page, {line1: 'FAKE'});
        await button(page, 'Save').click();
        await dialog(page).getByText('FAKE save it?').waitFor();
        await answer(page, 'Cancel');
        await button(page, 'Keep and close').click();
        await dialog(page).getByText('FAKE save it and leave?').waitFor();
        await answer(page, 'Cancel');
        assert.equal(backend.requests.length, 0);
        await button(page, 'Landed').click();
        await eventually(async () => assert.deepEqual(backend.bodies('nativeSave').map(({submission}) => submission), ['land']));
        assert.equal(await dialog(page).count(), 0);
    });
});

describe('work that nobody waits for', () => {
    const FAILED = 'This step did not work. Your answers are still in this window.';
    /** The page reports the error in the console as well. Here it is expected. */
    const told = async (page, detail) => {
        await notice(page, FAILED).getByText(detail).waitFor();
        assert.equal(faults.length, 1);
        faults = [];
        await notice(page, FAILED).getByRole('button', {name: 'Close'}).click();
        await eventually(async () => assert.equal(await notice(page, FAILED).count(), 0));
    };

    it('says that a calendar could not be opened, for the keyboard, the mouse and the button beside the date', async () => {
        const data = pageData(directory('kite-club'), KITE);
        data.layout.controls.looseDate.date.typed = false;
        const page = await openData(data, {assets: directory('kite-club')});
        await page.evaluate(() => { Intl.DateTimeFormat = function () { throw new Error('FAKE no calendar'); }; });
        await field(page, 'looseDate').focus();
        await page.keyboard.press('Enter');
        await told(page, 'FAKE no calendar');
        await field(page, 'looseDate').click();
        await told(page, 'FAKE no calendar');
        await page.getByRole('button', {name: 'Choose a date: Built on'}).first().click();
        await told(page, 'FAKE no calendar');
        assert.equal(await dialog(page).count(), 0);
    });

    it('closes a dialog whose button fails and says so, for the button and for Enter', async () => {
        const data = pageData(directory('kite-club'), KITE);
        data.behaviour.commands.ask = {steps: [{do: 'choose', options: ['FAKE one'], other: 'Other', as: 'one'}, {do: 'assign', assign: [{item: 'line2', value: {var: 'one'}}]}]};
        data.layout.pages[0].items.unshift({kind: 'button', command: 'ask', label: 'Ask'});
        const page = await openData(data, {assets: directory('kite-club')});
        await page.evaluate(() => {
            const {get, set} = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value');
            Object.defineProperty(HTMLInputElement.prototype, 'value', {configurable: true, set, get() {
                if (this.closest('dialog')) throw new Error('FAKE no answer');
                return get.call(this);
            }});
        });
        for (const press of [async () => dialog(page).getByRole('button', {name: 'OK'}).click(), async () => {
            await dialog(page).getByRole('textbox').pressSequentially('F');
            await page.keyboard.press('Enter');
        }]) {
            await button(page, 'Ask').click();
            await dialog(page).waitFor();
            await press();
            await eventually(async () => assert.equal(await dialog(page).count(), 0));
            await told(page, 'FAKE no answer');
            assert.equal(await field(page, 'line2').inputValue(), '');
        }
    });

    it('says after the return to the page that a draft was not kept, and gives a button back whose work failed', async () => {
        const page = await openKite();
        await fill(page, {line1: 'FAKE one'});
        await page.evaluate(() => {
            const {stringify} = JSON;
            JSON.stringify = () => { JSON.stringify = stringify; throw new Error('FAKE no draft'); };
            Object.defineProperty(document, 'visibilityState', {value: 'hidden', configurable: true});
            document.dispatchEvent(new Event('visibilitychange'));
        });
        await waitForState(page, 'could not be kept on the server');
        await told(page, 'FAKE no draft');
        assert.equal(await field(page, 'line1').inputValue(), 'FAKE one');
        const data = pageData(directory('river-walk'), {draft: {saved: '2026-06-14T10:20:30', page: 'walk', isOlder: false, notice: null, set: {guide: 'FAKE kept'}, rows: {}}});
        const offered = await openData(data, {assets: directory('river-walk')});
        const use = notice(offered, 'unsaved answers from').getByRole('button', {name: 'Use them'});
        await offered.evaluate(() => {
            const {entries} = Object;
            Object.entries = () => { Object.entries = entries; throw new Error('FAKE no restoring'); };
        });
        await use.click();
        await told(offered, 'FAKE no restoring');
        assert.equal(await use.isEnabled(), true);
    });
});

describe('a save that ends the work', () => {
    const replies = more => async carryOut => {
        const [status, reply] = await carryOut();
        return [status, {...reply, ...more}];
    };
    const closed = page => page.locator('body[data-closed]').count();
    const openHere = async (data = {}) => {
        const page = await openWalk(data);
        await page.evaluate(() => { window.close = () => { document.body.dataset.closed = 'yes'; }; });
        await completeWalk(page);
        return page;
    };
    const saveExit = async page => {
        await button(page, 'Save and exit').click();
        await answer(page, 'OK');
    };
    const held = page => page.locator('[data-notice=unread]');

    it('stays open for what the clinician has to read, says first that the form is saved, and closes with its button', async () => {
        const page = await openHere();
        backend.next('nativeSave', replies({effects: [{id: 'copy', state: 'failed'}, {id: 'fine', state: 'done'}],
            notices: [{severity: 'warning', text: 'FAKE Not filed again.'}, {severity: 'info', text: 'FAKE Only told.'}]}));
        await saveExit(page);
        await held(page).waitFor();
        assert.match(await held(page).textContent(), /^\s*The form is saved\..*FAKE Not filed again\..*was not done: copy\./s);
        assert.doesNotMatch(await held(page).textContent(), /FAKE Only told|fine/);
        assert.equal(await page.evaluate(() => document.activeElement.dataset.notice), 'unread', 'the focus is on it');
        assert.equal(await page.evaluate(() => document.querySelector('.nf-notices').firstElementChild.dataset.notice), 'unread', 'and it is the first');
        assert.equal(await page.locator('.nf-notice', {hasText: 'FAKE Not filed again.'}).count(), 1, 'nothing is said twice');
        await page.waitForTimeout(600);
        assert.equal(await closed(page), 0);
        assert.equal(await page.locator('.nf-state').textContent().then(text => /Saved at/.test(text)), true);
        await held(page).getByRole('button', {name: 'Close'}).click();
        await page.waitForSelector('body[data-closed]');
        assert.equal(backend.bodies('nativeSave').length, 1, 'no second save');
    });

    it('closes at once when there is nothing to read, or only what was read before the save', async () => {
        for (const notices of [[], [{severity: 'info', text: 'FAKE told'}, {severity: 'success', text: 'FAKE done'}], [{severity: 'warning', text: 'No bird is listed.'}]]) {
            const page = await openHere();
            backend.next('nativeSave', replies({notices}));
            await saveExit(page);
            await page.waitForSelector('body[data-closed]');
            assert.equal(await held(page).count(), 0);
        }
    });

    it('stays open for an entry in the chart that is not made yet, and for what two saves in a row said', async () => {
        const page = await openHere();
        backend.next('nativeSave', replies({effects: [{id: 'letter', state: 'pending'}]}));
        await saveExit(page);
        await held(page).getByText('still pending: letter').waitFor();
        const twice = await openHere();
        const [quick, slow] = [replies({notices: [{severity: 'warning', text: 'FAKE Said first.'}]}), Promise.withResolvers()];
        backend.next('nativeSave', async carryOut => { await slow.promise; return quick(carryOut); });
        await button(twice, 'Save').click();
        await button(twice, 'Save and exit').click();
        slow.resolve();
        await answer(twice, 'OK');
        await held(twice).getByText('FAKE Said first.').waitFor();
        assert.equal(backend.bodies('nativeSave').length, 3, 'the second save had its own reply, with nothing to say');
        assert.equal(await closed(twice), 0);
    });

    it('keeps the words of a save while timed ones follow, and takes them away when the next save has better news', async () => {
        const data = pageData(directory('kite-club'), KITE);
        data.behaviour.lifecycle.autosave.seconds = 1;
        const page = await openData(data, {assets: directory('kite-club')});
        await fill(page, {line1: 'FAKE one'});
        backend.next('nativeSave', replies({effects: [{id: 'copy', state: 'failed'}], notices: [{severity: 'warning', text: 'FAKE Said first.'}]}),
            replies({notices: [{severity: 'warning', text: 'FAKE Said by the timer.'}]}), replies({effects: [{id: 'copy', state: 'done'}]}));
        await button(page, 'Save').click();
        await notice(page, 'FAKE Said first.').waitFor();
        await fill(page, {line1: 'FAKE two'});
        await notice(page, 'FAKE Said by the timer.').waitFor();
        assert.equal(await notice(page, 'FAKE Said first.').count(), 1);
        assert.equal(await notice(page, 'was not done: copy').count(), 1);
        await fill(page, {line1: 'FAKE three'});
        await button(page, 'Save').click();
        await eventually(async () => assert.deepEqual([await notice(page, 'FAKE Said').count(), await notice(page, 'was not done: copy').count()], [0, 0]));
    });

    it('gives the text for the note at once, however the window is closed later', async () => {
        const data = pageData(directory('river-walk'));
        data.behaviour.lifecycle.encounterText = {text: 'noteText', with: {km: {item: 'distance'}}};
        data.messages.noteText = 'FAKE walk of {km} km';
        const chart = await openData(data, {assets: directory('river-walk')});
        // What the page of a chart has, as far as the shared script of the forms looks at it.
        await chart.evaluate(() => {
            window.demographicNo = '1';
            const editor = document.createElement('textarea');
            editor.name = 'caseNote_note';
            document.body.append(editor);
        });
        const note = () => chart.locator('[name=caseNote_note]').inputValue();
        const opens = async () => {
            const popup = chart.waitForEvent('popup');
            await chart.evaluate(() => { window.open(location.href, '_blank'); });
            const page = await popup;
            await page.waitForSelector('#native-form[data-state]');
            // What was pressed last and what the note holds at the moment in which the window closes itself.
            await page.evaluate(() => {
                const close = window.close.bind(window);
                let pressed = null;
                addEventListener('click', ({target}) => { pressed = target.textContent.trim(); }, true);
                window.close = () => { opener.atClose = [pressed, opener.document.querySelector('[name=caseNote_note]').value]; close(); };
            });
            await completeWalk(page);
            return page;
        };
        // The window can be gone before the browser has reported the press that closes it.
        const pressAndClose = (page, target) => Promise.all([page.waitForEvent('close'),
            target.click().catch(error => { if (!/has been closed/.test(error.message)) throw error; })]);
        const atClose = () => chart.evaluate(() => window.atClose);
        const page = await opens();
        backend.next('nativeSave', replies({notices: [{severity: 'warning', text: 'FAKE Not filed again.'}]}));
        await saveExit(page);
        await held(page).waitFor();
        assert.equal(await note(), '\nFAKE walk of 10 km', 'before the window is closed');
        assert.equal(await page.locator('#encounterFormRecovery').isVisible(), false);
        await pressAndClose(page, held(page).getByRole('button', {name: 'Close'}));
        assert.deepEqual([await atClose(), await note()], [['Close', '\nFAKE walk of 10 km'], '\nFAKE walk of 10 km'], 'once');
        const quiet = await opens();
        await button(quiet, 'Save and exit').click();
        // This window closes with its dialog, so there is no dialog left whose end could be awaited.
        await pressAndClose(quiet, dialog(quiet).getByRole('button', {name: 'OK'}));
        const both = '\nFAKE walk of 10 km\nFAKE walk of 10 km';
        assert.deepEqual([await atClose(), await note()], [['OK', both], both], 'the text is there when the window closes');
        const late = await opens();
        await chart.locator('[name=caseNote_note]').evaluate(editor => { editor.readOnly = true; });
        backend.next('nativeSave', replies({notices: [{severity: 'warning', text: 'FAKE Not filed again.'}]}));
        await saveExit(late);
        await held(late).waitFor();
        assert.equal(await late.locator('#encounterFormRecovery').isVisible(), true, 'the note could not take it, and the warning is there as well');
        assert.equal(late.isClosed(), false);
    });

    describe('while the script that knows the chart window did not load', () => {
        const outdated = page => page.locator('[data-notice=chart-window]');
        const opened = async ({hasText = false, hasOpener = true, change = () => {
            delete window.encounterTarget;
            delete window.refreshEncounterForms;
            delete window.completeEncounterForm;
        }} = {}) => {
            const data = pageData(directory('river-walk'));
            if (hasText) data.behaviour.lifecycle.encounterText = {text: 'noteText', with: {km: {item: 'distance'}}};
            data.messages.noteText = 'FAKE walk of {km} km';
            const first = await openData(data, {assets: directory('river-walk')});
            const popup = hasOpener && first.waitForEvent('popup');
            if (hasOpener) await first.evaluate(() => { window.open(location.href, '_blank'); });
            const page = await popup || first;
            await page.waitForSelector('#native-form[data-state]');
            await page.evaluate(change);
            await page.evaluate(() => { window.close = () => { document.body.dataset.closed = 'yes'; }; });
            await completeWalk(page);
            return page;
        };

        it('says after a save that the chart still has the earlier list, and stays open for it after the last one', async () => {
            const page = await opened();
            await button(page, 'Save').click();
            await saved(page);
            assert.match(await outdated(page).textContent(), /The form is saved\..*still shows the earlier list/);
            await fill(page, {guide: 'FAKE Moss'});
            await saveExit(page);
            await held(page).getByText('still shows the earlier list').waitFor();
            await page.waitForTimeout(600);
            assert.deepEqual([await closed(page), await outdated(page).count(), backend.bodies('nativeSave').length], [0, 0, 2]);
            await held(page).getByRole('button', {name: 'Close'}).click();
            await page.waitForSelector('body[data-closed]');
        });

        it('does the same when the script is there and could not reach the chart', async () => {
            const page = await opened({change: () => { window.refreshEncounterForms = () => false; }});
            await saveExit(page);
            await held(page).getByText('still shows the earlier list').waitFor();
            await page.waitForTimeout(600);
            assert.equal(await closed(page), 0);
        });

        for (const hasOpener of [true, false]) it(`offers the text for the note before the window closes, ${hasOpener ? 'and says that the chart is out of date' : 'also when no window opened this one'}`, async () => {
            const page = await opened({hasText: true, hasOpener});
            await saveExit(page);
            await page.locator('#encounterFormRecovery').waitFor();
            assert.equal(await page.locator('#encounterFormReference').inputValue(), 'FAKE walk of 10 km');
            await page.waitForTimeout(600);
            assert.deepEqual([await closed(page), await held(page).filter({hasText: 'still shows the earlier list'}).count()], [0, Number(hasOpener)]);
        });

        it('says nothing in a window that no other one opened', async () => {
            const page = await opened({hasOpener: false});
            await button(page, 'Save').click();
            await saved(page);
            assert.equal(await outdated(page).count(), 0);
            await saveExit(page);
            await page.waitForSelector('body[data-closed]');
            assert.equal(await held(page).count(), 0);
        });
    });

    it('gives the text for the note after a repeat as well', async () => {
        const data = pageData(directory('river-walk'));
        data.behaviour.lifecycle.encounterText = {text: 'noteText', with: {km: {item: 'distance'}}};
        data.messages.noteText = 'FAKE walk of {km} km';
        const page = await openData(data, {assets: directory('river-walk')});
        await page.evaluate(() => {
            window.close = () => {};
            window.completeEncounterForm = (own, patient, text) => { document.body.dataset.texts = (document.body.dataset.texts ?? '') + text + ';'; };
        });
        await completeWalk(page);
        backend.next('nativeSave', lost, lost);
        await saveExit(page);
        await notice(page, 'did not confirm').waitFor();
        await notice(page, 'did not confirm').getByRole('button', {name: 'Try again'}).click();
        await page.waitForSelector('body[data-texts]');
        assert.equal(await page.evaluate(() => document.body.dataset.texts), 'FAKE walk of 10 km;');
        assert.equal([...backend.forms.values()].at(-1).revision, 1);
    });

    // Another note of the same patient is another visit. The shared script of the forms compares it with the one that the page saw at the beginning.
    for (const [name, change] of [
        ['shows another note', () => { document.querySelector('[name=noteId]').value = '2'; }],
        ['belongs to another appointment', () => { document.querySelector('[name=appointmentNo]').value = '22'; }],
        ['has drawn its note again', () => { const editor = document.querySelector('[name=caseNote_note]'); editor.replaceWith(editor.cloneNode()); }]
    ]) for (const moment of ['before the save', 'while the save is on its way']) it(`offers the text for copying when the chart ${name} ${moment}`, async () => {
        const data = pageData(directory('river-walk'));
        data.behaviour.lifecycle.encounterText = {text: 'noteText', with: {km: {item: 'distance'}}};
        data.messages.noteText = 'FAKE walk of {km} km';
        const chart = await openData(data, {assets: directory('river-walk')});
        await chart.evaluate(() => {
            window.demographicNo = '1';
            const inputs = Object.entries({noteId: '1', appointmentNo: '21'}).map(([key, value]) => Object.assign(document.createElement('input'), {type: 'hidden', name: key, value}));
            document.body.append(...inputs, Object.assign(document.createElement('textarea'), {name: 'caseNote_note'}));
        });
        const popup = chart.waitForEvent('popup');
        await chart.evaluate(() => { window.open(location.href, '_blank'); });
        const page = await popup;
        await page.waitForSelector('#native-form[data-state]');
        await completeWalk(page);
        const isLate = moment !== 'before the save';
        if (!isLate) await chart.evaluate(change);
        backend.next('nativeSave', async carryOut => {
            if (isLate) await chart.evaluate(change);
            return carryOut();
        });
        await saveExit(page);
        const recovery = page.locator('#encounterFormRecovery');
        await recovery.waitFor();
        assert.equal(await recovery.locator('textarea').inputValue(), 'FAKE walk of 10 km');
        assert.equal(await chart.locator('[name=caseNote_note]').inputValue(), '');
        await page.waitForTimeout(600);
        assert.equal(page.isClosed(), false);
        assert.equal(backend.bodies('nativeSave').length, 1);
    });

    it('does not lose what is entered while it stays open', async () => {
        const page = await openHere();
        backend.next('nativeSave', replies({notices: [{severity: 'error', text: 'FAKE Look at this.'}]}));
        await saveExit(page);
        await held(page).waitFor();
        await page.getByRole('tab').first().click();
        await fill(page, {guide: 'FAKE later'});
        await held(page).getByRole('button', {name: 'Close'}).click();
        await dialog(page).getByText('There are changes that are not saved.').waitFor();
        await answer(page, 'Stay');
        assert.equal(await closed(page), 0);
        assert.equal(await held(page).count(), 1);
        await button(page, 'Save').click();
        await saved(page);
        assert.equal(await held(page).count(), 0, 'the next save has its own words');
    });

    it('does the same in a command that saves, prints and exits, and for an exit that was pressed while the form was being saved', async () => {
        const make = async () => {
            const data = pageData(directory('river-walk'));
            data.behaviour.commands = {...data.behaviour.commands, away: {steps: [{do: 'submit', submission: 'save'}, {do: 'print'}, {do: 'exit'}]}};
            data.layout.actions = {items: ['save', 'exit', {command: 'away', label: 'Print and exit'}].map(item => ({kind: 'button', ...typeof item === 'string' ? {command: item} : item}))};
            const page = await openData(data, {assets: directory('river-walk')});
            await page.evaluate(() => {
                window.close = () => { document.body.dataset.closed = 'yes'; };
                window.print = () => { document.body.dataset.printed = 'yes'; };
            });
            await fill(page, {guide: 'FAKE guide'});
            return page;
        };
        const warning = replies({notices: [{severity: 'warning', text: 'FAKE Not filed again.'}]});
        const quiet = await make();
        await button(quiet, 'Print and exit').click();
        await quiet.waitForSelector('body[data-closed]');
        const page = await make();
        backend.next('nativeSave', warning);
        await button(page, 'Print and exit').click();
        await held(page).waitFor();
        assert.equal(await page.locator('body[data-printed]').count(), 1);
        await page.waitForTimeout(600);
        assert.equal(await closed(page), 0);
        await held(page).getByRole('button', {name: 'Close'}).click();
        await page.waitForSelector('body[data-closed]');
        const fast = await make();
        let release;
        const slow = new Promise(resolve => { release = resolve; });
        backend.next('nativeSave', async carryOut => { await slow; return warning(carryOut); });
        await button(fast, 'Save').click();
        await button(fast, 'Exit').click();
        release();
        await held(fast).waitFor();
        assert.equal(await closed(fast), 0);
        const slower = await make();
        backend.next('nativeSave', warning);
        await button(slower, 'Save').click();
        await notice(slower, 'FAKE Not filed again.').waitFor();
        await button(slower, 'Exit').click();
        await slower.waitForSelector('body[data-closed]');
    });

    it('does not take the words away when the record can no longer be changed', async () => {
        const data = pageData(directory('river-walk'));
        data.behaviour.lifecycle ??= {};
        data.behaviour.lifecycle.submissions = {...data.behaviour.lifecycle.submissions, save: {then: 'stay', readOnlyAfter: true}};
        const page = await openData(data, {assets: directory('river-walk')});
        await fill(page, {guide: 'FAKE guide'});
        await page.evaluate(() => { document.body.dataset.here = 'yes'; });
        backend.next('nativeSave', replies({notices: [{severity: 'warning', text: 'FAKE Not filed again.'}]}));
        await button(page, 'Save').click();
        await notice(page, 'can no longer be changed').waitFor();
        await notice(page, 'FAKE Not filed again.').waitFor();
        assert.equal(await page.locator('body[data-here]').count(), 1, 'the page was not loaded again');
    });
});

describe('a save after which the record can only be read', () => {
    /** What happened in the window, in order: also what a page did that has been replaced since. */
    const openLast = async (name, more, change) => {
        const data = pageData(directory(name), more);
        data.behaviour.lifecycle = {...data.behaviour.lifecycle, submissions: {...data.behaviour.lifecycle?.submissions, save: {then: 'stay', readOnlyAfter: true}}};
        change?.(data);
        const page = await openData(data, {assets: directory(name)});
        const events = [];
        await page.exposeFunction('note', event => { events.push(event); });
        page.on('request', request => {
            if (request.isNavigationRequest() && request.frame() === page.mainFrame()) events.push('opened again ' + new URL(request.url()).searchParams.get('formId'));
        });
        return {page, events};
    };
    /** Presses a button of a dialog that may be gone with its page before the browser has closed it. */
    const press = (page, name) => dialog(page).getByRole('button', {name, exact: true}).click();
    const command = (...steps) => data => {
        data.behaviour.commands.last = {steps};
        data.layout.actions = {items: [{kind: 'button', command: 'last', label: 'FAKE last'}]};
    };

    it('is taken as saved when its repeat was confirmed, and is printed', async () => {
        const {page, events} = await openLast('river-walk', {}, data => { Object.assign(data.behaviour.lifecycle, {saveWhen: 'always', completeOn: []}); });
        await page.evaluate(() => { window.print = () => window.note('printed ' + document.querySelector('[data-item=guide]').value); });
        await fill(page, {guide: 'FAKE guide'});
        backend.next('nativeSave', lost, lost);
        await button(page, 'Print').click();
        await answer(page, 'Save and print');
        await notice(page, 'did not confirm').waitFor();
        await button(page, 'Print').click();
        await press(page, 'Save and print');
        await eventually(() => assert.deepEqual(events, ['printed FAKE guide', 'opened again 501']));
        assert.deepEqual([new Set(backend.bodies('nativeSave').map(({receipt}) => receipt)).size, [...backend.forms.values()].at(-1).revision], [1, 1]);
    });

    it('takes no other save, whatever was pressed to repeat it', async () => {
        const {page, events} = await openLast('river-walk', {}, data => { data.behaviour.lifecycle.saveWhen = 'always'; });
        await completeWalk(page);
        backend.next('nativeSave', lost, lost);
        await button(page, 'Save').click();
        await notice(page, 'did not confirm').waitFor();
        await button(page, 'Save and exit').click();
        await eventually(() => assert.deepEqual(events, ['opened again 501']));
        assert.deepEqual([new Set(backend.bodies('nativeSave').map(({receipt}) => receipt)).size, [...backend.forms.values()].at(-1).revision], [1, 1]);
    });

    for (const [when, wait] of [['in a browser that waits for the print', ''], ['in a browser that does not wait for it', 'later']]) it('prints what was saved before the window opens it again, ' + when, async () => {
        const {page, events} = await openLast('river-walk');
        await page.evaluate(isLater => {
            window.print = () => {
                dispatchEvent(new Event('beforeprint'));
                window.note('printed ' + document.querySelector('[data-item=guide]').value);
                const end = () => {
                    window.note('paper is there');
                    dispatchEvent(new Event('afterprint'));
                };
                if (isLater) setTimeout(end, 300);
                else end();
            };
        }, wait);
        await fill(page, {guide: 'FAKE guide'});
        await button(page, 'Print').click();
        await press(page, 'Save and print');
        await eventually(() => assert.deepEqual(events, ['printed FAKE guide', 'paper is there', 'opened again 501']));
        assert.equal(backend.bodies('nativeSave').length, 1);
    });

    it('shows a report of what was saved, and opens the record again when the report is closed', async () => {
        for (const save of ['always', 'never']) {
            const {page, events} = await openLast('kite-club', KITE, command({do: 'print', report: 'sheet', save, selection: ''}));
            await fill(page, {wind: '5', gust: '6'});
            await button(page, 'FAKE last').click();
            if (save === 'never') await answer(page, 'Save and print');
            await dialog(page).locator('iframe').waitFor();
            const id = await page.evaluate(() => new URL(location.href).searchParams.get('formId'));
            const {token, record, set} = backend.bodies('nativeReport').at(-1);
            assert.deepEqual([token, record, set, events], [null, id, {}, []], 'the saved record, which has no editor any more');
            await press(page, 'Close');
            await eventually(() => assert.deepEqual(events, ['opened again ' + id]));
        }
    });

    it('opens the bill of the saved record before the window goes', async () => {
        const url = '/carlos/lookup?formId=';
        const {page, events} = await openLast('kite-club', KITE, data => {
            command({do: 'submit', submission: 'save'}, {do: 'open', link: 'bill', saved: true})(data);
            data.behaviour.links = {...data.behaviour.links, bill: {to: 'billing.new'}};
        });
        await fill(page, {wind: '5', gust: '6'});
        backend.next('nativeSave', async carryOut => {
            const [status, reply] = await carryOut();
            return [status, {...reply, links: {bill: {url: url + reply.record.id}}}];
        });
        const popup = page.waitForEvent('popup');
        await button(page, 'FAKE last').click();
        const bill = await popup;
        await bill.waitForURL('**/lookup?formId=*');
        await eventually(() => assert.deepEqual(events, ['opened again ' + new URL(bill.url()).searchParams.get('formId')]));
    });
});

describe('what a later save of the same window still knows', () => {
    const effects = page => page.locator('.nf-notice', {hasText: 'not entered in the chart yet'});
    const waiting = (...states) => async carryOut => {
        const [status, reply] = await carryOut();
        return [status, {...reply, effects: states}];
    };
    const pressure = {id: 'pressure', state: 'waiting', on: ['saveExit'], items: ['distance', 'hours']};
    const stayOpen = page => page.evaluate(() => { window.close = () => { document.body.dataset.closed = 'yes'; }; });

    it('names what is not in the chart yet, and sends the save that enters it although nothing else is changed', async () => {
        const data = pageData(directory('river-walk'));
        data.questions.hours.text = '';
        data.layout.controls.hours.label = {text: 'own.hours'};
        data.messages['own.hours'] = 'FAKE label of the hours';
        const page = await openData(data);
        await stayOpen(page);
        await completeWalk(page);
        backend.next('nativeSave', waiting(pressure), waiting({id: 'pressure', state: 'done'}));
        await button(page, 'Save').click();
        await saved(page);
        assert.match(await effects(page).textContent(), /not entered in the chart yet: Distance in km, FAKE label of the hours\. This is done with “Save and exit”\./);
        await button(page, 'Save').click();
        await waitForState(page, 'no changes');
        assert.equal(backend.requests.length, 1, 'this save would not enter it either');
        assert.equal(await effects(page).count(), 1);
        await button(page, 'Save and exit').click();
        await answer(page, 'OK');
        await page.waitForSelector('body[data-closed]');
        const [, body] = backend.bodies('nativeSave');
        assert.deepEqual([body.submission, body.set], ['saveExit', {}]);
        assert.equal(await effects(page).count(), 0);
    });

    it('sends the clinician’s save after a timed one, because only that one enters it in the chart', async () => {
        const data = pageData(directory('kite-club'), KITE);
        data.behaviour.lifecycle.autosave.seconds = 1;
        const page = await openData(data, {assets: directory('kite-club')});
        backend.next('nativeSave', waiting({id: 'wind-to-chart', state: 'waiting', on: ['save', 'saveExit'], items: []}));
        await fillAtOnce(page, {wind: '8', gust: '9'});
        await saved(page);
        assert.equal(backend.bodies('nativeSave')[0].timed, true);
        assert.match(await effects(page).textContent(), /wind-to-chart\. This is done with “Save”\./);
        await button(page, 'Save').click();
        await eventually(async () => assert.equal(await effects(page).count(), 0));
        const [, body] = backend.bodies('nativeSave');
        assert.deepEqual([body.timed, body.set], [false, {}]);
    });

    it('asks before the window is left while something is not in the chart', async () => {
        const page = await openWalk();
        await stayOpen(page);
        await fill(page, {distance: '5'});
        backend.next('nativeSave', waiting({...pressure, on: ['save'], items: ['distance']}));
        await button(page, 'Save').click();
        await saved(page);
        await button(page, 'Exit').click();
        assert.match(await dialog(page).textContent(), /not entered in the chart yet: Distance in km/);
        await answer(page, 'Stay');
        assert.equal(await page.locator('body[data-closed]').count(), 0);
        await button(page, 'Exit').click();
        await answer(page, 'Leave anyway');
        await page.waitForSelector('body[data-closed]');
        assert.equal(backend.requests.length, 1);
    });

    it('says that something was left out of the chart after the clinician confirmed it', async () => {
        const page = await openWalk();
        await fill(page, {guide: 'FAKE guide'});
        backend.next('nativeSave', waiting({id: 'task', state: 'skipped'}));
        await button(page, 'Save').click();
        await saved(page);
        await page.locator('.nf-notice', {hasText: 'this was not entered in the chart: task'}).waitFor();
    });

    it('asks the question of a package at every save, as the old pages do, and always tells the server', async () => {
        const page = await openWalk();
        await fill(page, {distance: '20', hours: '5'});
        await button(page, 'Save').click();
        await answer(page, 'Save anyway');
        await saved(page);
        await fill(page, {guide: 'FAKE guide'});
        await button(page, 'Save').click();
        await dialog(page).getByText('More than 12 km. Is that right?').waitFor();
        await answer(page, 'Cancel');
        assert.equal(backend.requests.length, 1);
        await button(page, 'Save').click();
        await answer(page, 'Save anyway');
        await eventually(() => assert.equal(backend.requests.length, 2));
        assert.deepEqual(backend.bodies('nativeSave').map(({accepted}) => accepted), [['longWalk'], ['longWalk']]);
        // Until this save has ended, its button does nothing.
        await saved(page);
        await fill(page, {distance: '21'});
        await button(page, 'Save').click();
        await dialog(page).getByText('More than 12 km. Is that right?').waitFor();
        await answer(page, 'Cancel');
        assert.equal(backend.requests.length, 2);
    });

    describe('of a package that asks and tells at every step', () => {
        const QUESTION = 'FAKE Something is missing. Go on?';
        const HINT = 'FAKE The kite is wet.';
        const make = async (more = {}) => {
            const data = pageData(directory('kite-club'), KITE);
            data.layout.navigation = {style: 'tabs', saveOnLeave: 'never', ...more};
            data.layout.pages.forEach(page => { delete page.when; });
            data.behaviour.events = [];
            data.layout.actions = {items: ['nextPage', 'previousPage', 'save'].map(command => ({kind: 'button', command}))};
            // As in a converted form: the question looks at more than the one answer that it names.
            data.behaviour.checks = [{id: 'missing', items: ['line1'], valid: {answered: {item: 'tail'}}, on: ['nextPage', 'save'], scope: 'always', severity: 'confirm', message: QUESTION},
                {id: 'wet', items: ['line1'], valid: false, on: ['nextPage', 'save'], scope: 'always', severity: 'warning', message: HINT}];
            const page = await openData(data, {assets: directory('kite-club')});
            page.pressed = async (name, ...answers) => {
                await button(page, name).click();
                for (const [text, choice] of answers) {
                    await dialog(page).getByText(text).waitFor();
                    await answer(page, choice);
                }
            };
            return page;
        };
        const opens = (page, id) => eventually(async () => assert.deepEqual(await visible(page), [id]));

        it('asks and tells at every next page, also for the same answers', async () => {
            const page = await make();
            for (let time = 0; time < 2; time++) {
                await page.pressed('Next', [HINT, 'OK'], [QUESTION, 'Continue']);
                await opens(page, 'crew');
                await page.pressed('Previous');
                await opens(page, 'flight');
            }
            await page.pressed('Next', [HINT, 'OK'], [QUESTION, 'Cancel']);
            assert.deepEqual(await visible(page), ['flight']);
            assert.equal(await dialog(page).count(), 0);
        });

        it('asks and tells once for a next page and the save that belongs to it', async () => {
            const page = await make({saveOnLeave: 'always'});
            await fill(page, {line1: 'FAKE'});
            await page.pressed('Next', [HINT, 'OK'], [QUESTION, 'Save anyway']);
            await opens(page, 'crew');
            assert.deepEqual(backend.bodies('nativeSave').map(({accepted}) => accepted), [['missing']]);
        });

        it('does not ask again for a request that is repeated, but for what was typed after it', async () => {
            const page = await make();
            const isUnknown = page.locator('[data-notice=save]', {hasText: 'did not confirm'});
            const again = () => page.locator('[data-notice=save]').getByRole('button', {name: 'Try again'}).click();
            await fill(page, {line1: 'FAKE'});
            backend.next('nativeSave', unavailable, lost, lost);
            await page.pressed('Save', [HINT, 'OK'], [QUESTION, 'Save anyway']);
            await again();
            await isUnknown.waitFor();
            await again();
            await saved(page);
            await fill(page, {line1: 'FAKE two'});
            backend.next('nativeSave', lost, lost);
            await page.pressed('Save', [HINT, 'OK'], [QUESTION, 'Save anyway']);
            await isUnknown.waitFor();
            await fill(page, {line1: 'FAKE three'});
            await page.pressed('Save', [HINT, 'OK'], [QUESTION, 'Save anyway']);
            await saved(page);
            const bodies = backend.bodies('nativeSave');
            assert.deepEqual(bodies.map(({set}) => set.line1), [...Array(4).fill('FAKE'), ...Array(3).fill('FAKE two'), 'FAKE three']);
            assert.deepEqual(bodies.map(({accepted}) => accepted), bodies.map(() => ['missing']));
        });
    });

    it('holds the clinician at the next button for an entry that cannot be read, with the words of the check for that button', async () => {
        const data = pageData(directory('kite-club'), KITE);
        data.layout.navigation = {style: 'tabs', saveOnLeave: 'never'};
        data.layout.pages.forEach(page => { delete page.when; });
        data.behaviour.events = [];
        data.layout.actions = {items: ['nextPage', 'previousPage'].map(command => ({kind: 'button', command}))};
        const range = item => ({id: item + '-range', items: [item], valid: {or: [{missing: {item}}, {le: [{item}, 10]}]}, on: ['nextPage', 'save'], scope: 'edited', severity: 'error', message: 'FAKE between 0 and 10'});
        data.behaviour.checks = [range('wind')];
        const page = await openData(data, {assets: directory('kite-club')});
        const isAt = id => eventually(async () => assert.deepEqual(await visible(page), [id]));
        for (const entry of ['11', 'a', '-']) {
            await fill(page, {wind: entry});
            await button(page, 'Next').click();
            await page.locator('.nf-problems li', {hasText: 'FAKE between 0 and 10'}).waitFor();
            assert.deepEqual([await visible(page), await page.locator('.nf-problems li').count()], [['flight'], 1], entry);
            await page.getByRole('tab', {name: 'Crew'}).click();
            await isAt('crew');
            await page.getByRole('tab', {name: 'Flight'}).click();
            await isAt('flight');
        }
        await fill(page, {wind: '3', gust: 'a'});
        await button(page, 'Next').click();
        await isAt('crew');
    });

    it('requires nothing on a page that is closed, and everything on it once it is open', async () => {
        const data = pageData(directory('river-walk'));
        data.layout.pages[2].when = {item: 'wet'};
        Object.assign(data.questions.homeTown, {required: true, page: data.layout.pages[2].id});
        const page = await openData(data, {assets: directory('river-walk')});
        await stayOpen(page);
        await completeWalk(page);
        await page.getByRole('radio', {name: 'Yes'}).check();
        await fill(page, {rain: 'everywhere'});
        await button(page, 'Save and exit').click();
        assert.deepEqual(await page.locator('.nf-problems li').allTextContents(), [await page.locator('.nf-problems li').first().textContent()]);
        assert.match(await page.locator('.nf-problems').textContent(), /Answer this question/);
        await page.getByRole('radio', {name: 'No', exact: true}).check();
        await button(page, 'Save and exit').click();
        await answer(page, 'OK');
        await page.waitForSelector('body[data-closed]');
        assert.equal(backend.requests.length, 1);
    });
});

describe('row keys and suggested answers after a save', () => {
    const birds = {rows: {birds: ['jay', 'owl', 'tit'].map((name, index) => ({key: String(5 + index), values: {birdName: ['VALUE', 'FAKE ' + name]}}))}, values: {}};
    const record = {id: '7', isNew: false};

    it('sends an edit after a reorder and a save to the row that was edited, also when all rows got new keys', async () => {
        backend.isRenumbering = true;
        const page = await openWalk({answers: birds, record});
        await page.getByRole('tab', {name: 'Birds'}).click();
        const rows = page.locator('tbody tr');
        await rows.nth(2).getByRole('button', {name: /up/i}).click();
        await button(page, 'Save').click();
        await saved(page);
        assert.deepEqual(backend.bodies('nativeSave')[0].rows, {birds: ['5', '7', '6'].map(key => ({key, set: {}}))});
        await rows.nth(1).locator('[data-item=birdName]').fill('FAKE kite');
        await waitForState(page, 'Unsaved');
        await button(page, 'Save').click();
        await saved(page);
        assert.deepEqual(backend.bodies('nativeSave')[1].rows, {birds: [{key: '100', set: {}}, {key: '101', set: {birdName: 'FAKE kite'}}, {key: '102', set: {}}]});
    });

    it('stops after a save whose rows it does not know, says that everything is saved, and opens the saved form', async () => {
        const page = await openWalk({answers: birds, record});
        await page.getByRole('tab', {name: 'Birds'}).click();
        await page.locator('tbody tr').nth(2).getByRole('button', {name: /up/i}).click();
        backend.next('nativeSave', async reply => {
            const [status, body] = await reply();
            return [status, {...body, rowKeys: {birds: ['1', '2']}}];
        });
        await button(page, 'Save').click();
        const notice = page.locator('.nf-notice', {hasText: 'Your answers are saved. Do not save them again.'});
        await notice.waitFor();
        assert.match(await state(page).textContent(), /^Saved at/);
        assert.equal(await page.locator('.nf-sheet').evaluate(sheet => sheet.inert), true, 'nothing can be edited or saved here any more');
        await page.keyboard.press('Control+s');
        assert.equal(backend.bodies('nativeSave').length, 1);
        assert.equal(faults.length, 1, 'the console names the group for the administrator');
        assert.match(faults.pop(), /Row keys of birds/);
        await Promise.all([page.waitForURL(/formId=501/), notice.getByRole('button', {name: 'Open the saved form'}).click()]);
        await page.waitForSelector('#native-form[data-state=open]');
        assert.equal(await page.locator('.nf-sheet').evaluate(sheet => sheet.inert), false);
    });

    it('lists what was entered during such a save, because that is not saved', async () => {
        const page = await openWalk({answers: birds, record});
        await fill(page, {guide: 'FAKE sent'});
        let release;
        backend.next('nativeSave', async reply => {
            await new Promise(resolve => { release = resolve; });
            const [status, body] = await reply();
            return [status, {...body, rowKeys: undefined}];
        });
        await button(page, 'Save').click();
        await eventually(async () => assert.ok(release));
        await fill(page, {guide: 'FAKE later'});
        release();
        const notice = page.locator('.nf-notice', {hasText: 'Your answers are saved.'});
        await notice.locator('li', {hasText: 'Guide: FAKE later'}).waitFor({state: 'attached'});
        assert.equal(await notice.locator('li').count(), 1);
        faults.length = 0;
    });

    const suggestions = {initial: {guide: ['VALUE', 'FAKE Moss'], homeTown: ['VALUE', 'FAKE Town'], distance: ['VALUE', '6'], hours: ['VALUE', '2'], speed: ['VALUE', '3']}, waiting: {guide: '', homeTown: 'notes', distance: ''}, record};
    const remark = (page, item) => page.locator(`[data-item="${item}"] ~ .nf-remark, [data-item="${item}"] + .nf-remark`).first();

    it('says in words which answers are only suggested, on the screen and on paper, and saves them when they are confirmed', async () => {
        const page = await openWalk(suggestions);
        for (const item of ['guide', 'distance']) assert.match(await remark(page, item).textContent(), /^Suggested, not saved/, item);
        assert.match(await remark(page, 'speed').textContent(), /^Not saved: this result was made from suggested answers$/);
        assert.equal(await remark(page, 'hours').count(), 0, 'this one is part of the next save');
        assert.match(await description(page, 'guide'), /Suggested, not saved/);
        await field(page, 'startTime').fill('08:30');
        await button(page, 'Save').click();
        await waitForState(page, 'Suggested answers that were not saved: 4.');
        assert.deepEqual(backend.bodies('nativeSave')[0].set, {startTime: '08:30'});
        await page.emulateMedia({media: 'print'});
        assert.equal(await remark(page, 'guide').isVisible(), true);
        assert.equal(await remark(page, 'guide').getByRole('button').isVisible(), false);
        await page.emulateMedia({media: 'screen'});
        await page.getByRole('button', {name: 'Guide: Use this answer'}).click();
        await eventually(async () => assert.equal(await focused(page), 'guide'));
        assert.equal(await remark(page, 'guide').count(), 0);
        assert.equal(await state(page).textContent(), 'Unsaved changes');
        await page.getByRole('button', {name: 'Distance in km: Use this answer'}).click();
        assert.equal(await remark(page, 'speed').count(), 0);
        await button(page, 'Save').click();
        await waitForState(page, 'Suggested answers that were not saved: 1.');
        assert.deepEqual(backend.bodies('nativeSave')[1].set, {guide: 'FAKE Moss', distance: '6'});
        await page.getByRole('tab', {name: 'Notes'}).click();
        assert.equal(await remark(page, 'homeTown').isVisible(), true);
        await button(page, 'Save').click();
        await saved(page);
        assert.equal(backend.bodies('nativeSave')[2].page, 'notes');
        assert.equal(await page.locator('.nf-remark').count(), 0, 'the save of its page made it an answer');
        await button(page, 'Save').click();
        await waitForState(page, 'no changes');
    });

    it('saves what a page suggests with another answer of that page, although a different page is open', async () => {
        const page = await openWalk({initial: {homeTown: ['VALUE', 'FAKE Town']}, waiting: {homeTown: 'notes'}, record});
        await fill(page, {startTime: '08:30'});
        await button(page, 'Save').click();
        await waitForState(page, 'Suggested answers that were not saved: 1.');
        await page.getByRole('tab', {name: 'Notes'}).click();
        await fill(page, {summary: 'FAKE dry'});
        await page.getByRole('tab', {name: 'Walk', exact: true}).click();
        await button(page, 'Save').click();
        await saved(page);
        assert.doesNotMatch(await state(page).textContent(), /without/);
        const {page: from, set} = backend.bodies('nativeSave').at(-1);
        assert.deepEqual([from, set], ['walk', {summary: 'FAKE dry'}]);
        await page.getByRole('tab', {name: 'Notes'}).click();
        assert.equal(await remark(page, 'homeTown').count(), 0);
        await button(page, 'Save').click();
        await waitForState(page, 'no changes');
    });

    it('takes the same choice again as a confirmation, and sends it', async () => {
        const data = pageData(directory('river-walk'), {initial: {wet: ['VALUE', 'false']}, waiting: {wet: ''}, record});
        Object.assign(data.questions.wet, {required: true});
        const page = await openData(data, {assets: directory('river-walk')});
        await fill(page, {walkDate: '01/05/2026', distance: '6'});
        await button(page, 'Save and exit').click();
        await page.locator('.nf-problems', {hasText: 'only suggested'}).waitFor();
        const no = page.getByRole('radio', {name: 'No', exact: true});
        await no.click();
        assert.equal(await no.isChecked(), true, 'the first click on a suggested choice does not take it back');
        assert.equal(await remark(page, 'wet').count(), 0);
        await button(page, 'Save').click();
        await saved(page);
        assert.equal(backend.bodies('nativeSave').at(-1).set.wet, false);
        await no.click();
        assert.equal(await no.isChecked(), false, 'an answer can be taken back');
    });

    it('stands below the line of its answer, so that no field gets narrower and no unit loses its number', async () => {
        const element = (tag, items, more) => ({kind: 'element', tag, items, ...more});
        const asked = (item, words = item) => [element('label', [words], {for: item}), {kind: 'field', item, classes: ['wide']}];
        const table = element('table', [element('tr', ['guide', 'line', 'born', 'town'].map(item => element('td', asked(item)))), element('tr', [element('td', [...asked('high'), ' FAKE cm', element('br', []), 'FAKE next line'], {attributes: {colspan: 2}}),
            element('td', [element('div', [...asked('left'), ...asked('right')], {classes: ['shared']}), element('p', ['FAKE after it'])], {attributes: {colspan: 2}})])], {classes: ['wide']});
        const ids = ['guide', 'line', 'born', 'town', 'high', 'left', 'right'];
        const opened = async marked => {
            const data = pageData(directory('river-walk'));
            const [page] = data.layout.pages;
            data.layout = {pages: [{...page, items: [table]}], styles: [{select: '.wide', set: {width: '100%'}}, {select: '.shared', set: {display: 'flex'}}, {select: 'td', set: {border: '1px solid black'}}], controls: {}};
            data.questions = Object.fromEntries(ids.map(id => [id, {type: 'string', text: 'FAKE ' + id, page: page.id, group: null, options: [], required: false, readOnly: false, maxLength: null}]));
            data.groups = {};
            data.reports = {};
            data.behaviour = {format: 1, lifecycle: data.behaviour.lifecycle};
            const given = Object.fromEntries(ids.map(id => [id, ['VALUE', '14/03/1992']]));
            Object.assign(data, marked ? {initial: given, waiting: Object.fromEntries(ids.map(id => [id, '']))} : {answers: {values: given, rows: {}}});
            const shown = await openData(data);
            await eventually(async () => assert.equal(await shown.locator('.nf-remark').count(), marked ? ids.length : 0));
            await shown.evaluate(() => new Promise(done => { requestAnimationFrame(() => requestAnimationFrame(done)); }));
            return shown;
        };
        const widths = page => page.evaluate(() => [document.documentElement.scrollWidth, ...[...document.querySelectorAll('#native-form [data-item]')].map(field => Math.round(field.getBoundingClientRect().width))]);
        const plain = await widths(await opened(false));
        const page = await opened(true);
        assert.deepEqual(await widths(page), plain);
        const words = await page.locator('#native-form td').evaluateAll(all => all.map(cell => cell.innerText.replace(/\s+/g, ' ').trim()));
        assert.equal(words[0], 'guide Suggested, not saved Use this answer', 'alone in its cell it needs no name');
        assert.deepEqual(words.slice(4), ['high FAKE cm Suggested, not saved Use this answer FAKE next line',
            'left right FAKE left: Suggested, not saved Use this answer FAKE right: Suggested, not saved Use this answer FAKE after it']);
        assert.equal(await page.locator('.nf-remark').evaluateAll(all => all.every(remark => remark.scrollWidth <= remark.clientWidth + 1)), true, 'the words stay in their column');
    });

    it('names a suggested answer without a visible field, and does not count one as the answer of a required question', async () => {
        const data = pageData(directory('kite-club'), {...KITE, initial: {legacy: ['VALUE', 'FAKE code']}, waiting: {legacy: ''}});
        data.questions.legacy.required = true;
        const page = await openData(data, {assets: directory('kite-club')});
        assert.match(await page.locator('.nf-remark').first().textContent(), /FAKE code\. Suggested, not saved/);
        await fill(page, {wind: '1', gust: '2'});
        await button(page, 'Keep and close').click();
        await page.locator('.nf-problems', {hasText: 'only suggested'}).waitFor();
        assert.equal(backend.requests.length, 0);
    });
});

describe('drafts and timed saves', () => {
    it('keeps unsaved answers privately and offers them again', async () => {
        const data = pageData(directory('river-walk'));
        data.behaviour.lifecycle.autosave.seconds = 1;
        const page = await openData(data);
        await page.waitForTimeout(1200);
        assert.equal(backend.requests.length, 0, 'nothing to keep');
        await fill(page, {guide: 'FAKE guide', distance: '7,'});
        await waitForState(page, 'kept privately');
        const [body] = backend.bodies('nativeDraft');
        assert.deepEqual(body, {token: 'token-0', action: 'keep', page: 'walk', set: {guide: 'FAKE guide'}, rows: {}});
        await page.waitForTimeout(1200);
        assert.equal(backend.bodies('nativeDraft').length, 1, 'the same answers are kept once');
        const draft = {saved: '2026-06-15T10:20:30', page: 'notes', isOlder: false, notice: null, set: {guide: 'FAKE kept', walkDate: '2026-06-01', wet: true}, rows: {birds: [{key: 'new-1', set: {birdName: 'FAKE wren'}}]}};
        const later = await openWalk({draft});
        await later.locator('.nf-notice', {hasText: 'unsaved answers from'}).getByRole('button', {name: 'Use them'}).click();
        await notice(later, 'Your unsaved answers are in the form again.').waitFor();
        assert.equal(await field(later, 'homeTown').isVisible(), true, 'the page of the draft');
        assert.equal(await field(later, 'walkDate').inputValue(), '01/06/2026');
        await button(later, 'Save').click();
        await later.locator('.nf-problems').waitFor();
        await later.getByRole('tab', {name: 'Walk', exact: true}).click();
        await fill(later, {rain: 'everywhere'});
        await button(later, 'Save').click();
        await saved(later);
        assert.deepEqual(backend.bodies('nativeSave')[0].set, {guide: 'FAKE kept', walkDate: '2026-06-01', wet: true, rain: 'everywhere'});
        assert.deepEqual(backend.bodies('nativeSave')[0].rows, draft.rows);
    });

    it('leaves the draft pending and the form unchanged when a question no longer exists', async () => {
        const draft = {saved: '2026-06-15T10:20:30', page: 'notes', isOlder: false, notice: null,
            set: {guide: 'FAKE kept', gone: 'x'}, rows: {}};
        const page = await openWalk({draft, answers: {values: {guide: ['VALUE', 'FAKE current']}, rows: {}}});
        const offer = page.locator('.nf-notice', {hasText: 'unsaved answers from'});
        await offer.getByRole('button', {name: 'Use them'}).click();
        await notice(page, 'No answers were restored.').filter({hasText: 'gone'}).waitFor();
        assert.deepEqual(await visible(page), ['walk']);
        assert.equal(await field(page, 'guide').inputValue(), 'FAKE current');
        assert.equal(await offer.getByRole('button', {name: 'Discard them'}).isVisible(), true);
        assert.deepEqual(backend.bodies('nativeDraft'), []);
    });

    it('keeps a reverted answer again after a lost draft response', async () => {
        const data = pageData(directory('river-walk'));
        data.behaviour.lifecycle.autosave.seconds = 1;
        const page = await openData(data);
        await fill(page, {guide: 'FAKE A'});
        await waitForState(page, 'kept privately');
        backend.next('nativeDraft', lost);
        await fill(page, {guide: 'FAKE B'});
        await waitForState(page, 'could not be kept');
        await fill(page, {guide: 'FAKE A'});
        await eventually(() => assert.deepEqual(
            backend.bodies('nativeDraft').map(({action, set}) => [action, set.guide ?? null]),
            [['keep', 'FAKE A'], ['keep', 'FAKE B'], ['keep', 'FAKE A']]
        ), 5000);
        await waitForState(page, 'kept privately');
    });

    it('keeps a re-entered answer again after a lost draft discard response', async () => {
        const data = pageData(directory('river-walk'));
        data.behaviour.lifecycle.autosave.seconds = 1;
        const page = await openData(data);
        await fill(page, {guide: 'FAKE A'});
        await waitForState(page, 'kept privately');
        backend.next('nativeDraft', lost);
        await fill(page, {guide: ''});
        await eventually(() => assert.equal(backend.bodies('nativeDraft').length, 2), 5000);
        await fill(page, {guide: 'FAKE A'});
        await eventually(() => assert.deepEqual(
            backend.bodies('nativeDraft').map(({action, set}) => [action, set.guide ?? null]),
            [['keep', 'FAKE A'], ['discard', null], ['keep', 'FAKE A']]
        ), 5000);
        await waitForState(page, 'kept privately');
    });

    describe('when an uncertain save is confirmed at its repeat', () => {
        /** A form whose save was carried out without a word of it, and the later entries of the clinician. */
        const uncertain = async (mode, later) => {
            const data = pageData(directory('river-walk'));
            data.behaviour.lifecycle.autosave = {mode, seconds: 60};
            const page = await openData(data);
            await fill(page, {guide: 'FAKE guide'});
            backend.next('nativeSave', lost, lost);
            await button(page, 'Save').click();
            await notice(page, 'did not confirm').waitFor();
            await fill(page, later);
            return page;
        };
        const again = page => notice(page, 'did not confirm').getByRole('button', {name: 'Try again'}).click();
        const sent = () => backend.requests.filter(({kind}) => ['nativeSave', 'nativeDraft'].includes(kind)).map(({kind, body}) => [kind, body.set]);
        const first = Array(3).fill(['nativeSave', {guide: 'FAKE guide'}]);

        for (const mode of ['draft', 'revision']) it(`keeps what was entered since then before it is examined, drafts ${mode}`, async () => {
            const page = await uncertain(mode, {guide: 'FAKE later', distance: '7,'});
            await again(page);
            await page.locator('.nf-problems').waitFor();
            assert.deepEqual(sent(), [...first, ['nativeDraft', {guide: 'FAKE later'}]]);
            assert.deepEqual([backend.bodies('nativeDraft')[0].token, backend.bodies('nativeDraft')[0].action], ['token-1', 'keep']);
        });

        it('keeps nothing without a later entry, and nothing where the package has no drafts', async () => {
            const page = await uncertain('draft', {});
            await again(page);
            await saved(page);
            assert.deepEqual(sent(), first);
            const without = await uncertain('off', {guide: 'FAKE later'});
            backend.requests.length = 0;
            await again(without);
            await saved(without);
            assert.deepEqual(sent(), [first[0], ['nativeSave', {guide: 'FAKE later'}]]);
        });

        it('saves the later entry also when it cannot be kept', async () => {
            const page = await uncertain('draft', {guide: 'FAKE later'});
            backend.next('nativeDraft', () => [503, {}]);
            await again(page);
            await saved(page);
            assert.deepEqual(sent(), [...first, ['nativeDraft', {guide: 'FAKE later'}], ['nativeSave', {guide: 'FAKE later'}]]);
        });
    });

    describe('when the repeat of a save leaves a draft that holds more than the save', () => {
        /** The database carries the save out, and its commit gives no answer. */
        const uncertain = carryOut => carryOut({isUncertain: true});
        const kept = () => backend.bodies('nativeDraft').map(({token, action, set}) => [token, action, set.guide ?? null]);
        const first = ['token-0', 'keep', 'FAKE later'];
        const look = (page, how) => page.evaluate(value => {
            Object.defineProperty(document, 'visibilityState', {value, configurable: true});
            document.dispatchEvent(new Event('visibilitychange'));
        }, how);
        /** A window with another entry than those that the save needs, which was kept while the clinician looked at another window. */
        const opened = async (more, change = () => {}) => {
            const data = pageData(directory('river-walk'), more);
            data.behaviour.lifecycle.autosave = {mode: 'draft', seconds: 60};
            change(data);
            const page = await openData(data, {assets: directory('river-walk')});
            await page.evaluate(() => { window.close = () => { document.body.dataset.closed = 'yes'; }; });
            await completeWalk(page);
            return page;
        };
        const enterLater = async page => {
            await fill(page, {guide: 'FAKE later'});
            await look(page, 'hidden');
            await eventually(() => assert.equal(backend.bodies('nativeDraft').length, 1));
            await look(page, 'visible');
        };
        /** Save and exit was carried out without a word of it, also at the second try, and the clinician went on. */
        const unconfirmed = async () => {
            const page = await opened();
            backend.next('nativeSave', uncertain, unavailable);
            await button(page, 'Save and exit').click();
            await answer(page, 'OK');
            await notice(page, 'did not confirm').waitFor();
            await enterLater(page);
            return page;
        };
        const closed = page => page.waitForSelector('body[data-closed]');
        /** Whether the form that is opened next offers something, and what the guide is then. */
        const offeredIn = async (page, record) => {
            const address = new URL(page.url());
            address.searchParams.set('formId', record);
            await page.goto(address.href);
            await page.waitForSelector('#native-form[data-state=open]');
            const offer = notice(page, 'unsaved answers from');
            if (!await offer.count()) return null;
            await offer.getByRole('button', {name: 'Use them'}).click();
            await offer.waitFor({state: 'detached'});
            return [await field(page, 'guide').inputValue(), await field(page, 'hours').inputValue()];
        };

        it('removes it with “Save and exit” after the entry was taken back, so that a new form does not offer the saved answers', async () => {
            const page = await unconfirmed();
            await fill(page, {guide: ''});
            await button(page, 'Save and exit').click();
            await closed(page);
            assert.match(await state(page).textContent(), /^Saved at/);
            await eventually(() => assert.deepEqual(kept(), [first, ['token-1', 'discard', null]]));
            assert.equal([...backend.forms.values()].at(-1).revision, 1, 'saved once');
            assert.equal(await offeredIn(page, 'new'), null);
            assert.equal(await offeredIn(page, '501'), null);
        });

        it('puts the later entry in its place, which is then offered with the saved record and not in a new form', async () => {
            const page = await unconfirmed();
            await notice(page, 'did not confirm').getByRole('button', {name: 'Try again'}).click();
            await eventually(() => assert.deepEqual(kept(), [first, ['token-1', 'keep', 'FAKE later']]));
            // The browser ends here, before the next save.
            assert.equal(await offeredIn(page, 'new'), null);
            assert.deepEqual(await offeredIn(page, '501'), ['FAKE later', '4']);
        });

        it('removes it when the later entry could not be kept and the clinician leaves without saving', async () => {
            const page = await unconfirmed();
            // The save of the later entry is refused, so that it is still there when the clinician leaves.
            await fill(page, {walkDate: ''});
            backend.next('nativeDraft', unavailable);
            await notice(page, 'did not confirm').getByRole('button', {name: 'Try again'}).click();
            await page.locator('.nf-problems').waitFor();
            await waitForState(page, 'could not be kept');
            await button(page, 'Exit').click();
            await answer(page, 'Leave without saving');
            await closed(page);
            await eventually(() => assert.deepEqual(kept(), [first, ['token-1', 'keep', 'FAKE later'], ['token-1', 'discard', null]]));
            assert.equal(await offeredIn(page, 'new'), null);
            assert.equal(await offeredIn(page, '501'), null);
        });

        it('removes it when only an entry that is not finished is left, and says that this one is not kept', async () => {
            const page = await unconfirmed();
            await fill(page, {guide: '', startTime: '99'});
            await notice(page, 'did not confirm').getByRole('button', {name: 'Try again'}).click();
            await waitForState(page, 'Not kept, because it is not finished: Start time');
            assert.deepEqual(kept(), [first, ['token-1', 'discard', null]]);
            assert.equal(await field(page, 'startTime').inputValue(), '99');
        });

        for (const mode of ['draft', 'revision']) it(`removes it also when the first repeat is confirmed, for a ${mode === 'draft' ? 'pressed' : 'timed'} save, and still says that it is saved`, async () => {
            const page = await opened({}, ({behaviour: {lifecycle}}) => { if (mode === 'revision') lifecycle.autosave = {mode, seconds: 3}; });
            backend.next('nativeSave', uncertain);
            if (mode === 'draft') {
                await enterLater(page);
                await fill(page, {guide: ''});
                await button(page, 'Save').click();
            } else await page.evaluate(() => {
                // In one moment, so that the timer cannot come between.
                const guide = document.querySelector('[data-item=guide]');
                const enter = text => {
                    guide.value = text;
                    for (const type of ['input', 'change']) guide.dispatchEvent(new Event(type, {bubbles: true}));
                };
                enter('FAKE later');
                for (const value of ['hidden', 'visible']) {
                    Object.defineProperty(document, 'visibilityState', {value, configurable: true});
                    document.dispatchEvent(new Event('visibilitychange'));
                }
                enter('');
            });
            await eventually(() => assert.deepEqual(kept(), [first, ['token-1', 'discard', null]]), 9000);
            assert.equal(backend.bodies('nativeSave').length, 2);
            assert.match(await state(page).textContent(), /^Saved at/);
        });

        it('tries again later when it could not be removed, and the words of the save stay', async () => {
            const page = await opened({}, ({behaviour: {lifecycle}}) => { lifecycle.autosave.seconds = 3; });
            backend.next('nativeSave', uncertain);
            await enterLater(page);
            await fill(page, {guide: ''});
            backend.next('nativeDraft', unavailable);
            await button(page, 'Save').click();
            await eventually(() => assert.deepEqual(kept(), [first, ['token-1', 'discard', null], ['token-1', 'discard', null]]), 8000);
            assert.match(await state(page).textContent(), /^Saved at/);
        });

        it('leaves answers alone that were offered and that nobody has decided about', async () => {
            const page = await opened({draft: {saved: '2026-06-14T10:20:30', page: 'walk', isOlder: false, notice: null, set: {guide: 'FAKE yesterday', hours: '9'}, rows: {}}});
            backend.next('nativeSave', uncertain);
            await button(page, 'Save and exit').click();
            await answer(page, 'OK');
            await closed(page);
            assert.deepEqual([backend.bodies('nativeSave').length, kept()], [2, []]);
            assert.deepEqual(await offeredIn(page, 'new'), ['FAKE yesterday', '9']);
        });

        it('removes it when the page cannot go on after the save, unless something was entered later', async () => {
            for (const later of [{}, {guide: 'FAKE last'}]) {
                backend.requests.length = 0;
                const page = await opened();
                await enterLater(page);
                await fill(page, {guide: ''});
                backend.next('nativeSave', uncertain, async reply => {
                    await fill(page, later);
                    const [status, body] = await reply();
                    return [status, {...body, rowKeys: undefined}];
                });
                await button(page, 'Save').click();
                await notice(page, 'Your answers are saved.').waitFor();
                await eventually(() => assert.deepEqual(kept(), [first, ...later.guide ? [] : [['token-1', 'discard', null]]]));
                assert.match(faults.pop(), /Row keys of birds/);
            }
        });
    });

    it('names the question whose text has a character that cannot be saved, and keeps that text until it is corrected', async () => {
        const data = pageData(directory('river-walk'));
        data.behaviour.lifecycle.autosave.seconds = 1;
        const page = await openData(data);
        for (const [index, code] of [0, 0xd83e].entries()) {
            // No key enters it, but a copied text can have it.
            await field(page, 'guide').evaluate((input, character) => {
                input.value = 'FAKE ' + String.fromCharCode(character);
                input.dispatchEvent(new Event('input', {bubbles: true}));
                input.dispatchEvent(new Event('change', {bubbles: true}));
            }, code);
            await button(page, 'Save').click();
            await eventually(async () => assert.match(await page.locator('.nf-problems').textContent(), /Guide.*: This answer contains a character that cannot be saved\./));
            assert.match(await errorOf(page, 'guide'), /This answer contains a character that cannot be saved\./);
            await eventually(() => assert.equal(backend.bodies('nativeDraft').at(-1)?.set.guide, 'FAKE ' + String.fromCharCode(code)), 5000);
            assert.deepEqual([backend.bodies('nativeSave').length, backend.bodies('nativeDraft').length], [0, index + 1]);
        }
        await fill(page, {guide: 'FAKE \u{1f97e}'});
        assert.equal(await errorOf(page, 'guide'), null);
        await button(page, 'Save').click();
        await saved(page);
        assert.deepEqual(backend.bodies('nativeSave').map(({set}) => set), [{guide: 'FAKE \u{1f97e}'}]);
    });

    for (const mode of ['draft', 'revision']) it(`says after a timed ${mode} that the session has ended, and sends nothing more by itself`, async () => {
        const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false}});
        data.behaviour.lifecycle.autosave = {mode, seconds: 1};
        const page = await openData(data, {assets: directory('river-walk')});
        backend.isSignedOut = true;
        await fill(page, {guide: 'FAKE one'});
        await page.locator('.nf-notice', {hasText: 'You have been signed out.'}).waitFor();
        await waitForState(page, 'Unsaved');
        backend.isSignedOut = false;
        await fill(page, {guide: 'FAKE two'});
        await page.waitForTimeout(2500);
        assert.deepEqual(backend.requests, []);
        // The editor went with the session, so the clinician cannot save here either, and is told so.
        await button(page, 'Save').click();
        await page.getByText('no such editor').first().waitFor();
        assert.equal(await state(page).textContent(), 'Unsaved changes');
        assert.equal(await field(page, 'guide').inputValue(), 'FAKE two');
    });

    describe('while the clinician has not decided about offered answers', () => {
        const draft = {saved: '2026-06-14T10:20:30', page: 'walk', isOlder: false, notice: null, set: {guide: 'FAKE kept', distance: '5'}, rows: {}};
        const offer = page => page.locator('.nf-notice', {hasText: 'unsaved answers from'});
        async function opened(name, more = {}) {
            const data = pageData(directory(name), {...name === 'kite-club' ? KITE : {}, draft, ...more});
            data.behaviour.lifecycle.autosave.seconds = 1;
            return openData(data, {assets: directory(name)});
        }

        for (const [name, item] of [['river-walk', 'guide'], ['kite-club', 'line1']]) it(`keeps nothing by itself in ${name}, so that they are not overwritten`, async () => {
            const page = await opened(name);
            assert.match(await offer(page).textContent(), /Until you decide/);
            await fill(page, {[item]: 'FAKE new'});
            await page.waitForTimeout(1500);
            await page.evaluate(() => {
                Object.defineProperty(document, 'visibilityState', {value: 'hidden', configurable: true});
                document.dispatchEvent(new Event('visibilitychange'));
            });
            await page.waitForTimeout(300);
            assert.deepEqual(backend.requests, []);
            assert.equal(await state(page).textContent(), 'Unsaved changes');
        });

        it('leaves the form untouched and the draft pending when a question no longer fits', async () => {
            // The server normally filters a draft before offering it. The editor must still
            // protect the draft if one of the offered fields is unknown to this page.
            const page = await opened('river-walk', {draft: {...draft, page: 'notes',
                set: {...draft.set, gone: 'x'}, rows: {birds: [{key: 'new-1', set: {birdName: 'FAKE wren'}}]}}});
            const use = offer(page).getByRole('button', {name: 'Use them'});
            await use.click();
            assert.equal(await use.isVisible(), true);
            assert.equal(await field(page, 'guide').isVisible(), true);
            const warning = notice(page, 'No answers were restored.');
            await warning.filter({hasText: 'gone'}).waitFor();
            assert.deepEqual(await visible(page), ['walk']);
            assert.equal(await field(page, 'guide').inputValue(), '');
            assert.equal(await field(page, 'distance').inputValue(), '');
            assert.equal(await offer(page).count(), 1);

            await fill(page, {guide: 'FAKE new'});
            await page.evaluate(() => {
                Object.defineProperty(document, 'visibilityState', {value: 'hidden', configurable: true});
                document.dispatchEvent(new Event('visibilitychange'));
            });
            await page.waitForTimeout(1200);
            assert.deepEqual(backend.requests, [], 'neither hiding nor the timer replaces the draft');
            await button(page, 'Save').click();
            await saved(page);
            const [request] = backend.bodies('nativeSave');
            assert.equal(request.keepDraft, true);
            assert.deepEqual(request.set, {guide: 'FAKE new'});
            assert.deepEqual(request.rows, {});
            assert.deepEqual(backend.bodies('nativeDraft'), []);
            const discard = offer(page).getByRole('button', {name: 'Discard them'});
            backend.next('nativeDraft', lost);
            await discard.click();
            const unconfirmed = notice(page, 'did not confirm that the unsaved answers are discarded');
            await unconfirmed.waitFor();
            assert.equal([...backend.forms.values()].at(-1).drafts.size, 0);
            await warning.filter({hasText: 'Your current answers are unchanged.'}).waitFor();
            assert.equal(await field(page, 'guide').inputValue(), 'FAKE new');
            await discard.click();
            await offer(page).waitFor({state: 'detached'});
            assert.equal(await unconfirmed.count(), 0);
            assert.equal(await warning.count(), 0);
            assert.deepEqual(backend.bodies('nativeDraft').map(({action}) => action), ['discard', 'discard']);
        });

        it('leaves the form untouched when a draft row mixes known and unknown answers', async () => {
            const page = await opened('river-walk', {draft: {...draft, page: 'notes',
                rows: {birds: [{key: 'new-1', set: {birdName: 'FAKE wren', gone: 'x'}}]}}});
            await offer(page).getByRole('button', {name: 'Use them'}).click();
            await notice(page, 'No answers were restored.').waitFor();
            assert.deepEqual(await visible(page), ['walk']);
            assert.equal(await field(page, 'guide').inputValue(), '');
            assert.equal(await offer(page).count(), 1);
            await fill(page, {guide: 'FAKE edit'});
            await button(page, 'Save').click();
            await saved(page);
            const [request] = backend.bodies('nativeSave');
            assert.equal(request.keepDraft, true);
            assert.deepEqual(request.set, {guide: 'FAKE edit'});
            assert.deepEqual(request.rows, {});
        });

        for (const discardFirst of [true, false]) it('serializes a draft decision and a manual save with ' +
                (discardFirst ? 'discard' : 'save') + ' first', async () => {
            const page = await openWalk({draft});
            await fill(page, {guide: 'FAKE edit'});
            const discard = offer(page).getByRole('button', {name: 'Discard them'});
            const save = button(page, 'Save');
            const [first, second] = discardFirst ? [discard, save] : [save, discard];
            const held = Promise.withResolvers();
            const kind = discardFirst ? 'nativeDraft' : 'nativeSave';
            backend.next(kind, async carryOut => { await held.promise; return carryOut(); });
            try {
                await first.click();
                await eventually(() => assert.equal(backend.bodies(kind).length, 1));
                await second.click();
            } finally {
                held.resolve();
            }
            await saved(page);
            await offer(page).waitFor({state: 'detached'});
            assert.deepEqual(backend.bodies('nativeDraft').map(({action, token}) => [action, token]),
                [['discard', discardFirst ? 'token-0' : 'token-1']]);
            const [request] = backend.bodies('nativeSave');
            assert.equal(request.keepDraft, discardFirst ? undefined : true);
            assert.deepEqual(request.set, {guide: 'FAKE edit'});
            assert.equal([...backend.forms.values()].at(-1).drafts.size, 0);
        });

        it('says with the offer that the record is another one by now, and no longer than the offer stands', async () => {
            const older = {draft: {...draft, isOlder: true, notice: 'FAKE started from another version.'}, record: {id: '7', isNew: false}};
            const discarded = await opened('river-walk', older);
            const words = page => page.getByText('FAKE started from another version.');
            await offer(discarded).filter({has: words(discarded)}).waitFor();
            backend.next('nativeDraft', unavailable);
            await offer(discarded).getByRole('button', {name: 'Discard them'}).click();
            await eventually(() => assert.equal(backend.bodies('nativeDraft').length, 1));
            await offer(discarded).getByRole('button', {name: 'Discard them', disabled: false}).waitFor();
            assert.deepEqual([await offer(discarded).count(), await words(discarded).count()], [1, 1]);
            await offer(discarded).getByRole('button', {name: 'Discard them'}).click();
            await offer(discarded).waitFor({state: 'detached'});
            assert.equal(await words(discarded).count(), 0);
            const used = await opened('river-walk', older);
            await offer(used).getByRole('button', {name: 'Use them'}).click();
            await offer(used).waitFor({state: 'detached'});
            assert.equal(await field(used, 'guide').inputValue(), 'FAKE kept');
            assert.equal(await words(used).count(), 0);
        });

        it('stay until they are discarded when nothing of them fits the record any more, and cannot be used', async () => {
            const page = await opened('river-walk', {draft: {...draft, isOlder: true, notice: 'FAKE cannot be used here.', set: {}, rows: {}}, record: {id: '7', isNew: false}});
            await offer(page).filter({hasText: 'FAKE cannot be used here.'}).filter({hasText: 'Until you decide'}).waitFor();
            assert.deepEqual(await offer(page).getByRole('button').allTextContents(), ['Discard them']);
            await fill(page, {guide: 'FAKE new'});
            await button(page, 'Save').click();
            await saved(page);
            assert.deepEqual([backend.bodies('nativeSave')[0].keepDraft, backend.bodies('nativeDraft').length, await offer(page).count()], [true, 0, 1]);
            await offer(page).getByRole('button', {name: 'Discard them'}).click();
            await offer(page).waitFor({state: 'detached'});
            assert.deepEqual(backend.bodies('nativeDraft').map(({action}) => action), ['discard']);
            await fill(page, {guide: 'FAKE newer'});
            await button(page, 'Save').click();
            await eventually(() => assert.equal(backend.bodies('nativeSave').length, 2));
            assert.equal('keepDraft' in backend.bodies('nativeSave')[1], false);
        });

        it('says that they could not be discarded, and still offers them', async () => {
            const page = await opened('river-walk');
            const discard = offer(page).getByRole('button', {name: 'Discard them'});
            const told = notice(page, 'did not confirm that the unsaved answers are discarded');
            backend.next('nativeDraft', unavailable, lost);
            await discard.click();
            await told.filter({hasText: 'The database is busy.'}).waitFor();
            await discard.click();
            await told.filter({hasNotText: 'The database is busy.'}).waitFor();
            assert.deepEqual([await told.count(), await offer(page).count()], [1, 1]);
            await discard.click();
            await offer(page).waitFor({state: 'detached'});
            assert.equal(await told.count(), 0);
            const ended = await opened('river-walk');
            backend.isSignedOut = true;
            await offer(ended).getByRole('button', {name: 'Discard them'}).click();
            await notice(ended, 'You have been signed out.').waitFor();
            assert.deepEqual([await told.count(), await offer(ended).count()], [0, 1]);
            backend.isSignedOut = false;
        });

        it('has a save leave them alone, still offers them, and keeps new answers again after the decision', async () => {
            const page = await opened('river-walk');
            await fill(page, {guide: 'FAKE new'});
            await button(page, 'Save').click();
            await saved(page);
            assert.equal(backend.bodies('nativeSave')[0].keepDraft, true);
            assert.equal(await offer(page).count(), 1);
            await offer(page).getByRole('button', {name: 'Use them'}).click();
            await dialog(page).getByText('Guide: FAKE new becomes FAKE kept').waitFor();
            await answer(page, 'Cancel');
            assert.equal(await field(page, 'guide').inputValue(), 'FAKE new');
            assert.equal(await offer(page).count(), 1, 'nothing was decided');
            await offer(page).getByRole('button', {name: 'Use them'}).click();
            await answer(page, 'Use them');
            await eventualValue(page, 'guide', 'FAKE kept');
            assert.equal(await field(page, 'distance').inputValue(), '5');
            assert.equal(await offer(page).count(), 0);
            await waitForState(page, 'kept privately');
            await fill(page, {distance: '6'});
            await button(page, 'Save').click();
            await saved(page);
            assert.equal('keepDraft' in backend.bodies('nativeSave')[1], false, 'now the save may remove the draft');
        });

        it('does not remove them when newer changes are thrown away', async () => {
            const page = await opened('river-walk');
            await page.evaluate(() => { window.close = () => { document.body.dataset.closed = 'yes'; }; });
            await fill(page, {guide: 'FAKE new'});
            await button(page, 'Exit').click();
            await answer(page, 'Leave without saving');
            await page.waitForSelector('body[data-closed]');
            await page.waitForTimeout(300);
            assert.deepEqual(backend.requests, []);
        });

        it('says which newer saved answers an older draft would replace, and discards it only when asked', async () => {
            const page = await opened('river-walk', {draft: {...draft, isOlder: true, notice: 'FAKE older record'}, record: {id: '7', isNew: false}, answers: {values: {guide: ['VALUE', 'FAKE newer'], distance: ['VALUE', '5']}, rows: {}}});
            await offer(page).getByRole('button', {name: 'Use them'}).click();
            assert.deepEqual(await dialog(page).locator('li').allTextContents(), ['Guide: FAKE newer becomes FAKE kept']);
            await answer(page, 'Cancel');
            await offer(page).getByRole('button', {name: 'Discard them'}).click();
            await eventually(async () => assert.equal(await offer(page).count(), 0));
            assert.deepEqual(backend.bodies('nativeDraft').map(({action}) => action), ['discard']);
            await fill(page, {hours: '2'});
            await waitForState(page, 'kept privately');
        });

        it('says of a box whether it is ticked, and yes or no only of a question that offers these words', async () => {
            const page = await opened('river-walk', {draft: {...draft, set: {marked: false, wet: false}, isOlder: true, notice: 'FAKE older record'}, record: {id: '7', isNew: false},
                answers: {values: {marked: ['VALUE', 'true'], wet: ['VALUE', 'true']}, rows: {}}});
            const {marked, wet} = pageData(directory('river-walk')).questions;
            await offer(page).getByRole('button', {name: 'Use them'}).click();
            assert.deepEqual((await dialog(page).locator('li').allTextContents()).sort(), [marked.text + ': ticked becomes not ticked', wet.text + ': Yes becomes No'].sort());
        });
    });

    describe('a kept draft whose entries were taken back', () => {
        const kept = () => backend.bodies('nativeDraft').map(({action, set}) => [action, set]);
        const inTime = async (seconds, more) => {
            const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false, isLatest: true}, answers: {values: {guide: ['VALUE', 'FAKE old']}, rows: {}}, ...more});
            data.behaviour.lifecycle.autosave.seconds = seconds;
            return openData(data);
        };

        it('distinguishes automatic cleanup from explicitly discarding a partially restored draft', async () => {
            const draft = {saved: '2026-06-14T08:00:00', page: 'walk', isOlder: true, notice: 'FAKE rows left out', set: {guide: 'FAKE old'}, rows: {}};
            const page = await inTime(60, {draft});
            const form = [...backend.forms.values()].at(-1);
            form.excludedRows = true;
            await page.evaluate(() => { window.close = () => { document.body.dataset.closed = 'yes'; }; });
            await button(page, 'Use them').click();
            await page.getByText('Your unsaved answers are in the form again.', {exact: false}).waitFor();
            const reply = page.waitForResponse(response => response.url().includes('/nativeDraft'));
            await page.evaluate(() => {
                Object.defineProperty(document, 'visibilityState', {value: 'hidden', configurable: true});
                document.dispatchEvent(new Event('visibilitychange'));
            });
            assert.equal((await (await reply).json()).hasDraft, true);
            assert.equal(backend.bodies('nativeDraft')[0].automatic, true);
            assert.equal(form.drafts.size, 1);
            await fill(page, {guide: 'FAKE later'});
            await button(page, 'Exit').click();
            await answer(page, 'Leave without saving');
            await page.waitForSelector('body[data-closed]');
            await eventually(() => assert.equal(form.drafts.size, 0));
            assert.deepEqual(kept(), [['discard', {}], ['discard', {}]]);
            assert.equal(backend.bodies('nativeDraft')[1].automatic, undefined);
        });

        it('does not confirm newer edits when a private draft response arrives late', async () => {
            const page = await inTime(60);
            const hide = () => page.evaluate(() => {
                Object.defineProperty(document, 'visibilityState', {value: 'hidden', configurable: true});
                document.dispatchEvent(new Event('visibilitychange'));
            });
            let release;
            const slow = new Promise(resolve => { release = resolve; });
            backend.next('nativeDraft', async carryOut => { await slow; return carryOut(); });
            await fill(page, {guide: 'FAKE A'});
            const reply = page.waitForResponse(response => response.url().includes('/nativeDraft'));
            await hide();
            try {
                await eventually(() => assert.deepEqual(kept(), [['keep', {guide: 'FAKE A'}]]));
                await fill(page, {guide: 'FAKE B'});
            } finally {
                release();
            }
            await (await reply).finished();
            await page.evaluate(() => new Promise(resolve => setTimeout(resolve, 0)));
            assert.equal(await state(page).textContent(), 'Unsaved changes');
            await hide();
            await waitForState(page, 'kept privately');
            assert.deepEqual(kept()[1], ['keep', {guide: 'FAKE B'}]);
        });

        it('is removed at the next time, so that nothing offers them again', async () => {
            const page = await inTime(1);
            await fill(page, {guide: 'FAKE wrong field'});
            await waitForState(page, 'kept privately');
            await fill(page, {guide: 'FAKE old'});
            await eventually(async () => assert.equal(kept().length, 2), 4000);
            await eventually(async () => assert.equal(await state(page).textContent(), ''));
            await page.waitForTimeout(1300);
            assert.deepEqual(kept(), [['keep', {guide: 'FAKE wrong field'}], ['discard', {}]], 'and only once');
            await fill(page, {guide: 'FAKE wrong field'});
            await eventually(async () => assert.deepEqual(kept()[2], ['keep', {guide: 'FAKE wrong field'}]), 4000);
        });

        for (const way of ['Exit', 'Save and exit']) it('is removed when the clinician leaves before that with “' + way + '”, also when it was one of an earlier window', async () => {
            const page = await inTime(60, {draft: {saved: '2026-06-14T08:00:00', page: 'walk', isOlder: false, notice: null, set: {guide: 'FAKE wrong field'}, rows: {}},
                answers: {values: {guide: ['VALUE', 'FAKE old'], hours: ['VALUE', '4'], distance: ['VALUE', '10'], walkDate: ['VALUE', '2026-06-14'], bootsLow: ['VALUE', 'true']}, rows: {}}});
            await page.evaluate(() => { window.close = () => { document.body.dataset.closed = 'yes'; }; });
            await button(page, 'Use them').click();
            await eventualValue(page, 'guide', 'FAKE wrong field');
            await fill(page, {guide: 'FAKE old'});
            await button(page, way).click();
            if (way !== 'Exit') await answer(page, 'OK');
            await page.waitForSelector('body[data-closed]');
            await eventually(async () => assert.deepEqual(kept(), [['discard', {}]]));
            assert.deepEqual(backend.bodies('nativeSave'), []);
        });
    });

    describe('of a package that says nothing about them', () => {
        /** The walk without a word about drafts. The compiled package has the default; only the time is shorter here. */
        const silent = async (more, change = () => {}) => {
            const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false}, answers: {values: {guide: ['VALUE', 'FAKE old'], hours: ['VALUE', '4'], distance: ['VALUE', '10'], walkDate: ['VALUE', '2026-06-14'], bootsLow: ['VALUE', 'true']}, rows: {}}, ...more});
            data.behaviour.lifecycle.autosave = {seconds: 1};
            change(data);
            const page = await openData(data, {assets: directory('river-walk')});
            await page.evaluate(() => { window.close = () => { document.body.dataset.closed = 'yes'; }; });
            return page;
        };
        const kept = () => backend.bodies('nativeDraft').map(({action}) => action);
        const hide = page => page.evaluate(() => {
            Object.defineProperty(document, 'visibilityState', {value: 'hidden', configurable: true});
            document.dispatchEvent(new Event('visibilitychange'));
        });
        for (const [way, leave] of [
            ['the button for leaving', async page => {
                await button(page, 'Exit').click();
                await answer(page, 'Leave without saving');
            }],
            ['a command of the package', async page => {
                await button(page, 'FAKE away').click();
                await answer(page, 'Leave without saving');
            }]
        ]) it('keeps answers after a while, and nothing of them after ' + way, async () => {
            const page = await silent({}, data => {
                data.behaviour.commands = {...data.behaviour.commands, away: {readOnly: true, steps: [{do: 'exit'}]}};
                data.layout.actions = {items: [{kind: 'button', command: 'exit'}, {kind: 'button', command: 'away', label: 'FAKE away'}]};
            });
            await fill(page, {guide: 'FAKE new'});
            await waitForState(page, 'kept privately');
            await leave(page);
            await page.waitForSelector('body[data-closed]');
            await eventually(() => assert.equal(kept().at(-1), 'discard'));
            const {length} = backend.requests;
            await hide(page);
            await page.waitForTimeout(1300);
            assert.deepEqual([backend.requests.length, backend.bodies('nativeSave')], [length, []], 'nothing is sent after that');
        });

        it('sends none for a form that was only read, whatever it shows by itself', async () => {
            const suggested = {record: {}, answers: undefined, initial: {guide: ['VALUE', 'FAKE prefilled'], homeTown: ['VALUE', 'FAKE suggested'], summary: ['VALUE', 'FAKE suggested']}, waiting: {homeTown: 'notes'}};
            for (const more of [{}, suggested]) {
                const page = await silent(more, data => {
                    if (more === suggested) data.behaviour.calculations = [...data.behaviour.calculations ?? [], {item: 'summary', value: {item: 'homeTown'}}];
                });
                for (const name of ['Birds', 'Notes', 'Walk']) await page.getByRole('tab', {name, exact: true}).click();
                await page.waitForTimeout(1300);
                await hide(page);
                await page.waitForTimeout(300);
                await page.goto('about:blank');
                assert.deepEqual(backend.requests, []);
            }
        });

        it('sends none for a record that has no editor', async () => {
            const page = await silent({record: {id: '7', isNew: false, isReadOnly: true}, editor: {token: null}});
            await page.waitForTimeout(1300);
            await hide(page);
            await page.waitForTimeout(300);
            assert.deepEqual(backend.requests, []);
        });
    });

    it('saves in time without asking, but never an answer that is not finished', async () => {
        const data = pageData(directory('kite-club'), KITE);
        data.behaviour.lifecycle.autosave.seconds = 1;
        const page = await openData(data, {assets: directory('kite-club')});
        await fillAtOnce(page, {wind: '8', gust: '9'});
        await saved(page);
        const [body] = backend.bodies('nativeSave');
        assert.deepEqual([body.timed, body.submission, body.accepted, body.set.wind, body.set.gust], [true, 'save', [], '8', '9']);
        await fill(page, {wind: '9x'});
        await waitForState(page, 'Not kept, because it is not finished: ');
        await fill(page, {line1: 'FAKE'});
        await waitForState(page, 'Kept privately');
        assert.match(await state(page).textContent(), /^Not saved in the record, because some answers have to be checked\..*Not kept, because it is not finished: Wind/);
        assert.equal(backend.bodies('nativeSave').length, 1);
        assert.ok(backend.bodies('nativeDraft').every(({set}) => Object.keys(set).length), 'keeping nothing would remove an earlier draft');
    });

    it('never stores in time what a save would ask about, until the clinician has confirmed it', async () => {
        // One edit makes the doubtful pair. Between two of them a timed save could store the first one, and rightly so.
        const data = pageData(directory('kite-club'), {...KITE, record: {id: '7', isNew: false}, answers: {values: {wind: ['VALUE', '9'], gust: ['VALUE', '10']}, rows: {}}});
        data.behaviour.lifecycle.autosave.seconds = 1;
        const page = await openData(data, {assets: directory('kite-club')});
        await fill(page, {gust: '8'});
        await waitForState(page, 'Not saved in the record');
        assert.equal(backend.bodies('nativeSave').length, 0);
        await button(page, 'Save').click();
        await dialog(page).getByText('The gust is lower than the wind.').waitFor();
        await answer(page, 'Save anyway');
        await saved(page);
        await fill(page, {line1: 'FAKE'});
        await eventually(() => assert.equal(backend.bodies('nativeSave').length, 2));
        const [, body] = backend.bodies('nativeSave');
        assert.deepEqual([body.timed, body.accepted, body.set], [true, ['gustOverWind'], {line1: 'FAKE'}]);
    });

    it('stores nothing in time with an acceptance that was given for another answer, also when the check does not name its question', async () => {
        const data = pageData(directory('kite-club'), KITE);
        data.behaviour.lifecycle.autosave.seconds = 1;
        data.behaviour.checks = [{id: 'pair', items: ['line1'], valid: {eq: [{item: 'wind'}, {item: 'gust'}]}, on: ['save'], scope: 'always', severity: 'confirm', message: 'FAKE The two differ.'}];
        const page = await openData(data, {assets: directory('kite-club')});
        await fillAtOnce(page, {wind: '1', gust: '2'});
        await button(page, 'Save').click();
        await dialog(page).getByText('FAKE The two differ.').waitFor();
        await answer(page, 'Save anyway');
        await saved(page);
        await fill(page, {gust: '3'});
        await waitForState(page, 'Not saved in the record');
        assert.equal(backend.bodies('nativeSave').length, 1);
    });

    it('keeps a draft when the server finds something in a timed save', async () => {
        const data = pageData(directory('kite-club'), KITE);
        data.behaviour.lifecycle.autosave.seconds = 1;
        const page = await openData(data, {assets: directory('kite-club')});
        backend.next('nativeSave', () => [422, {error: {code: 'check', message: '', items: [], confirm: [{id: 'newer:8', message: 'FAKE newer record'}]}}]);
        await fill(page, {line1: 'FAKE'});
        await waitForState(page, 'Not saved in the record');
        assert.deepEqual(backend.bodies('nativeDraft').map(({set}) => set), [{line1: 'FAKE'}]);
        assert.equal(await dialog(page).count(), 0, 'nobody is interrupted');
    });

    it('says that a timed save was not confirmed, sends nothing more by itself, and repeats that save before the newer answers', async () => {
        const data = pageData(directory('kite-club'), KITE);
        data.behaviour.lifecycle.autosave.seconds = 1;
        const page = await openData(data, {assets: directory('kite-club')});
        backend.next('nativeSave', lost, lost);
        await fill(page, {line1: 'FAKE one'});
        await waitForState(page, 'CARLOS did not confirm the automatic save. Your entries may already be in the record.');
        await fill(page, {line1: 'FAKE two'});
        await page.waitForTimeout(2500);
        assert.deepEqual([backend.bodies('nativeSave').length, backend.bodies('nativeDraft').length], [2, 0], 'only the repeat after the lost answer');
        assert.equal(await field(page, 'line1').inputValue(), 'FAKE two');
        await button(page, 'Save').click();
        await eventually(async () => assert.equal(backend.bodies('nativeSave').length, 4));
        await saved(page);
        const bodies = backend.bodies('nativeSave');
        assert.deepEqual([bodies[0].timed, bodies[1], bodies[2]], [true, bodies[0], bodies[0]]);
        assert.deepEqual([bodies[3].token, bodies[3].timed, bodies[3].set], ['token-1', false, {line1: 'FAKE two'}]);
        assert.equal([...backend.forms.values()].at(-1).revision, 2, 'each of the two edits once');
    });

    it('says after a timed save, too, that an earlier attempt of it was carried out', async () => {
        const data = pageData(directory('kite-club'), {...KITE, record: {id: '7', isNew: false}});
        data.behaviour.lifecycle.autosave.seconds = 1;
        const page = await openData(data, {assets: directory('kite-club')});
        backend.next('nativeSave', lost, () => [409, {error: {code: 'conflict', message: 'FAKE An earlier attempt of this save was carried out.'}}]);
        await fill(page, {line1: 'FAKE one'});
        const told = notice(page, 'FAKE An earlier attempt of this save was carried out.');
        await told.waitFor();
        assert.deepEqual([await told.locator('details').count(), await page.getByText('timed save').count()], [0, 0]);
        await page.waitForTimeout(1500);
        assert.deepEqual([backend.bodies('nativeSave').length, backend.bodies('nativeDraft').length], [2, 0]);
    });

    it('tells once that another window keeps unsaved work of its own, and tries again', async () => {
        const data = pageData(directory('river-walk'));
        data.behaviour.lifecycle.autosave = {mode: 'draft', seconds: 1};
        const page = await openData(data, {assets: directory('river-walk')});
        const refuse = () => [409, {error: {code: 'conflict', message: 'FAKE another window has unsaved work.', items: []}}];
        backend.next('nativeDraft', refuse, refuse);
        await fill(page, {guide: 'FAKE one'});
        const told = notice(page, 'FAKE another window has unsaved work.');
        await told.waitFor();
        assert.equal(await state(page).textContent(), 'Unsaved changes');
        await told.getByRole('button', {name: 'Close'}).click();
        await eventually(async () => assert.equal(backend.bodies('nativeDraft').length, 2), 5000);
        assert.equal(await told.count(), 0, 'told once');
        await waitForState(page, 'kept privately');
        assert.deepEqual(backend.bodies('nativeDraft').map(({set}) => set), Array(3).fill({guide: 'FAKE one'}));
        backend.next('nativeDraft', refuse);
        await fill(page, {guide: 'FAKE two'});
        await told.waitFor();
        await button(page, 'Save').click();
        await saved(page);
        assert.equal(await told.count(), 0, 'everything is saved now');
    });

    it('tells a stored text that is damaged from a question that has no place here', async () => {
        const data = pageData(directory('river-walk'), {unavailable: ['homeTown'], record: {id: '7', isNew: false, isReadOnly: true}, editor: {token: null}});
        // The records of the fixture have no damaged text, so that it does not know a name in this list.
        data.unreadable.push('guide');
        const page = await openData(data, {assets: directory('river-walk')});
        const [damaged, missing] = [notice(page, 'is damaged and cannot be read'), notice(page, 'Either the database of this clinic has no field for them')];
        const {guide, homeTown} = pageData(directory('river-walk')).questions;
        assert.deepEqual([(await damaged.textContent()).includes(guide.text), (await damaged.textContent()).includes(homeTown.text)], [true, false]);
        assert.deepEqual([(await missing.textContent()).includes(guide.text), (await missing.textContent()).includes(homeTown.text)], [false, true]);
        assert.equal(await page.locator('.nf-remark .nf-lack').first().textContent(), 'The stored text is damaged. It is shown above the form.');
    });
});

describe('chart information that arrives after the opening', () => {
    const FAILED = {state: 'failed', rows: [], message: 'FAKE The tower cannot be read.'};
    const TOWER = {state: 'ok', rows: [{day: '2026-06-01', value: '12'}, {day: '2026-06-08', value: '14'}], message: null};
    const isSaved = {not: {record: 'isNew'}};
    /** A sheet with two pairs of a day and a value. Results of the chart go into the pairs that the saved record leaves free. */
    const sheet = more => {
        const data = pageData(directory('kite-club'), {...KITE, ...more, types: {results: {...KITE.types.results, tower: {day: 'text', value: 'text'}}}, results: {...KITE.results, ...more?.results}});
        const {behaviour, layout} = data;
        Object.assign(behaviour.operations, {tower: {load: 'open', when: isSaved, input: {}}, forNew: {load: 'open', when: {record: 'isNew'}, input: {}}, never: {load: 'open', when: false, input: {}}, onDemand: {load: 'demand', when: isSaved, input: {}}});
        const free = item => ({missing: {stored: item}});
        const pair = (day, value, at) => ({do: 'assign', when: {and: [free(day), {gt: [{countRows: [{result: 'tower'}]}, at]}]},
            assign: [[day, 'day'], [value, 'value']].map(([item, field]) => ({item, value: {at: [{each: [{result: 'tower'}, {var: 'row', field}]}, at]}}))});
        behaviour.derived = {...behaviour.derived, hasTower: {type: 'boolean', value: {gt: [{countRows: [{result: 'tower'}]}, 0]}}};
        Object.assign(behaviour.commands, {
            takeTower: {steps: [pair('line1', 'legacy', 0), pair('line2', 'looseDate', {count: [free('line1')]})]},
            tellTower: {steps: [{do: 'assign', when: {derived: 'hasTower'}, assign: [{item: 'tail', value: true}]}]},
            greet: {steps: [{do: 'alert', message: 'FAKE Good wind.'}]}, look: {steps: [{do: 'choose', from: {result: 'tower'}, as: 'one'}]}
        });
        behaviour.events.push(...['takeTower', 'greet', 'tellTower'].map(command => ({on: 'open', command})));
        layout.pages[0].items.push({kind: 'element', tag: 'p', region: 'note', when: {derived: 'hasTower'}, items: ['FAKE Some values come from the tower.']}, {kind: 'button', command: 'look', label: 'Look'},
            {kind: 'button', command: 'saveExit', label: 'Save and exit'});
        return data;
    };
    const openSheet = async more => {
        const page = await openData(sheet(more), {assets: directory('kite-club')});
        await dialog(page).getByText('FAKE Good wind.').waitFor();
        await answer(page, 'OK');
        return page;
    };
    const pairs = page => Promise.all(['line1', 'legacy', 'line2', 'looseDate'].map(item => field(page, item).inputValue()));
    const asked = () => backend.bodies('nativeInvoke').map(({operation}) => operation);
    const note = page => page.getByText('FAKE Some values come from the tower.');
    const waiting = page => notice(page, 'More information from the chart is waiting to be filled in.');

    it('is read after the first save, as the opening of the saved record would, and only the commands that use it run again', async () => {
        const page = await openSheet();
        backend.invoked.tower = TOWER;
        await fill(page, {pull: '3'});
        await button(page, 'Save').click();
        await eventually(async () => assert.deepEqual(await pairs(page), ['2026-06-01', '12', '2026-06-08', '14']));
        assert.deepEqual(asked(), ['tower']);
        // Also a command that uses it only through a derived value.
        await eventually(async () => assert.equal(await field(page, 'tail').isChecked(), true));
        assert.equal(await dialog(page).count(), 0, 'nobody is greeted twice');
        assert.equal(await note(page).isVisible(), true);
        await waitForState(page, 'Unsaved');
        await button(page, 'Save').click();
        await saved(page);
        assert.deepEqual(backend.bodies('nativeSave').at(-1).set, {line1: '2026-06-01', legacy: '12', line2: '2026-06-08', looseDate: '14', tail: true});
        await fill(page, {pull: '4'});
        await button(page, 'Save').click();
        await eventually(() => assert.equal(backend.bodies('nativeSave').length, 3));
        await saved(page);
        assert.deepEqual(asked(), ['tower'], 'once');
    });

    it('is read after a timed save that is the first one, and not after a save that ends the work', async () => {
        const data = sheet();
        data.behaviour.lifecycle.autosave.seconds = 1;
        data.behaviour.commands.greet.steps = [];
        const page = await openData(data, {assets: directory('kite-club')});
        backend.invoked.tower = TOWER;
        await fill(page, {pull: '3'});
        await eventually(async () => assert.deepEqual(await pairs(page), ['2026-06-01', '12', '2026-06-08', '14']));
        await context.close();
        backend.requests = [];
        const other = await openSheet();
        await other.evaluate(() => { window.close = () => { document.body.dataset.closed = 'yes'; }; });
        await fill(other, {pull: '3'});
        await button(other, 'Save and exit').click();
        await other.waitForSelector('body[data-closed]');
        assert.deepEqual(asked(), []);
    });

    it('never goes over or beside something that is not saved', async () => {
        const page = await openSheet();
        const typed = new Promise(resolve => {
            backend.next('nativeInvoke', async carryOut => {
                // Typed while the server is being asked.
                await fill(page, {line1: '2026-06-10'});
                resolve();
                return carryOut();
            });
        });
        backend.invoked.tower = TOWER;
        await fill(page, {pull: '3'});
        await button(page, 'Save').click();
        await typed;
        await waiting(page).waitFor();
        assert.deepEqual(await pairs(page), ['2026-06-10', '', '', '']);
        assert.equal(await note(page).count() && await note(page).isVisible(), false, 'nor does the form speak of what is not there');
        await waiting(page).getByRole('button', {name: 'Save'}).click();
        await eventually(async () => assert.deepEqual(await pairs(page), ['2026-06-10', '', '2026-06-01', '12']));
        assert.deepEqual(asked(), ['tower', 'tower'], 'read again, because the saved answers can change what is asked');
        assert.equal(await waiting(page).count(), 0);
    });

    it('is used after another attempt like at the opening', async () => {
        const record = {id: '7', isNew: false};
        const page = await openSheet({record, results: {tower: FAILED}});
        assert.equal(await dialog(page).count(), 0, 'the operation has said itself what is missing');
        const tower = notice(page, 'FAKE The tower cannot be read.');
        backend.invoked.tower = FAILED;
        await tower.getByRole('button', {name: 'Try again'}).click();
        await eventually(() => assert.equal(asked().length, 1));
        await tower.waitFor();
        assert.deepEqual(await pairs(page), ['', '', '', '']);
        backend.invoked.tower = TOWER;
        await tower.getByRole('button', {name: 'Try again'}).click();
        await eventually(async () => assert.deepEqual(await pairs(page), ['2026-06-01', '12', '2026-06-08', '14']));
        assert.equal(await tower.count(), 0);
        assert.equal(await dialog(page).count(), 0);
        await context.close();
        const other = await openSheet({record, results: {tower: FAILED}});
        await fill(other, {line2: 'FAKE'});
        await notice(other, 'FAKE The tower cannot be read.').getByRole('button', {name: 'Try again'}).click();
        await waiting(other).waitFor();
        assert.deepEqual(await pairs(other), ['', '', 'FAKE', '']);
        assert.equal(asked().length, 2, 'nothing is read that could not be used');
    });

    it('is missed in the words of the operation where the clinician asks for it, and in general words where it has none', async () => {
        const record = {id: '7', isNew: false};
        const page = await openSheet({record, results: {tower: {...FAILED, state: 'denied'}}});
        assert.equal(await dialog(page).count(), 0);
        await button(page, 'Look').click();
        await dialog(page).getByText('FAKE The tower cannot be read.').waitFor();
        await answer(page, 'OK');
        await context.close();
        const other = await openData(sheet({record, results: {tower: {...FAILED, message: null}}}), {assets: directory('kite-club')});
        await dialog(other).getByText('Chart information that this step needs is not available.').waitFor();
    });
});

describe('the day of the clinic in a window that stays open past midnight', () => {
    const later = (page, hours) => page.evaluate(ms => {
        const now = Date.now;
        Date.now = () => now() + ms;
    }, hours * 60 * 60 * 1000);

    it('is the day of the moment in a command, in the calendar and in a check, and the day of the opening on the page', async () => {
        const data = pageData(directory('kite-club'), {...KITE, facts: {today: '2026-12-21'}, clinic: {today: '2026-12-21', now: '2026-12-22T04:30:00Z', timeZone: 'America/Toronto'}});
        const {behaviour, layout} = data;
        const today = {fact: 'today'};
        behaviour.commands.stamp = {arguments: {target: 'item'}, steps: [{do: 'assign', assign: [{item: {var: 'target'}, value: today}]}]};
        behaviour.events.push({on: 'doubleClick', items: ['flownOn'], command: {name: 'stamp', with: {target: 'flownOn'}}});
        behaviour.checks = [{id: 'notLater', on: ['save'], scope: 'edited', severity: 'error', valid: {le: [{item: 'flownOn'}, today]}, items: ['flownOn'],
            message: {value: {concat: ['FAKE Not after ', {format: [today, 'yyyy-MM-dd']}]}}}];
        layout.pages[0].items.push({kind: 'element', tag: 'p', region: 'opened', items: ['Opened on ', {kind: 'value', value: {format: [today, 'yyyy-MM-dd']}}]});
        const page = await openData(data, {assets: directory('kite-club')});
        const flown = field(page, 'flownOn');
        await flown.dblclick();
        await eventualValue(page, 'flownOn', '12-21-2026');
        await fill(page, {flownOn: '12-22-2026'});
        await button(page, 'Save').click();
        await page.getByText('FAKE Not after 2026-12-21').first().waitFor();
        assert.equal(backend.bodies('nativeSave').length, 0);
        await later(page, 1);
        await button(page, 'Save').click();
        await saved(page);
        await later(page, 24);
        await flown.dblclick();
        await eventualValue(page, 'flownOn', '12-23-2026');
        await fill(page, {flownOn: ''});
        await button(page, 'Choose a date: Flown on').click();
        await dialog(page).getByRole('button', {name: 'Today'}).click();
        await eventualValue(page, 'flownOn', '12-23-2026');
        assert.equal(await page.locator('p', {hasText: 'Opened on 2026-12-21'}).count(), 1, 'the page itself keeps its day');
    });
});

describe('chart information that is not available', () => {
    // The server answers with the words of the operation.
    const DENIED = {state: 'denied', rows: [], message: 'The drag cannot be read.'};
    const FAILED = {state: 'failed', rows: [], message: 'The drag cannot be read.'};
    const record = {id: '7', isNew: false};
    const answers = {values: {wind: ['VALUE', '10'], gust: ['VALUE', '20'], lift: ['VALUE', '13'], force: ['VALUE', '600']}, rows: {}};
    const remark = (page, item) => page.locator('.nf-remark').and(page.locator(`[data-item="${item}"] ~ .nf-remark, [data-item="${item}"] + .nf-remark`)).first();
    const drag = page => page.locator('.nf-notice', {hasText: 'The drag cannot be read.'});

    it('says of a refused operation only that it is not available, without another attempt', async () => {
        const page = await openKite({answers, record, results: {earlier: EARLIER, drag: DENIED}});
        assert.match(await drag(page).textContent(), /This information is not available to you\./);
        assert.equal(await drag(page).getByRole('button', {name: 'Try again'}).count(), 0);
        assert.equal(await field(page, 'lift').textContent(), '13');
        assert.equal(await page.locator('.nf-remark').count(), 0, 'nothing changed, so the stored result is the result');
        await fill(page, {line1: 'x'});
        await button(page, 'Save').click();
        await saved(page);
        assert.deepEqual(backend.bodies('nativeSave')[0].set, {line1: 'x'});
    });

    it('marks an old result after an input changed, in words and with an icon, and asks at the save', async () => {
        const page = await openKite({answers, record, results: {earlier: EARLIER, drag: FAILED}});
        await fill(page, {wind: '11'});
        assert.equal(await field(page, 'lift').textContent(), '13', 'the earlier result stays readable');
        assert.match(await remark(page, 'lift').textContent(), /Not recalculated/);
        assert.equal(await remark(page, 'lift').locator('i').count(), 1);
        assert.match(await description(page, 'force'), /Not recalculated/, 'a screen reader hears it at the question');
        await eventually(async () => assert.match(await page.locator('.nf-live').textContent(), /Not recalculated/));
        await button(page, 'Save').click();
        await dialog(page).getByText(/13 is an earlier result/).waitFor();
        await answer(page, 'Cancel');
        assert.equal(backend.requests.length, 0);
        await button(page, 'Save').click();
        await answer(page, 'Save anyway');
        await saved(page);
        const [body] = backend.bodies('nativeSave');
        assert.deepEqual([body.set, body.accepted.sort()], [{wind: '11'}, ['calculation:force', 'calculation:lift']]);
        assert.match(await remark(page, 'lift').textContent(), /Not recalculated/, 'it is still an earlier result');
        await fill(page, {line1: 'x'});
        await button(page, 'Save').click();
        await saved(page);
        assert.equal(backend.bodies('nativeSave').length, 2);
    });

    it('keeps an old result as a private draft, never as a timed save', async () => {
        const data = pageData(directory('kite-club'), {answers, record, results: {earlier: EARLIER, drag: FAILED}, types: KITE.types});
        data.behaviour.lifecycle.autosave.seconds = 1;
        const page = await openData(data, {assets: directory('kite-club')});
        await fill(page, {wind: '11'});
        await waitForState(page, 'Not saved in the record, because some answers have to be checked. Kept privately');
        assert.equal(backend.bodies('nativeSave').length, 0);
    });

    it('asks when a check cannot be made, and keeps a question open whose condition is unknown', async () => {
        const data = pageData(directory('kite-club'), {answers: {values: {remark: ['VALUE', 'FAKE old']}, rows: {}}, record, results: {earlier: EARLIER, drag: FAILED}, types: KITE.types});
        const none = {eq: [{countRows: [{result: 'drag'}]}, 0]};
        data.behaviour.checks = [{id: 'noDrag', items: ['wind'], valid: none, on: ['save'], scope: 'edited', severity: 'error', message: 'FAKE there is a drag'}];
        data.behaviour.dependencies = [{items: ['remark'], when: {not: none}, effect: 'show', otherwise: 'clear'}];
        const page = await openData(data, {assets: directory('kite-club')});
        await fill(page, {wind: '8'});
        await button(page, 'Save').click();
        await dialog(page).getByText('Wind: not checked, because chart information that the check needs is not available. Please check it yourself.').waitFor();
        await answer(page, 'Save anyway');
        await saved(page);
        const [body] = backend.bodies('nativeSave');
        assert.ok(body.accepted.includes('unchecked:noDrag'));
        assert.equal('remark' in body.set, false, 'nothing was cleared');
        assert.equal(await field(page, 'remark').evaluate(control => control.closest('[hidden]') === null), true);
    });

    it('leaves a result of a new record empty and says why', async () => {
        const page = await openKite({results: {earlier: EARLIER, drag: FAILED}});
        assert.equal(await page.locator('.nf-remark').count(), 0, 'without any answer there is nothing to calculate');
        await fill(page, {wind: '11', gust: '12'});
        assert.equal(await field(page, 'lift').textContent(), '');
        assert.equal(await field(page, 'force').inputValue(), '');
        assert.match(await remark(page, 'lift').textContent(), /Not calculated/);
        await button(page, 'Save').click();
        await dialog(page).getByText(/could not be calculated and has no value/).first().waitFor();
        await answer(page, 'Save anyway');
        await saved(page);
        assert.deepEqual(backend.bodies('nativeSave')[0].set, {wind: '11', gust: '12'});
    });

    it('treats a missing input as empty, not as a failure', async () => {
        const page = await openKite({answers, record, results: {earlier: EARLIER, drag: FAILED}});
        await fill(page, {wind: '', gust: ''});
        assert.equal(await field(page, 'force').inputValue(), '');
        assert.equal(await page.locator('.nf-remark').count(), 0);
        await button(page, 'Save').click();
        await saved(page);
        assert.deepEqual(backend.bodies('nativeSave')[0].set, {wind: null, gust: null, lift: null, force: null});
    });

    it('calculates after a successful retry', async () => {
        const page = await openKite({answers, record, results: {earlier: EARLIER, drag: FAILED}});
        await fill(page, {wind: '11'});
        backend.invoked.drag = FAILED;
        await drag(page).getByRole('button', {name: 'Try again'}).click();
        await eventually(async () => assert.equal(backend.bodies('nativeInvoke').length, 1));
        assert.match(await remark(page, 'lift').textContent(), /Not recalculated/);
        backend.invoked.drag = {...DRAG, rows: [{value: '4'}]};
        await drag(page).getByRole('button', {name: 'Try again'}).click();
        await eventually(async () => assert.equal(await field(page, 'lift').textContent(), '15'));
        assert.equal(await field(page, 'force').inputValue(), '880');
        assert.equal(await page.locator('.nf-remark').count(), 0);
        assert.equal(await drag(page).count(), 0);
        await button(page, 'Save').click();
        await saved(page);
        assert.deepEqual(backend.bodies('nativeSave')[0].accepted, []);
    });

    it('keeps a manual value after a successful retry until a recalculation is asked for', async () => {
        const page = await openKite({answers, record, results: {earlier: EARLIER, drag: FAILED}});
        await fill(page, {wind: '11', force: '650'});
        assert.equal(await remark(page, 'force').count(), 0, 'a typed value is not an earlier result');
        backend.invoked.drag = DRAG;
        await drag(page).getByRole('button', {name: 'Try again'}).click();
        await eventually(async () => assert.equal(await field(page, 'lift').textContent(), '14'));
        assert.equal(await field(page, 'force').inputValue(), '650');
        assert.match(await remark(page, 'force').textContent(), /Entered by hand/);
        await fill(page, {gust: '21'});
        assert.equal(await field(page, 'force').inputValue(), '650', 'nor does another input replace it');
        await button(page, 'Save').click();
        await saved(page);
        assert.deepEqual(backend.bodies('nativeSave')[0].set, {wind: '11', gust: '21', force: '650', lift: '14'});
        await remark(page, 'force').getByRole('button', {name: 'Calculate again'}).click();
        await eventualValue(page, 'force', '693');
        assert.equal(await page.locator('.nf-remark').count(), 0);
    });

    it('does not use the rows of an earlier question when the read for a new one fails', async () => {
        const data = pageData(directory('kite-club'), {answers, record, results: {earlier: EARLIER, drag: DRAG}, types: KITE.types});
        Object.assign(data.behaviour.operations.drag, {input: {onOrBefore: {item: 'looseDate'}}});
        data.behaviour.commands.readDrag = {steps: [{do: 'invoke', operation: 'drag'}]};
        data.behaviour.events.push({on: 'change', items: ['looseDate'], command: 'readDrag'}, {on: 'change', items: ['line2'], command: 'readDrag'});
        const page = await openData(data, {assets: directory('kite-club')});
        backend.invoked.drag = FAILED;
        await fill(page, {line2: 'FAKE'});
        await field(page, 'line2').blur();
        await drag(page).getByText('Nothing was changed').waitFor();
        assert.equal(await page.locator('.nf-remark').count(), 0, 'the rows still answer the same question');
        await fill(page, {looseDate: '2026/01/10'});
        await field(page, 'looseDate').blur();
        await eventually(async () => assert.match(await remark(page, 'lift').textContent(), /Not recalculated/));
        assert.equal(await field(page, 'lift').textContent(), '13');
        await button(page, 'Save').click();
        await dialog(page).getByText(/13 is an earlier result/).waitFor();
        await answer(page, 'Cancel');
        backend.invoked.drag = {...DRAG, rows: [{value: '4'}]};
        await drag(page).getByRole('button', {name: 'Try again'}).click();
        await eventually(async () => assert.equal(await field(page, 'lift').textContent(), '14'));
        assert.equal(backend.bodies('nativeInvoke').at(-1).input.onOrBefore, '2026-01-10');
        assert.equal(await page.locator('.nf-remark').count(), 0);
    });

    describe('or that the entry of a save has changed', () => {
        const opened = async () => {
            const data = pageData(directory('kite-club'), {answers: {...answers, values: {...answers.values, looseDate: ['VALUE', '2026/01/10']}}, record, results: {earlier: EARLIER, drag: DRAG}, types: KITE.types});
            Object.assign(data.behaviour.operations.drag, {input: {onOrBefore: {item: 'looseDate'}}});
            data.behaviour.commands.readDrag = {steps: [{do: 'invoke', operation: 'drag'}]};
            data.behaviour.events.push({on: 'change', items: ['line1'], command: 'readDrag'});
            return openData(data, {assets: directory('kite-club')});
        };
        const lift = async (page, text, words) => eventually(async () => {
            assert.equal(await field(page, 'lift').textContent(), text);
            const remarks = await page.locator('.nf-remark').allTextContents();
            assert.ok(words ? remarks.some(remark => words.test(remark)) : !remarks.length, remarks.join('; '));
        });
        const saveWith = async (page, results, meanwhile = () => {}) => {
            backend.next('nativeSave', async reply => {
                await meanwhile();
                const [status, content] = await reply();
                return [status, {...content, results}];
            });
            await button(page, 'Save').click();
        };

        it('is that of the chart after the save, and the next save sends what is made of it', async () => {
            const page = await opened();
            await fill(page, {line2: 'FAKE a'});
            await saveWith(page, {drag: {...DRAG, rows: [{value: '4'}]}});
            await lift(page, '14');
            await button(page, 'Save').click();
            await eventually(async () => assert.deepEqual(backend.bodies('nativeSave').map(({set}) => set), [{line2: 'FAKE a'}, {force: '800', lift: '14'}]));
            await saved(page);
            assert.equal(backend.bodies('nativeInvoke').length, 0, 'the server has read it by itself');
        });

        it('is no edit in a question that always shows the value of the chart, so nothing is unsaved and nobody is asked at the end', async () => {
            const data = pageData(directory('kite-club'), {answers, record, results: {earlier: EARLIER, drag: DRAG}, types: KITE.types});
            const value = {text: {countRows: [{result: 'earlier'}]}};
            data.behaviour.live = [{item: 'line1'}];
            data.behaviour.calculations.push({item: 'line1', value, override: 'allowed', missing: 'keep'});
            const page = await openData(data, {assets: directory('kite-club')});
            await page.evaluate(() => { window.close = () => { document.body.dataset.closed = 'yes'; }; });
            await fill(page, {line2: 'FAKE a'});
            await saveWith(page, {earlier: {...EARLIER, rows: EARLIER.rows.slice(1)}});
            await eventualValue(page, 'line1', '1');
            await saved(page);
            assert.doesNotMatch(await state(page).textContent(), /Unsaved/);
            await button(page, 'Exit').click();
            await page.waitForSelector('body[data-closed]');
        });

        it('is not what was read before the save when nobody could read it after the save', async () => {
            const page = await opened();
            await fill(page, {line2: 'FAKE a'});
            await saveWith(page, {drag: FAILED});
            await drag(page).getByRole('button', {name: 'Try again'}).waitFor();
            await fill(page, {wind: '11'});
            await lift(page, '13', /Not recalculated/);
        });

        for (const [name, date, text, words] of [['stays when a later read with the saved answers fails', '2026/01/10', '14'],
            ['does not stay when a later read with what was entered during the save fails', '2026/01/11', '14', /Not recalculated/]]) it(name, async () => {
            const page = await opened();
            await fill(page, {line2: 'FAKE a'});
            await saveWith(page, {drag: {...DRAG, rows: [{value: '4'}]}}, () => fill(page, {looseDate: '2026/01/11'}));
            await lift(page, '14');
            await fill(page, {looseDate: date});
            backend.next('nativeInvoke', () => [200, {...FAILED, renewed: true}]);
            await fill(page, {line1: 'FAKE b'});
            await field(page, 'line1').blur();
            await drag(page).waitFor();
            await lift(page, text, words);
        });
    });

    it('counts the question that was asked last, not the attempts before it', async () => {
        const data = pageData(directory('kite-club'), {answers: {...answers, values: {...answers.values, looseDate: ['VALUE', '2026/01/10']}}, record, results: {earlier: EARLIER, drag: FAILED}, types: KITE.types});
        Object.assign(data.behaviour.operations.drag, {input: {onOrBefore: {item: 'looseDate'}}});
        data.behaviour.commands.readDrag = {steps: [{do: 'invoke', operation: 'drag'}]};
        data.behaviour.events.push({on: 'change', items: ['looseDate'], command: 'readDrag'}, {on: 'change', items: ['line2'], command: 'readDrag'});
        const page = await openData(data, {assets: directory('kite-club')});
        const ask = async (reply, entry) => {
            const count = backend.bodies('nativeInvoke').length;
            backend.next('nativeInvoke', () => reply);
            await fill(page, entry);
            await field(page, Object.keys(entry)[0]).blur();
            await eventually(async () => assert.equal(backend.bodies('nativeInvoke').length, count + 1));
        };
        const lift = async (text, words) => eventually(async () => {
            assert.equal(await field(page, 'lift').textContent(), text);
            const remarks = await page.locator('.nf-remark').allTextContents();
            assert.ok(words ? remarks.some(remark => words.test(remark)) : !remarks.length, remarks.join('; '));
        });
        await ask([503, {error: {code: 'unavailable', message: 'FAKE busy'}}], {line2: 'FAKE a'});
        await notice(page, 'The drag cannot be read. FAKE busy').waitFor();
        await lift('13');
        await ask([200, {...FAILED, renewed: true}], {looseDate: '2026/01/11'});
        await lift('13', /Not recalculated/);
        await ask([200, {...DRAG, rows: [{value: '4'}], renewed: true}], {line2: 'FAKE b'});
        await lift('14');
        await ask([200, {...DRAG, rows: [{value: '5'}], renewed: false}], {looseDate: '2026/01/10'});
        await lift('13');
        await button(page, 'Save').click();
        await saved(page);
        assert.deepEqual([backend.bodies('nativeSave')[0].set, backend.bodies('nativeSave')[0].accepted], [{line2: 'FAKE b'}, []]);
    });

    it('says beside a list, in a choice and above the form what a read left out', async () => {
        const data = pageData(directory('kite-club'), {record, results: {earlier: {...EARLIER, message: 'FAKE some entries are not shown.'}, drag: DRAG}, types: KITE.types});
        data.layout.pages[0].items.push({kind: 'element', tag: 'ul', region: 'listed', items: [{kind: 'each', from: {result: 'earlier'}, items: [{kind: 'element', tag: 'li', items: ['one']}]}]},
            {kind: 'button', command: 'list', label: 'List'});
        data.behaviour.commands.list = {steps: [{do: 'choose', from: {result: 'earlier'}, as: 'one'}]};
        const page = await openData(data, {assets: directory('kite-club')});
        const notice = page.locator('.nf-notice', {hasText: 'FAKE some entries are not shown.'});
        assert.match(await notice.getAttribute('class'), /alert-info/);
        assert.equal(await page.locator('li.nf-lack, li:has(> .nf-lack)', {hasText: 'FAKE some entries are not shown.'}).count(), 2, 'both lists');
        await button(page, 'List').click();
        await dialog(page).getByText('FAKE some entries are not shown.').waitFor();
        await answer(page, 'Cancel');
    });

    it('reads again in a record that is only read, with a token that can do nothing else', async () => {
        const data = pageData(directory('kite-club'), {answers, record: {...record, isReadOnly: true}, editor: {token: null, readingToken: 'reading-0'}, results: {earlier: EARLIER, drag: FAILED}, types: KITE.types});
        data.behaviour.commands.look = {readOnly: true, steps: [{do: 'invoke', operation: 'judges', as: 'found'}, {do: 'alert', message: 'FAKE looked up'}]};
        data.layout.pages[0].items.push({kind: 'button', command: 'look', label: 'Look'});
        const page = await openData(data, {assets: directory('kite-club')});
        backend.invoked.drag = DRAG;
        await drag(page).getByRole('button', {name: 'Try again'}).click();
        await eventually(async () => assert.equal(await drag(page).count(), 0));
        await button(page, 'Look').click();
        await dialog(page).getByText('FAKE looked up').waitFor();
        assert.deepEqual(backend.bodies('nativeInvoke').map(({token, operation}) => [token, operation]), [['reading-0', 'drag'], ['reading-0', 'judges']]);
        assert.deepEqual([...new Set(backend.requests.map(({kind}) => kind))], ['nativeInvoke']);
    });

    it('says which questions have no place at this clinic, instead of showing them as unanswered', async () => {
        const data = pageData(directory('kite-club'), {...KITE, record, unavailable: ['judge', 'crewName', 'crewRole', 'wind']});
        data.layout.pages[0].items.push({kind: 'element', tag: 'p', region: 'about', items: ['Wind: ', {kind: 'value', value: {item: 'wind'}, empty: 'calm'}]});
        const page = await openData(data, {assets: directory('kite-club')});
        await page.locator('.nf-notice', {hasText: /cannot be shown here.*: Judge; Crew; Wind/}).waitFor();
        assert.equal(await field(page, 'wind').isDisabled(), true);
        assert.match(await remark(page, 'wind').textContent(), /^Not available$/);
        assert.match(await description(page, 'wind'), /Not available/);
        assert.match(await page.locator('p', {hasText: 'Wind: '}).last().textContent(), /Wind: Not available/);
        await fill(page, {gust: '20'});
        await button(page, 'Save').click();
        await answer(page, 'Save anyway');
        await saved(page);
        assert.deepEqual(Object.keys(backend.bodies('nativeSave')[0].set), ['gust']);
    });

    it('never shows a list that cannot be read as an empty one', async () => {
        const repeat = (tag, inside) => ({kind: 'repeat', group: 'crew', items: [{kind: 'element', tag, items: [inside]}], empty: [{kind: 'element', tag, items: ['Nobody flew']}]});
        const shown = async unavailable => {
            const data = pageData(directory('kite-club'), {...KITE, record, unavailable});
            data.layout.pages[0].items.push({kind: 'element', tag: 'div', region: 'crewLines', items: [repeat('p', {kind: 'field', item: 'crewName'})]},
                {kind: 'element', tag: 'table', region: 'crewTable', items: [{kind: 'element', tag: 'tbody', items: [{kind: 'repeat', group: 'crew',
                    items: [{kind: 'element', tag: 'tr', items: [{kind: 'element', tag: 'td', items: [{kind: 'mirror', item: 'crewName'}]}]}]}]}]});
            const page = await openData(data, {assets: directory('kite-club')});
            const notice = await page.locator('.nf-notice', {hasText: 'cannot be shown here'}).allTextContents();
            return [...await page.locator('.nf-page').first().locator(':scope > div, :scope > table').evaluateAll(all => all.slice(-2).map(part => part.innerText.trim())), notice.join()];
        };
        assert.deepEqual(await shown([]), ['Nobody flew', '', '']);
        const [lines, table, words] = await shown(['crewName', 'crewRole']);
        assert.deepEqual([lines, table], ['Not available', 'Not available']);
        assert.match(words, /: Crew(?!.*Role)/, 'the list has one name, not one for each of its questions');
        assert.match(words, /no field for them, or what is stored cannot be read/);
    });

    /** Every kind of node that can show, or be shown for, what an operation gave. */
    function needing(state) {
        const data = pageData(directory('kite-club'), {answers: {values: {secret: ['VALUE', 'FAKE hidden']}, rows: {}}, record, results: {earlier: {state, rows: [], message: 'Earlier flights cannot be shown.'}, drag: DRAG}, types: KITE.types});
        const count = {countRows: {result: 'earlier'}};
        data.behaviour.derived = {none: {type: 'boolean', value: {eq: [count, 0]}}};
        data.messages.flights = 'Flights: {count}.';
        const part = (id, ...items) => ({kind: 'element', tag: 'div', region: id, items});
        const cell = (...items) => ({kind: 'element', tag: 'td', items});
        data.layout.pages[1].items = [
            part('each', {kind: 'each', from: {result: 'earlier'}, items: ['row'], empty: ['No earlier flight']}),
            {kind: 'element', tag: 'table', region: 'rows', items: [{kind: 'element', tag: 'tbody', items: [{kind: 'each', from: {result: 'earlier'},
                items: [{kind: 'element', tag: 'tr', items: [cell('row')]}], empty: [{kind: 'element', tag: 'tr', items: [cell('No row')]}]},
            {kind: 'element', tag: 'tr', when: {derived: 'none'}, items: [cell('First flight')]}]}]},
            part('value', {kind: 'value', value: count, empty: 'Nothing'}),
            part('derived', {kind: 'value', value: {derived: 'none'}, empty: 'Nothing'}),
            part('conditional', {kind: 'value', value: 'Never flown', when: {derived: 'none'}}),
            part('text', {kind: 'text', text: {text: 'flights', with: {count}}}),
            part('textWhen', {kind: 'text', text: 'Never flown', when: {derived: 'none'}}),
            part('when', {kind: 'element', tag: 'b', when: {derived: 'none'}, items: ['Never flown']}),
            part('otherwise', {kind: 'element', tag: 'b', when: {gt: [count, 0]}, items: ['Flown', {kind: 'field', item: 'secret'}]}),
            part('style', {kind: 'element', tag: 'b', styleWhen: [{when: {derived: 'none'}, classes: ['strong']}], items: ['Club']}),
            part('field', {kind: 'field', item: 'judge', styleWhen: [{when: {derived: 'none'}, classes: ['strong']}]}),
            part('button', {kind: 'button', command: 'fold', label: 'First', enabledWhen: {derived: 'none'}}),
            {kind: 'element', tag: 'div', region: 'more', items: []}
        ];
        return data;
    }
    const parts = page => page.evaluate(() => Object.fromEntries([...document.querySelectorAll('.nf-page[data-page=crew] > *')].map((part, index) => [index, part.innerText.replace(/\s+/g, ' ').trim()])));

    for (const state of ['failed', 'denied']) it(`says at every place that a ${state} read is not available, never none, zero or a condition that nobody knows`, async () => {
        const data = needing(state);
        const page = await openData(data, {assets: directory('kite-club')});
        await page.getByRole('link', {name: 'Crew'}).or(page.getByRole('button', {name: 'Crew'})).or(page.getByRole('tab', {name: 'Crew'})).first().click();
        const NOT = 'Not available';
        assert.deepEqual(await parts(page), {0: NOT, 1: NOT + ' ' + NOT, 2: NOT, 3: NOT, 4: NOT, 5: `Flights: ${NOT}.`, 6: NOT, 7: NOT, 8: NOT, 9: 'Club Highlighting not available', 10: 'Highlighting not available', 11: 'First', 12: ''});
        assert.equal(await page.locator('.nf-page[data-page=crew] .pk-strong').count(), 0);
        assert.equal(await page.locator('.nf-page[data-page=crew] table').evaluate(table => [...table.querySelectorAll('td')].every(cell => cell.closest('tr'))), true, 'the words are in a cell of their own');
        assert.equal(await button(page, 'First').isDisabled(), true);
        await page.locator('.nf-notice', {hasText: 'FAKE hidden'}).waitFor();
        backend.invoked.earlier = {state: 'ok', rows: []};
        if (state === 'denied') return;
        await page.locator('.nf-notice', {hasText: 'Earlier flights'}).getByRole('button', {name: 'Try again'}).click();
        await eventually(async () => assert.deepEqual(await parts(page), {0: 'No earlier flight', 1: 'No row First flight', 2: '0', 3: 'Yes', 4: 'Never flown', 5: 'Flights: 0.', 6: 'Never flown', 7: 'Never flown', 8: '', 9: 'Club', 10: '', 11: 'First', 12: ''}));
        assert.equal(await page.locator('.nf-page[data-page=crew] .pk-strong').count(), 2);
        assert.equal(await button(page, 'First').isDisabled(), false);
    });

    it('says in a plot that its values are not available', async () => {
        const page = await openKite({results: {earlier: FAILED, drag: DRAG}});
        assert.match(await page.locator('.nf-plot').innerText(), /not available/);
        assert.doesNotMatch(await page.locator('.nf-plot').innerText(), /no value/i);
        const data = pageData(directory('kite-club'), {...KITE, results: {earlier: FAILED, drag: DRAG}});
        const [plot] = Object.values(data.plots);
        plot.series = [{points: [{x: 1, y: 1, label: 'FAKE point', when: {eq: [{countRows: {result: 'earlier'}}, 0]}}]}];
        const other = await openData(data, {assets: directory('kite-club')});
        assert.match(await other.locator('.nf-plot').innerText(), /not available/, 'nobody knows whether the point belongs here');
        assert.equal(await other.locator('.nf-plot-point').count(), 0);
    });

    it('says in a plot why it lacks the points that this user may not see, also when it has others', async () => {
        const WORDS = 'FAKE Some measurements are not <b>shown</b> here.';
        const text = async result => (await openKite({results: {earlier: result, drag: DRAG}})).locator('.nf-plot').innerText();
        assert.ok(!(await text(EARLIER)).includes(WORDS));
        const some = await text({...EARLIER, message: WORDS});
        assert.equal(some.split(WORDS).length, 2, 'once, as text');
        assert.doesNotMatch(some, /not available/);
        assert.ok((await text({state: 'denied', rows: [], message: WORDS})).includes(WORDS));

        // A reading in another unit is another reason. Neither sentence takes the place of the other.
        const UNIT = 'WT: The reading in the chart is in lbs. This form uses kg, so the reading is not offered here.';
        const data = pageData(directory('kite-club'), {...KITE, results: {earlier: {state: 'denied', rows: [], message: WORDS}, drag: {state: 'ok', rows: [{}], message: UNIT}}});
        const [plot] = Object.values(data.plots);
        plot.series.push({points: [{x: 1, y: {result: 'drag', field: 'value'}, label: 'FAKE drag'}]});
        const both = await openData(data, {assets: directory('kite-club')});
        const said = await both.locator('.nf-plot').innerText();
        assert.deepEqual([said.split(WORDS).length, said.split(UNIT).length], [2, 2], said);
        for (const words of [WORDS, UNIT]) await both.locator('.nf-notice', {hasText: words}).waitFor();
    });

    it('takes nothing from an operation that failed: no answer, no choice of nothing, no unknown condition', async () => {
        // Without words of its own, such as after a lost connection.
        const data = pageData(directory('kite-club'), {answers, record, results: {earlier: {...FAILED, message: null}, drag: DRAG}, types: KITE.types});
        const count = {countRows: {result: 'earlier'}};
        Object.assign(data.behaviour.commands, {
            count: {steps: [{do: 'assign', assign: [{item: 'gust', value: count}, {item: 'line1', value: 'x'}]}]},
            list: {steps: [{do: 'choose', from: {result: 'earlier'}, as: 'one'}, {do: 'assign', assign: [{item: 'line2', value: 'chosen'}]}]},
            warn: {steps: [{do: 'alert', when: {gt: [count, 0]}, message: 'Flown before.'}, {do: 'assign', assign: [{item: 'line2', value: 'warned'}]}]}
        });
        data.layout.pages[0].items.push(...['count', 'list', 'warn', 'fillCrew'].map(command => ({kind: 'button', command, label: 'Run ' + command})));
        const page = await openData(data, {assets: directory('kite-club')});
        await button(page, 'Run count').click();
        await dialog(page).getByText(/Gust.*not available/).waitFor();
        await answer(page, 'OK');
        assert.deepEqual([await field(page, 'gust').inputValue(), await field(page, 'line1').inputValue()], ['20', 'x'], 'never zero for a read that failed');
        await button(page, 'Run list').click();
        await dialog(page).getByText(/not available/).waitFor();
        await answer(page, 'OK');
        assert.equal(await field(page, 'line2').inputValue(), '');
        await button(page, 'Run warn').click();
        await dialog(page).getByText(/not available/).waitFor();
        await answer(page, 'OK');
        await eventualValue(page, 'line2', 'warned');
        await button(page, 'Run fillCrew').click();
        await dialog(page).getByText(/not available/).waitFor();
        await answer(page, 'OK');
    });
});

/** A form with many questions of all kinds on several pages, results over them and a rule for every tenth one. */
function largeForm(size) {
    const data = pageData(directory('river-walk'));
    const types = ['string', 'boolean', 'decimal', 'date', 'choice', 'text'];
    Object.assign(data, {questions: {}, groups: {}});
    const behaviour = data.behaviour = {format: 1, calculations: [], dependencies: [], checks: [], choices: [], lifecycle: data.behaviour.lifecycle};
    const controls = {};
    const pages = [];
    for (let index = 0; index < size; index++) {
        const id = 'q' + index;
        const type = types[index % types.length];
        const page = 'page' + Math.floor(index / 250);
        const isResult = index % 60 === 56;
        data.questions[id] = {type, text: 'Question ' + index, page, group: null, options: type === 'choice' ? [{code: 'a', display: 'One'}, {code: 'b', display: 'Two'}] : [], required: false, readOnly: isResult, maxLength: 200};
        if (type === 'boolean') controls[id] = {control: index % 4 === 1 ? 'yesno' : 'checkbox'};
        if (type === 'text') controls[id] = {control: 'textarea', rows: 2, autoGrow: true, counter: {characters: 150}};
        if (isResult) {
            const items = Array.from({length: 9}, (_, step) => 'q' + (index - 6 * (step + 1))).filter(item => data.questions[item]);
            behaviour.calculations.push({item: id, value: {sumOf: {items}}});
            controls[id] = {control: 'readout'};
        }
        if (index % 10 === 7) behaviour.dependencies.push({items: [id], when: {answered: {item: 'q' + (index - 1)}}, effect: 'enable'});
        if (type === 'decimal') behaviour.checks.push({id: 'c' + index, valid: {ge: [{item: id}, 0]}, items: [id], severity: 'error', on: ['change', 'save'], scope: 'edited', message: 'Not below zero.'});
        if (pages.at(-1)?.id !== page) pages.push({id: page, label: 'Page ' + (pages.length + 1), items: []});
        pages.at(-1).items.push({kind: 'element', tag: 'div', classes: ['nf-question'], items: [{kind: 'element', tag: 'label', for: id, items: ['Question ' + index]}, {kind: 'field', item: id,
            styleWhen: [{when: {answered: {item: id}}, classes: ['marker']}]}]});
    }
    data.layout = {navigation: {style: 'tabs', show: 'one', combined: 'All'}, controls, pages};
    return data;
}

describe('large forms', () => {
    it('opens 2,000 questions in less than a second of work and follows an edit in less than 50 ms', async context2 => {
        const page = await openData(largeForm(1));
        // Processor time decides this test, because on a busy machine the clock tells of the other work there.
        // It does not show waiting, and what is promised is the wait: under a second to open, under 50 ms after an edit.
        // So the clock is printed with the load of the machine. Only a run on a quiet machine shows that the promise is kept.
        const session = await context.newCDPSession(page);
        await session.send('Performance.enable', {timeDomain: 'threadTicks'});
        const worked = async work => {
            const read = async () => (await session.send('Performance.getMetrics')).metrics.find(({name}) => name === 'TaskDuration').value * 1000;
            const before = await read();
            await work();
            return await read() - before;
        };
        const opening = await worked(async () => {
            await page.goto(server.origin + backend.add(largeForm(2000)));
            await page.waitForSelector('#native-form[data-state=open]');
        });
        const clocked = await page.evaluate(() => performance.getEntriesByName('native-form')[0].duration);
        assert.equal(await page.locator('.nf-question').count(), 2000);
        const [edits, waits] = [[], []];
        const edit = async () => {
            for (let index = 0; index < 30; index++) edits.push(await worked(async () => waits.push(await page.evaluate(async text => {
                const from = performance.now();
                const input = document.querySelector('[data-item=q2]');
                input.value = text;
                input.dispatchEvent(new Event('input', {bubbles: true}));
                input.dispatchEvent(new Event('change', {bubbles: true}));
                // What measures the page happens in the next frame.
                await new Promise(resolve => { requestAnimationFrame(resolve); });
                document.body.getBoundingClientRect();
                return performance.now() - from;
            }, String(index)))));
        };
        await edit();
        await page.locator('[role=tab]').last().click();
        await page.waitForTimeout(300);
        await edit();
        const [typical, waited] = [edits, waits].map(times => times.sort((one, other) => one - other)[Math.floor(times.length / 2)]);
        context2.diagnostic(`checked, processor time: first render ${opening.toFixed(0)} ms, median edit ${typical.toFixed(1)} ms, slowest ${edits.at(-1).toFixed(1)} ms`);
        context2.diagnostic(`not checked, clock: first render ${clocked.toFixed(0)} ms, median edit ${waited.toFixed(1)} ms, slowest ${waits.at(-1).toFixed(1)} ms; load ${os.loadavg()[0].toFixed(1)} on ${os.cpus().length} processors`);
        assert.ok(opening < 1000, 'first render took ' + opening);
        assert.ok(typical < 50, 'an edit took ' + typical);
    });

    it('keeps 2,000 changed answers as a draft in less than 50 ms of work, so that nobody who types notices it', async context2 => {
        const page = await openData(largeForm(1));
        const session = await context.newCDPSession(page);
        await session.send('Performance.enable', {timeDomain: 'threadTicks'});
        const read = async () => (await session.send('Performance.getMetrics')).metrics.find(({name}) => name === 'TaskDuration').value * 1000;
        // The timer of the drafts is started by hand, so that its work can be told from all other work.
        await page.addInitScript(() => {
            const start = window.setInterval;
            window.setInterval = (action, time) => {
                if (time === 60000) window.keepNow = action;
                return start(action, time);
            };
        });
        const data = largeForm(2000);
        const all = Object.entries(data.questions).filter(([, {readOnly}]) => !readOnly).map(([id, {type}]) => [id, {boolean: true, decimal: '5', date: '2026-06-01', choice: 'a'}[type] ?? 'FAKE answer of ' + id]);
        data.draft = {saved: '2026-06-15T10:20:30', page: null, isOlder: false, notice: null, set: Object.fromEntries(all), rows: {}};
        await page.goto(server.origin + backend.add(data));
        await button(page, 'Use them').click();
        await page.waitForFunction(() => window.keepNow && document.querySelector('.nf-state').textContent.startsWith('Unsaved'));
        const works = [];
        for (let index = 0; index < 15; index++) {
            await fill(page, {[all[0][0]]: 'FAKE ' + index});
            const before = await read();
            const kept = page.waitForResponse(response => response.url().includes('/nativeDraft'));
            await page.evaluate(() => window.keepNow());
            await (await kept).finished();
            assert.equal(backend.bodies('nativeDraft').length, index + 1);
            await page.waitForTimeout(50);
            works.push(await read() - before);
        }
        const body = backend.bodies('nativeDraft').at(-1);
        assert.ok(Object.keys(body.set).length >= all.length, 'every changed answer is in it');
        const typical = works.sort((one, other) => one - other)[Math.floor(works.length / 2)];
        context2.diagnostic(`processor time of a draft with ${Object.keys(body.set).length} answers, ${JSON.stringify(body).length} characters: median ${typical.toFixed(1)} ms, slowest ${works.at(-1).toFixed(1)} ms`);
        assert.ok(typical < 50, 'a draft took ' + typical);
    });
});

describe('navigation', () => {
    describe('of a package that chooses the first page', () => {
        const initial = {first: [{record: 'page'}, {if: [{eq: [{fact: 'patient.sex'}, 'F']}, 'walk', 'birds']}]};
        const current = async (sex, record) => {
            const data = pageData(directory('river-walk'), {record, facts: {'patient.sex': sex}, types: {facts: {today: 'date', 'patient.sex': 'text'}}});
            data.layout.navigation = {...data.layout.navigation, initial};
            const page = await openData(data);
            return page.evaluate(() => [...document.querySelectorAll('.nf-page')].filter(section => section.offsetParent).map(section => section.dataset.page).join());
        };

        for (const [name, record] of [['a new form', {}], ['a saved record', {id: '7', isNew: false}]]) {
            it('opens it for ' + name + ' that nobody opened at a page', async () => {
                const found = {};
                for (const sex of ['F', 'M', 'X', null]) found[sex] = await current(sex, record);
                assert.deepEqual(found, {F: 'walk', M: 'birds', X: 'birds', null: 'birds'});
            });

            it('opens ' + name + ' at the page that somebody has named', async () => {
                assert.deepEqual([await current('F', {...record, page: 'notes'}), await current('M', {...record, page: 'walk'})], ['notes', 'walk']);
            });
        }
    });

    const walk = (navigation, more = {}) => {
        const data = pageData(directory('river-walk'));
        Object.assign(data.layout, {navigation}, more);
        return data;
    };

    it('turns pages with a pager', async () => {
        const page = await openData(walk({style: 'pager', placement: 'both', next: 'Onwards', previous: 'Back'}));
        assert.equal(await page.locator('nav').count(), 2);
        assert.match(await page.locator('.nf-page-position').first().textContent(), /Page 1 of 3: Walk/);
        assert.equal(await button(page, 'Back').isDisabled(), true);
        await button(page, 'Onwards').click();
        await button(page, 'Onwards').click();
        await eventually(async () => assert.deepEqual(await visible(page), ['notes']));
        assert.equal(await button(page, 'Onwards').isDisabled(), true);
        assert.match(await page.locator('.nf-page-position').last().textContent(), /Page 3 of 3: Notes/);
    });

    it('goes through numbered steps', async () => {
        const page = await openData(walk({style: 'steps'}));
        await button(page, 'Next').click();
        await eventually(async () => assert.deepEqual(await visible(page), ['birds']));
        assert.equal(await page.locator('ol [aria-current]').textContent(), 'Birds');
        await page.locator('ol').getByRole('button', {name: 'Notes'}).click();
        await eventually(async () => assert.deepEqual(await visible(page), ['notes']));
    });

    describe('below the title that stays at the top', () => {
        /** Whether the element, or as much of it as fits, is in the window with nothing over its upper edge. The page may scroll there slowly. */
        const isFree = (locator, message) => eventually(async () => assert.equal(await locator.evaluate(node => {
            const {left, top, bottom} = node.getBoundingClientRect();
            const over = document.elementFromPoint(left + 3, top + 2);
            const isIn = top >= 0 && (bottom <= innerHeight || top < innerHeight / 2);
            return isIn ? node.contains(over) || 'below ' + over?.textContent.slice(0, 60) : `from ${top} to ${bottom} of ${innerHeight}`;
        }), true, message));

        // The smallest one is what is left of 1280 x 1024 when everything is shown at 400 %.
        for (const [width, height] of [[1920, 1080], [600, 450], [320, 256]]) for (const size of [100, 200]) {
            it(`shows what the page goes to in a window of ${width} x ${height} with the text at ${size} %`, async () => {
                const data = walk({style: 'none', show: 'one'});
                data.form.title = 'FAKE river walk with a title that needs more than one line';
                const far = {kind: 'element', tag: 'div', style: {height: '2500px'}, items: ['FAKE']};
                data.layout.pages.forEach(({items}, index) => {
                    items.unshift({kind: 'button', command: 'nextPage', label: 'First of ' + index}, far);
                    items.push(far, {kind: 'button', command: 'nextPage', label: 'Onwards'});
                });
                data.questions.guide.required = true;
                const page = await openData(data, {viewport: {width, height}});
                await page.evaluate(percent => { document.documentElement.style.fontSize = percent + '%'; }, size);
                // A check that jumps to a question, from the end of the page.
                await button(page, 'Onwards').scrollIntoViewIfNeeded();
                await page.keyboard.press('End');
                await button(page, 'Save and exit').click();
                const problem = page.locator('.nf-problems').getByRole('button', {name: 'Guide'});
                await isFree(page.locator('.nf-problems'), 'the list of problems');
                await problem.click();
                await eventually(async () => assert.equal(await focused(page), 'guide'));
                await isFree(field(page, 'guide'), 'the question');
                // The browser itself goes to what the Tab key reaches, here backwards from below.
                await field(page, 'guide').fill('FAKE guide');
                await page.evaluate(() => { const box = document.querySelector('[data-item=guide]').getBoundingClientRect(); scrollBy({top: box.bottom + 40, behavior: 'instant'}); });
                await field(page, 'distance').evaluate(node => node.focus({preventScroll: true}));
                await page.keyboard.press('Shift+Tab');
                await eventually(async () => assert.equal(await focused(page), 'guide'));
                await isFree(field(page, 'guide'), 'the question that Tab reached');
                await button(page, 'Onwards').click();
                await eventually(async () => assert.deepEqual(await visible(page), ['birds']));
                await isFree(button(page, 'First of 1'), 'the first line of the next page');
            });
        }
    });

    it('shows all pages below each other or side by side, with links to them', async () => {
        const all = await openData(walk({style: 'links', show: 'all'}));
        assert.deepEqual(await visible(all), ['walk', 'birds', 'notes']);
        await all.locator('nav').getByRole('button', {name: 'Notes'}).click();
        await eventually(async () => assert.equal(await all.evaluate(() => { const {top} = document.querySelector('[data-page=notes]').getBoundingClientRect(); return top >= -1 && top < innerHeight; }), true));
        const rows = ['walk', 'birds'].map((id, index) => ({id, label: id, items: [{kind: 'element', tag: 'table', items: [{kind: 'element', tag: 'tbody', items: [
            {kind: 'element', tag: 'tr', alignRow: 'first', style: {height: 40 + 30 * index + 'px'}, items: [{kind: 'element', tag: 'td', items: ['cell ' + id]}]}]}]}]}));
        const spread = await openData(walk({style: 'none', show: 'spread', alignRows: true}, {pages: rows}));
        assert.deepEqual(await visible(spread), ['walk', 'birds']);
        const boxes = await spread.locator('tr').evaluateAll(lines => lines.map(line => { const {top, height} = line.getBoundingClientRect(); return [top, height]; }));
        assert.deepEqual(boxes[0], boxes[1], 'rows of the same name have the same place and height');
    });

    it('saves or asks before it leaves a page, where the form wants that', async () => {
        const page = await openData(walk({style: 'tabs', saveOnLeave: 'changed'}));
        await page.getByRole('tab', {name: 'Birds'}).click();
        await eventually(async () => assert.deepEqual(await visible(page), ['birds']));
        await page.getByRole('tab', {name: 'Walk'}).click();
        await field(page, 'guide').fill('FAKE guide');
        await page.getByRole('tab', {name: 'Birds'}).click();
        await answer(page, 'Cancel');
        assert.deepEqual(await visible(page), ['walk']);
        await page.getByRole('tab', {name: 'Birds'}).click();
        await answer(page, 'Save');
        await eventually(async () => assert.deepEqual(await visible(page), ['birds']));
        assert.equal(backend.bodies('nativeSave').length, 1);
        const always = await openData(walk({style: 'tabs', saveOnLeave: 'always'}));
        await always.locator('[data-item=guide]').fill('FAKE guide');
        await always.getByRole('tab', {name: 'Birds'}).click();
        await eventually(async () => assert.deepEqual(await visible(always), ['birds']));
        assert.equal(backend.bodies('nativeSave').length, 2);
    });

    it('holds the clinician at the next button for what is needed to go on, and leaves tabs and the way back free', async () => {
        const [first, second] = ['line1', 'remark'];
        const make = style => {
            const data = pageData(directory('kite-club'), KITE);
            data.layout.navigation = {style, saveOnLeave: 'never'};
            data.layout.pages.forEach(page => { delete page.when; });
            data.behaviour.events = [];
            data.behaviour.commands.toAbout = {steps: [{do: 'page', page: 'about'}]};
            data.layout.actions = {items: ['nextPage', 'previousPage', 'toAbout'].map(command => ({kind: 'button', command, label: {nextPage: 'Onwards', previousPage: 'Back', toAbout: 'To the end'}[command]}))};
            data.behaviour.checks = [{id: 'forward', items: [first], valid: {answered: {item: first}}, on: ['nextPage'], scope: 'always', severity: 'error', message: 'FAKE needed to go on'},
                {id: 'always', items: [second], valid: {ne: [{item: second}, 'FAKE stop']}, on: ['leavePage'], scope: 'edited', severity: 'error', message: 'FAKE not a place to leave'}];
            data.behaviour.dependencies = [{items: [second], when: true, effect: 'require', on: ['nextPage'], message: 'FAKE required to go on'}];
            return openData(data, {assets: directory('kite-club')});
        };
        const page = await make('tabs');
        const press = name => /^(Flight|Crew|About)$/.test(name) ? page.getByRole('tab', {name}).click() : button(page, name).click();
        const goes = async (name, id) => {
            await press(name);
            await eventually(async () => assert.deepEqual(await visible(page), [id]));
        };
        const isHeld = async (name, id, text) => {
            await press(name);
            await page.locator('.nf-problems', {hasText: text}).waitFor();
            assert.deepEqual(await visible(page), [id]);
        };
        await isHeld('Onwards', 'flight', 'FAKE needed to go on');
        await goes('About', 'about');
        await goes('Flight', 'flight');
        await goes('To the end', 'about');
        await goes('Flight', 'flight');
        await fill(page, {[first]: 'FAKE'});
        await goes('Onwards', 'crew');
        await isHeld('Onwards', 'crew', 'FAKE required to go on');
        await goes('Back', 'flight');
        await goes('Onwards', 'crew');
        await fill(page, {[second]: 'FAKE stop'});
        for (const name of ['Flight', 'About', 'Back', 'Onwards', 'To the end']) await isHeld(name, 'crew', 'FAKE not a place to leave');
        await fill(page, {[second]: 'FAKE'});
        await goes('Onwards', 'about');
        // The buttons of a pager are the same command.
        const pager = await make('pager');
        await pager.locator('nav').getByRole('button', {name: 'Next'}).first().click();
        await pager.locator('.nf-problems', {hasText: 'FAKE needed to go on'}).waitFor();
        assert.deepEqual(await visible(pager), ['flight']);
    });

    it('opens the page of the record, or the one that the form calculates', async () => {
        assert.deepEqual(await visible(await openData({...walk({style: 'tabs'}), record: {...walk({}).record, page: 'notes'}})), ['notes']);
        assert.deepEqual(await visible(await openData(walk({style: 'custom', initial: {if: [{record: 'isNew'}, 'birds', 'walk']}}))), ['birds']);
    });
});

describe('a box of a package outside the sheet', () => {
    it('covers neither the patient, the title and the save state, nor what CARLOS says', async () => {
        const data = pageData(directory('river-walk'), {notices: [{severity: 'warning', text: 'FAKE notice', url: null}]});
        data.layout.pages[0].items.unshift({kind: 'element', tag: 'div', style: {position: 'absolute', top: '-400px', left: '-20px', width: '900px', height: '420px', background: '#ffffff', 'z-index': '9999'}, items: ['FAKE cover']});
        const page = await openData(data);
        await page.locator('.nf-state').evaluate(state => { state.textContent = 'FAKE state'; });
        for (const selector of ['.native-form-patient', '.nf-title', '.nf-state', '.nf-notice p'])
            assert.equal(await page.locator(selector).first().evaluate(element => {
                const {left, top, height} = element.getBoundingClientRect();
                return element.contains(document.elementFromPoint(left + 14, top + height / 2));
            }), true, selector);
    });
});

describe('a record that can only be read', () => {
    const locked = {record: {id: '7', isNew: false, isReadOnly: true}, editor: {token: null}};

    it('shows the end of a long answer to the keyboard, in one line and in several, and takes no key as an answer', async () => {
        const line = 'FAKE ' + 'long '.repeat(80) + 'end';
        const area = Array.from({length: 30}, (_, index) => 'FAKE line ' + index).join('\n');
        const page = await openKite({...locked, answers: {values: {line1: ['VALUE', line], remark: ['VALUE', area]}, rows: {}}});
        for (const [item, text] of [['line1', line], ['remark', area]]) {
            const control = field(page, item);
            if (!await control.isVisible()) await page.locator('.nf-navigation').getByText('Crew').first().click();
            await control.focus();
            assert.equal(await focused(page), item);
            // The browser moves through a box that is read-only with these keys, and not at all through one that is disabled.
            if (item === 'line1') await page.keyboard.press('End');
            else for (let index = 0; index < 30; index++) await page.keyboard.press('PageDown');
            await eventually(async () => assert.equal(await control.evaluate(input => input.scrollLeft + input.clientWidth >= input.scrollWidth - 1 &&
                input.scrollTop + input.clientHeight >= input.scrollHeight - 1 && input.scrollLeft + input.scrollTop > 0), true, item + ' shows its end'));
            await page.keyboard.type('x');
            await page.keyboard.press('Backspace');
            assert.equal(await control.inputValue(), text);
        }
    });

    /** Rules of a package that take the mark of the browser away: one that a real package has, and one that leaves nothing out. */
    const BARE = {appearance: 'none', width: '13px', height: '13px', position: 'relative'};
    const BOXES = {
        free: null,
        shaded: {set: {...BARE, 'background-color': 'white', 'border-style': 'solid', 'border-width': '1px'}},
        covered: {important: true, set: {...BARE, background: 'none', 'background-color': 'white', border: '6px solid black'}}
    };
    for (const [look, name, model] of [['CARLOS', 'river-walk', 'marked'], ['plain', 'kite-club', 'tail']]) for (const isLocked of [false, true])
        it(`shows and prints a tick that can be told from an empty box, in the ${look} look, ${isLocked ? 'locked' : 'open'}`, async () => {
            const data = pageData(directory(name), {...name === 'kite-club' ? KITE : {}, ...isLocked ? locked : {}});
            const [{id, items}] = data.layout.pages;
            data.layout.styles = [...data.layout.styles ?? [], ...Object.entries(BOXES).filter(([, rule]) => rule).map(([rule, more]) => ({select: `input.${rule}`, ...more}))];
            const pairs = Object.keys(BOXES).flatMap(rule => ['checkbox', 'radio'].map(control => [rule, control]));
            for (const [rule, control] of pairs) for (const state of ['ticked', 'empty']) {
                const item = rule + control + state;
                data.questions[item] = {...data.questions[model], page: id, text: item};
                data.layout.controls[item] = {control};
                items.push({kind: 'field', item, classes: [rule]});
                if (state === 'ticked') data.answers.values[item] = ['VALUE', 'true'];
            }
            const page = await openData(data, {assets: directory(name)});
            const paper = await context.newPage();
            // How many points are dark: on paper as a printer without colours has them, on the screen in every shade, where a locked box is pale.
            const darkOf = async (item, media) => paper.evaluate(async ([source, isPaper]) => {
                const image = await createImageBitmap(await (await fetch('data:image/png;base64,' + source)).blob());
                const canvas = new OffscreenCanvas(image.width, image.height).getContext('2d');
                canvas.drawImage(image, 0, 0);
                const {data: points} = canvas.getImageData(0, 0, image.width, image.height);
                let count = 0;
                for (let i = 0; i < points.length; i += 4) {
                    const shade = 1 - (points[i] + points[i + 1] + points[i + 2]) / 765;
                    count += isPaper ? Number(shade > 0.45) : shade;
                }
                return Math.round(count);
            }, [(await field(page, item).screenshot()).toString('base64'), media === 'print']);
            const alike = [];
            for (const media of ['screen', 'print']) {
                await page.emulateMedia({media});
                for (const [rule, control] of pairs) {
                    const [ticked, empty] = [await darkOf(rule + control + 'ticked', media), await darkOf(rule + control + 'empty', media)];
                    if (Math.abs(ticked - empty) < (media === 'print' ? 15 : 5)) alike.push(`${media} ${rule} ${control}: ${ticked} and ${empty} dark points`);
                    // A mark that is a background is printed only where the style sheet asks for it.
                    const [appearance, adjust] = await field(page, rule + control + 'ticked').evaluate(input => [getComputedStyle(input).appearance, getComputedStyle(input).printColorAdjust]);
                    if (appearance === 'none' && adjust !== 'exact') alike.push(`${media} ${rule} ${control}: a printer can leave the mark out`);
                }
            }
            assert.deepEqual(alike, []);
        });
});

describe('printing and reports', () => {
    it('prints the pages without the parts that belong to the screen, and long answers in full', async () => {
        const page = await openWalk();
        await page.getByRole('radio', {name: 'Yes'}).check();
        await fill(page, {rain: 'one', guide: 'FAKE guide'});
        await page.getByRole('tab', {name: 'Notes'}).click();
        await fill(page, {summary: Array.from({length: 12}, (_, index) => 'line ' + index).join('\n')});
        await page.evaluate(() => { window.print = () => { dispatchEvent(new Event('beforeprint')); document.body.dataset.printed = 'yes'; }; });
        await button(page, 'Print').click();
        await answer(page, 'Print without saving');
        await page.waitForSelector('body[data-printed]');
        await page.emulateMedia({media: 'print'});
        const shown = async selector => page.locator(selector).evaluateAll(elements => elements.filter(element => element.offsetParent).length);
        assert.equal(await shown('.nf-page'), 3, 'all pages');
        assert.equal(await shown('.nf-actions, .nf-navigation, .nf-state, .nf-calendar-button, .nf-counter'), 0);
        assert.equal(await shown('.native-form-patient, .nf-title'), 2, 'paper says whose form it is, and which');
        assert.equal(await shown('.nf-print-note'), 1, 'paper says that answers are not saved');
        assert.match(await page.locator('.nf-print-copy').last().textContent(), /line 11/);
        assert.equal(await field(page, 'summary').isVisible(), false);
        assert.deepEqual(await page.locator('textarea').evaluateAll(areas => [...new Set(areas.map(area => getComputedStyle(area).resize))]), ['none']);
        const pdf = await page.pdf({preferCSSPageSize: true});
        assert.ok(pdf.subarray(0, 4).toString() === '%PDF');
    });

    /** Presses the print button of the page without a printer: afterwards the page is as it is on paper. */
    async function print(page) {
        await page.evaluate(() => { window.print = () => { dispatchEvent(new Event('beforeprint')); document.body.dataset.printed = 'yes'; }; delete document.body.dataset.printed; });
        await button(page, 'Print').click();
        await page.waitForSelector('body[data-printed]');
        await page.emulateMedia({media: 'print'});
    }
    const unshown = page => page.locator('.nf-print-list li:visible').allTextContents();
    const note = async page => (await page.locator('.nf-print-note:visible').allTextContents()).join();
    const record = {id: '7', isNew: false};

    it('leaves the buttons of a page off the paper, unless the package shows them there, and keeps words that lead somewhere', async () => {
        const data = pageData(directory('river-walk'), {record});
        data.behaviour.commands = {...data.behaviour.commands, look: {readOnly: true, steps: [{do: 'alert', message: 'FAKE'}]}};
        const place = (label, more) => ({kind: 'button', command: 'look', label, ...more});
        data.layout.pages[0].items.push(place('FAKE usual'), place('FAKE shown', {classes: ['kept']}), place('FAKE words', {appearance: 'link'}), place('FAKE plain', {appearance: 'plain'}));
        // What a package says about the screen says nothing about paper.
        data.layout.styles.push({select: 'button', set: {display: 'inline-block'}}, {select: '.kept', set: {display: 'inline'}, media: 'print'});
        const page = await openData(data);
        const seen = () => page.getByRole('button', {name: /^FAKE/}).allTextContents();
        assert.deepEqual(await seen(), ['FAKE usual', 'FAKE shown', 'FAKE words', 'FAKE plain']);
        await print(page);
        assert.deepEqual(await seen(), ['FAKE shown', 'FAKE words', 'FAKE plain']);
    });

    it('lists on paper every recorded answer that has no visible place there', async () => {
        const page = await openWalk({record, answers: {values: {extra: ['VALUE', 'FAKE hidden at opening'], weather: ['VALUE', '1'], guide: ['VALUE', 'FAKE guide']}, rows: {}},
            undisplayed: [{label: 'old_code', text: 'FAKE 17', group: 'answers'}]});
        await print(page);
        assert.deepEqual(await unshown(page), ['Extra remark: FAKE hidden at opening', 'old_code: FAKE 17']);
        assert.match(await page.locator('.nf-print-list').textContent(), /recorded.*not shown/i);
        assert.equal(await page.getByText('Only one page').count(), 0);
        await page.evaluate(() => dispatchEvent(new Event('afterprint')));
        await page.emulateMedia({media: 'screen'});
        assert.equal(await page.locator('.nf-print-list').count(), 0);
    });

    it('takes a text of blanks for no answer on paper, and leaves out the white space around another one', async () => {
        const BLANKS = '  \n\t\n \n\n\n\n\n\n\n\n';
        const data = pageData(directory('river-walk'), {record, answers: {values: {extra: ['VALUE', '   '], guide: ['VALUE', '  FAKE Moss '], rain: ['VALUE', BLANKS], summary: ['VALUE', '\n\n  FAKE one\n  two \n\n\n\n\n\n\n\n'], homeTown: ['VALUE', ' '.repeat(200)]}, rows: {}},
            undisplayed: [{label: 'old_code', text: ' \n', group: 'answers'}]});
        const page = await openData(data);
        const heightOf = async item => page.evaluate(id => {
            const [input] = document.querySelectorAll(`#native-form [data-item="${id}"]`);
            const shown = input.classList.contains('nf-print-long') ? input.nextElementSibling : input;
            return [shown.textContent, Math.round(shown.getBoundingClientRect().height)];
        }, item);
        await print(page);
        assert.deepEqual(await unshown(page), []);
        const [[blank, height], [text]] = [await heightOf('rain'), await heightOf('summary')];
        assert.deepEqual([blank, text], ['', 'FAKE one\n  two'], 'the white space inside belongs to the text');
        assert.deepEqual(await page.locator('.nf-print-copy').allTextContents(), ['FAKE Moss', '', 'FAKE one\n  two']);
        data.answers.values.rain = ['VALUE', 'FAKE'];
        const short = await openData(data);
        await print(short);
        const other = await short.locator('#native-form [data-item=rain], #native-form [data-item=rain] + .nf-print-copy').evaluateAll(all => Math.round(Math.max(...all.map(node => node.getBoundingClientRect().height))));
        assert.ok(height <= other + 2, `an empty text of ${height}px beside a line of ${other}px`);
        await page.evaluate(() => dispatchEvent(new Event('afterprint')));
        await page.emulateMedia({media: 'screen'});
        await button(page, 'Save').click();
        await waitForState(page, 'no changes');
        assert.equal(await field(page, 'rain').inputValue(), BLANKS, 'the stored text stays as it is');
    });

    it('prints the line of the patient, unless the package keeps it on the screen', async () => {
        for (const [patientLine, isPrinted] of [[undefined, true], ['screen', false]]) {
            const data = pageData(directory('river-walk'), {record});
            if (patientLine) data.layout.patientLine = patientLine;
            const page = await openData(data);
            const line = page.getByText('FAKE-Moss, FAKE-Robin');
            assert.equal(await line.isVisible(), true);
            await print(page);
            assert.equal(await line.isVisible(), isPrinted, String(patientLine));
            assert.equal(await page.locator('.nf-title').isVisible(), true);
        }
    });

    it('lists on paper what a folded part, a hidden control or a closed page keeps, and nothing that is there', async () => {
        const data = pageData(directory('kite-club'), {...KITE, record, answers: {values: {secret: ['VALUE', 'FAKE secret'], legacy: ['VALUE', 'FAKE legacy'], wind: ['VALUE', '1'], gust: ['VALUE', '2'], remark: ['VALUE', 'FAKE on another page'], orphan: ['VALUE', 'FAKE orphan']}, rows: {}}});
        // The package itself leaves the remark out on paper.
        data.layout.styles.push({select: 'textarea', set: {display: 'none'}, media: 'print'});
        data.questions.orphan = {type: 'string', text: 'Orphan', page: 'crew', group: null, options: [], required: false, readOnly: false, maxLength: null};
        const page = await openData(data, {assets: directory('kite-club')});
        await print(page);
        assert.deepEqual((await unshown(page)).sort(), ['Folded remark: FAKE secret', 'Old number: FAKE legacy', 'Orphan: FAKE orphan', 'Remark: FAKE on another page']);
        const pdf = await page.pdf({preferCSSPageSize: true});
        assert.ok(pdf.subarray(0, 4).toString() === '%PDF');
        await page.emulateMedia({media: 'screen'});
        await page.evaluate(() => dispatchEvent(new Event('afterprint')));
        await button(page, 'Crew').click();
        await button(page, 'More').click();
        await print(page);
        assert.deepEqual((await unshown(page)).sort(), ['Old number: FAKE legacy', 'Orphan: FAKE orphan', 'Remark: FAKE on another page'], 'an open part is on the paper itself');
    });

    it('leaves out of that list what the clinician does not print', async () => {
        const data = pageData(directory('kite-club'), {...KITE, record, answers: {values: {legacy: ['VALUE', 'FAKE legacy'], secret: ['VALUE', 'FAKE secret'], remark: ['VALUE', 'FAKE on another page']}, rows: {}}});
        data.layout.sheet.print.pages = 'current';
        const page = await openData(data, {assets: directory('kite-club')});
        await print(page);
        assert.deepEqual(await unshown(page), ['Old number: FAKE legacy']);
        assert.match(await page.locator('.nf-print-list:visible').first().textContent(), /^Only one page of this form is printed: \S/);
    });

    it('prints one page without an empty sheet before it, and names it only when an answer of another page is not on it', async () => {
        const make = async values => {
            const data = pageData(directory('kite-club'), {...KITE, record: {...record, page: 'crew'}, answers: {values, rows: {}}});
            data.layout.sheet.print.pages = 'current';
            data.layout.pages[1].items.push({kind: 'mirror', item: 'line1'});
            const page = await openData(data, {assets: directory('kite-club')});
            await print(page);
            return page;
        };
        const breaks = page => page.locator('.nf-page:visible').evaluateAll(pages => pages.map(section => section.dataset.page + ' ' + getComputedStyle(section).breakBefore));
        const part = page => page.locator('.nf-print-list', {hasText: 'Only one page'}).count();
        const same = await make({line1: ['VALUE', 'FAKE on both'], remark: ['VALUE', 'FAKE'], tail: ['VALUE', 'false']});
        assert.deepEqual([await breaks(same), await part(same)], [['crew auto'], 0], 'the other page has the same answer, and an empty box');
        assert.equal(await part(await make({line1: ['VALUE', 'FAKE'], line2: ['VALUE', 'FAKE only there']})), 1);
        assert.equal(await part(await make({legacy: ['VALUE', 'FAKE hidden on the other page']})), 1);
        const all = pageData(directory('kite-club'), {...KITE, record});
        all.layout.pages[0].when = {eq: [1, 2]};
        all.layout.pages[2].when = {eq: [1, 1]};
        const page = await openData(all, {assets: directory('kite-club')});
        await print(page);
        assert.deepEqual(await breaks(page), ['crew auto', 'about page'], 'a closed page takes no paper');
    });

    it('says on paper that a form was never saved, or that it holds something that is not saved', async () => {
        const fresh = await openWalk({initial: {guide: ['VALUE', 'FAKE Moss']}});
        await print(fresh);
        assert.equal(await note(fresh), '', 'an empty form, to be filled in by hand');
        await fresh.emulateMedia({media: 'screen'});
        await fill(fresh, {distance: '2'});
        await fresh.emulateMedia({media: 'print'});
        assert.match(await note(fresh), /^Not saved/);
        await fresh.emulateMedia({media: 'screen'});
        await button(fresh, 'Save').click();
        await saved(fresh);
        await fresh.emulateMedia({media: 'print'});
        assert.equal(await note(fresh), '');
        await fresh.emulateMedia({media: 'screen'});
        await fill(fresh, {distance: '3'});
        await fresh.emulateMedia({media: 'print'});
        assert.equal(await note(fresh), 'Contains answers that are not saved.');
        const suggested = await openWalk({record, initial: {guide: ['VALUE', 'FAKE Moss']}, waiting: {guide: ''}});
        await print(suggested);
        assert.equal(await note(suggested), 'Contains answers that are not saved.');
        assert.equal(await state(suggested).textContent(), '', 'leaving such a form asks nothing');
        const recorded = await openWalk({record, answers: {values: {guide: ['VALUE', 'FAKE Moss']}, rows: {}}});
        await print(recorded);
        assert.equal(await note(recorded), '');
    });

    describe('of something that is not in the chart', () => {
        const NEW = 'This form is not saved yet. If you print it without saving, the printed pages say that it is not saved.';
        const CHANGED = 'Your latest changes are not saved. If you print without saving, the printed pages say that they are not saved.';
        const printed = page => page.evaluate(() => {
            const {printed} = document.body.dataset;
            delete document.body.dataset.printed;
            return printed ?? null;
        });
        /** A form that asks before every save, with the two ways to print what the window shows. */
        const openAsking = async more => {
            const data = pageData(directory('kite-club'), {...KITE, ...more});
            data.behaviour.lifecycle = {...data.behaviour.lifecycle, confirmSave: {save: 'FAKE save now?'}};
            data.behaviour.commands.report.steps = [{do: 'print', report: 'sheet', selection: 'calm', save: 'never'}];
            const page = await openData(data, {assets: directory('kite-club')});
            await page.evaluate(() => { window.print = () => { document.body.dataset.printed = document.querySelector('.nf-print-note').textContent || 'clean'; }; });
            return page;
        };
        const buttons = page => dialog(page).getByRole('button').allTextContents();

        it('asks nothing while nothing was entered, and prints without a mark', async () => {
            for (const more of [{initial: {remark: ['VALUE', 'FAKE prefilled']}}, {record, answers: {values: {wind: ['VALUE', '3']}, rows: {}}}]) {
                const page = await openAsking(more);
                await button(page, 'Print').click();
                await eventually(async () => assert.equal(await printed(page), 'clean'));
                await button(page, 'PDF').click();
                await dialog(page).locator('iframe').waitFor();
                assert.deepEqual([backend.bodies('nativeSave'), backend.bodies('nativeReport').at(-1).set], [[], {}]);
            }
        });

        for (const [kind, more, words] of [['a new form', {}, NEW], ['a changed record', {record, answers: {values: {wind: ['VALUE', '3'], gust: ['VALUE', '4']}, rows: {}}}, CHANGED]]) {
            it('asks first, and saves like the button does, for the pages of ' + kind, async () => {
                const page = await openAsking(more);
                await fill(page, {wind: '5', gust: '6'});
                await button(page, 'Print').click();
                await dialog(page).getByText(words, {exact: true}).waitFor();
                assert.deepEqual(await buttons(page), ['Cancel', 'Print without saving', 'Save and print']);
                await answer(page, 'Cancel');
                assert.equal(await printed(page), null);
                await button(page, 'Print').click();
                await answer(page, 'Print without saving');
                await eventually(async () => assert.match(await printed(page) ?? '', /not (in the chart|saved)\.$/));
                assert.deepEqual(backend.bodies('nativeSave'), []);
                await button(page, 'Print').click();
                await answer(page, 'Save and print');
                await dialog(page).getByText('FAKE save now?').waitFor();
                await answer(page, 'Cancel');
                assert.deepEqual([await printed(page), backend.bodies('nativeSave')], [null, []]);
                await button(page, 'Print').click();
                await answer(page, 'Save and print');
                await answer(page, 'Save');
                await eventually(async () => assert.equal(await printed(page), 'clean'));
                assert.deepEqual(backend.bodies('nativeSave').map(({submission, timed}) => [submission, timed]), [['save', false]]);
            });

            it('asks first, and saves like the button does, for a report of ' + kind, async () => {
                const page = await openAsking(more);
                await fill(page, {wind: '5', gust: '6'});
                await button(page, 'PDF').click();
                await dialog(page).getByText(words, {exact: true}).waitFor();
                assert.deepEqual(await buttons(page), ['Cancel', 'Print without saving', 'Save and print']);
                await answer(page, 'Cancel');
                assert.deepEqual(backend.bodies('nativeReport'), []);
                await button(page, 'PDF').click();
                await answer(page, 'Print without saving');
                await dialog(page).locator('iframe').waitFor();
                await answer(page, 'Close');
                await button(page, 'PDF').click();
                await answer(page, 'Save and print');
                await answer(page, 'Save');
                await dialog(page).locator('iframe').waitFor();
                const id = await page.evaluate(() => new URL(location.href).searchParams.get('formId'));
                assert.deepEqual(backend.bodies('nativeReport').map(({token, record: named, set}) => [token, named, set.wind]), [['token-0', null, '5'], [null, id, undefined]]);
            });
        }

        it('asks nothing where the package saves before it prints, and prints nothing when a check refuses the save', async () => {
            const data = pageData(directory('kite-club'), KITE);
            data.behaviour.commands.report.steps = [{do: 'print', report: 'sheet', selection: 'calm', save: 'changed'}];
            data.behaviour.checks = [...data.behaviour.checks, {id: 'crewed', severity: 'error', on: ['save'], items: ['line1'], valid: {answered: {item: 'line1'}}, message: 'FAKE who flies?', scope: 'always'}];
            const page = await openData(data, {assets: directory('kite-club')});
            await page.evaluate(() => { window.print = () => { document.body.dataset.printed = 'yes'; }; });
            await fill(page, {wind: '5', gust: '6'});
            await button(page, 'Print').click();
            await dialog(page).getByText('FAKE who flies?').waitFor();
            assert.deepEqual(await dialog(page).getByRole('button').allTextContents(), ['Cancel', 'Print as it is'], 'a save is not offered that would be refused');
            await answer(page, 'Cancel');
            await button(page, 'PDF').click();
            await dialog(page).getByText('FAKE who flies?').waitFor();
            await answer(page, 'Cancel');
            assert.deepEqual([await printed(page), backend.bodies('nativeSave'), backend.bodies('nativeReport')], [null, [], []]);
            await fill(page, {line1: 'FAKE Ash'});
            await button(page, 'PDF').click();
            await dialog(page).locator('iframe').waitFor();
            assert.deepEqual([backend.bodies('nativeSave').length, backend.bodies('nativeReport').at(-1).set], [1, {}]);
        });
    });

    it('prints a long answer in full, also on a page that is not open and in a field that is narrower on paper', async () => {
        const data = pageData(directory('river-walk'), {record, answers: {values: {summary: ['VALUE', 'one\ntwo\nthree\nfour\nfive\nsix'], homeTown: ['VALUE', 'FAKE fourteen!'], walkTown: ['VALUE', 'FAKE'], guide: ['VALUE', 'FAKE '.repeat(30).trim()]}, rows: {}}});
        const field = (item, width) => ({kind: 'field', item, style: {width}});
        data.layout.controls = {...data.layout.controls, summary: {control: 'textarea', rows: 2, cols: 60}};
        data.layout.pages[0].items = [field('guide', '100%')];
        data.layout.pages[2].items = [{kind: 'field', item: 'summary'}, field('homeTown', '60px'), field('walkTown', '200px')];
        const page = await openData(data, {viewport: {width: 1900, height: 900}});
        await print(page);
        const copies = await page.locator('.nf-print-copy:visible').allTextContents();
        assert.deepEqual(copies.map(text => text.slice(0, 13)), ['FAKE FAKE FAK', 'one\ntwo\nthree', 'FAKE fourteen']);
        assert.match(copies[1], /six$/);
        assert.equal(await page.locator('[data-item=walkTown]').isVisible(), true, 'a short answer stays in its field');
        assert.equal(await page.locator('.nf-page[data-page=walk]').evaluate(section => section.getBoundingClientRect().width > 1000), true, 'nothing of the measuring is left');
    });

    it('prints a tall text area as text that goes on at the next page, with the look that the package gives it on paper', async () => {
        const letter = Array.from({length: 90}, (_, index) => 'FAKE line ' + index).join('\n');
        for (const look of ['plain', 'carlos']) {
            const data = pageData(directory('river-walk'), {record, answers: {values: {summary: ['VALUE', letter], rain: ['VALUE', 'FAKE short'], homeTown: ['VALUE', 'FAKE Moss']}, rows: {}}});
            Object.assign(data.layout, {sheet: {look}, controls: {summary: {control: 'textarea', rows: 3, autoGrow: true}, rain: {control: 'textarea', rows: 40, cols: 20}}});
            data.layout.styles = [{select: 'textarea.letter', set: {'font-size': '13px', 'border': '2px solid red', 'padding': '5px'}}, {select: 'textarea', set: {'border-width': '0'}, media: 'print', important: true}];
            const words = {kind: 'field', item: 'summary', classes: ['letter'], style: {width: '500px', 'font-family': 'Arial'}};
            data.layout.pages[0].items = [{kind: 'element', tag: 'p', items: ['FAKE address']}, {kind: 'element', tag: 'div', items: [words]},
                {kind: 'element', tag: 'div', items: ['Rain ', {kind: 'field', item: 'rain'}, ' and a word']}];
            const page = await openData(data, {assets: directory('river-walk')});
            await page.evaluate(() => dispatchEvent(new Event('beforeprint')));
            assert.equal(await page.locator('.nf-print-copy:visible').count(), 0, 'nothing of it is on the screen');
            await page.emulateMedia({media: 'print'});
            const [text, rain] = await page.locator('.nf-print-copy').evaluateAll(copies => copies.map(copy => {
                const {display, borderTopWidth, fontSize, fontFamily, paddingTop, breakInside} = getComputedStyle(copy);
                return {display, borderTopWidth, fontSize, fontFamily, paddingTop, breakInside, width: copy.offsetWidth, isWhole: copy.offsetHeight >= copy.scrollHeight, text: copy.textContent};
            }));
            const width = await field(page, 'summary').evaluate(area => {
                area.classList.remove('nf-print-long');
                const {offsetWidth} = area;
                area.classList.add('nf-print-long');
                return offsetWidth;
            });
            assert.deepEqual(text, {display: 'block', borderTopWidth: '0px', fontSize: '13px', fontFamily: 'Arial', paddingTop: '5px', breakInside: 'auto', width, isWhole: true, text: letter});
            assert.deepEqual([rain.display, rain.text], ['inline-block', 'FAKE short'], 'beside other words it stays where it is');
            assert.equal(await page.evaluate(() => document.querySelector('.nf-print-copy').getBoundingClientRect().height > 1100), true, 'longer than one page');
            const pages = (await page.pdf({format: 'Letter'})).toString('latin1').match(/\/Type\s*\/Page\b/g).length;
            assert.ok(pages >= 3);
        }
    });

    it('prints the pages with an answer that cannot be saved, after a question, and does not try to save it', async () => {
        const data = pageData(directory('river-walk'));
        data.behaviour.commands = {...data.behaviour.commands, paper: {steps: [{do: 'print', save: 'always'}]}};
        data.layout.actions = {items: [{kind: 'button', command: 'print'}, {kind: 'button', command: 'paper', label: 'Save and print'}]};
        const page = await openData(data, {assets: directory('river-walk')});
        await page.evaluate(() => { window.print = () => { dispatchEvent(new Event('beforeprint')); document.body.dataset.printed = Number(document.body.dataset.printed ?? 0) + 1; }; });
        const printed = () => page.evaluate(() => document.body.dataset.printed ?? '0');
        await fill(page, {walkDate: '31/02/2026', guide: 'FAKE guide'});
        await button(page, 'Print').click();
        await dialog(page).getByText('Date of the walk: Enter a valid date').waitFor();
        await dialog(page).getByText('You can print the form as it is').waitFor();
        await answer(page, 'Cancel');
        await eventualFocus(page, 'walkDate', 'the answer that has to be corrected');
        assert.equal(await printed(), '0');
        for (const [index, name] of ['Print', 'Save and print'].entries()) {
            await button(page, name).click();
            await answer(page, 'Print as it is');
            await eventually(async () => assert.equal(await printed(), String(index + 1)));
        }
        await page.emulateMedia({media: 'print'});
        assert.equal(await field(page, 'walkDate').inputValue(), '31/02/2026');
        assert.equal(await field(page, 'walkDate').isVisible(), true);
        assert.match(await page.locator('.nf-print-note').textContent(), /Not saved/);
        assert.equal(await page.locator('.nf-print-note').isVisible(), true);
        assert.deepEqual(backend.bodies('nativeSave'), []);
    });

    it('does not print without an answer that the package itself demands on paper', async () => {
        const data = pageData(directory('river-walk'));
        data.behaviour.checks = [...data.behaviour.checks ?? [], {id: 'guided', on: ['print'], scope: 'always', items: ['guide'], severity: 'error', valid: {answered: {item: 'guide'}}, message: {text: 'needsGuide'}}];
        data.messages.needsGuide = 'FAKE A guide is needed on paper.';
        const page = await openData(data, {assets: directory('river-walk')});
        await page.evaluate(() => { window.print = () => { document.body.dataset.printed = 'yes'; }; });
        await fill(page, {walkDate: '31/02/2026'});
        await button(page, 'Print').click();
        await page.locator('.nf-problems').getByText('FAKE A guide is needed on paper.').waitFor();
        assert.equal(await page.locator('body[data-printed]').count(), 0);
        assert.equal(await dialog(page).count(), 0);
    });

    it('offers the pages, or the saved record, when a report cannot show an answer that has to be corrected', async () => {
        const saved = {values: {wind: ['VALUE', '3'], gust: ['VALUE', '4']}, rows: {}};
        const kite = async more => {
            const page = await openData(pageData(directory('kite-club'), {...KITE, answers: saved, ...more}), {assets: directory('kite-club')});
            await page.evaluate(() => { window.print = () => { document.body.dataset.printed = 'yes'; }; });
            await fill(page, {wind: 'FAKE strong'});
            await button(page, 'PDF').click();
            await dialog(page).getByText('This report cannot show these answers before they are corrected.').waitFor();
            return page;
        };
        const names = page => dialog(page).getByRole('button').allTextContents();
        const page = await kite({record});
        assert.deepEqual(await names(page), ['Cancel', 'Print the saved record', 'Print the pages as they are']);
        await answer(page, 'Print the saved record');
        await answer(page, 'All pages');
        await dialog(page).locator('iframe').waitFor();
        const {token, record: named, set} = backend.bodies('nativeReport').at(-1);
        assert.deepEqual([token, named, set], [null, '7', {}], 'nothing of the window is sent, so the paper is the saved record and nothing else');
        const fresh = await kite({});
        assert.deepEqual(await names(fresh), ['Cancel', 'Print the pages as they are']);
        await answer(fresh, 'Print the pages as they are');
        await fresh.waitForSelector('body[data-printed]');
        assert.equal(backend.bodies('nativeReport').length, 1);
        const stopped = await kite({});
        await answer(stopped, 'Cancel');
        await eventualFocus(stopped, 'wind');
        assert.equal(await stopped.locator('body[data-printed]').count(), 0);
    });

    describe('of answers that a check of the save refuses', () => {
        const opened = async ({shows = 'saved', report = 'walk', save = 'changed', guide = 'FAKE nobody', change = () => {}, replies = [], ...more} = {}) => {
            const data = pageData(directory('river-walk'), {reports: {walk: {title: 'FAKE walk', shows, selections: []}}, ...more});
            data.behaviour.checks = [...data.behaviour.checks ?? [], {id: 'named', on: ['save'], scope: 'edited', items: ['guide'], severity: 'error', valid: {ne: [{item: 'guide'}, 'FAKE nobody']}, message: 'FAKE Who leads the walk?'}];
            data.behaviour.commands = {...data.behaviour.commands, paper: {steps: [{do: 'print', ...report && {report}, save}]}};
            data.layout.actions = {items: [{kind: 'button', command: 'paper', label: 'FAKE paper'}]};
            change(data);
            const page = await openData(data);
            await page.evaluate(() => { window.print = () => { dispatchEvent(new Event('beforeprint')); document.body.dataset.printed = 'yes'; }; });
            if (guide) await fill(page, {guide});
            backend.next('nativeSave', ...replies);
            await button(page, 'FAKE paper').click();
            return page;
        };
        const asked = async page => {
            await dialog(page).waitFor();
            return [await dialog(page).locator('p').allTextContents(), await dialog(page).getByRole('listitem').allTextContents(), await dialog(page).getByRole('button').allTextContents()];
        };
        const isPrinted = async page => await page.locator('body[data-printed]').count() === 1;
        const CANNOT = ['This report cannot show these answers before they are corrected.'];
        const CAN = ['These answers have to be corrected before the form can be saved. You can print the form as it is.'];

        for (const save of ['changed', 'always']) it('prints the pages of a new form, which say that they are not saved, when the report shows only what is saved: save ' + save, async () => {
            const page = await opened({save});
            const [words, [wrong], buttons] = await asked(page);
            assert.deepEqual([words, buttons], [CANNOT, ['Cancel', 'Print the pages as they are']]);
            assert.match(wrong, /FAKE Who leads the walk\?/);
            await answer(page, 'Print the pages as they are');
            await page.waitForSelector('body[data-printed]');
            await page.emulateMedia({media: 'print'});
            assert.equal(await field(page, 'guide').inputValue(), 'FAKE nobody');
            assert.match(await page.locator('.nf-print-note:visible').textContent(), /Not saved/);
            assert.deepEqual([backend.bodies('nativeSave'), backend.bodies('nativeReport'), await dialog(page).count()], [[], [], 0]);
        });

        it('prints the saved record on request, or goes back to the answer', async () => {
            const page = await opened({record});
            assert.deepEqual((await asked(page))[2], ['Cancel', 'Print the saved record', 'Print the pages as they are']);
            await answer(page, 'Cancel');
            await eventualFocus(page, 'guide');
            assert.equal(await isPrinted(page), false);
            await button(page, 'FAKE paper').click();
            await answer(page, 'Print the saved record');
            await dialog(page).locator('iframe').waitFor();
            assert.deepEqual(backend.bodies('nativeReport').map(body => [body.token, body.record, body.set]), [[null, '7', {}]]);
            assert.deepEqual(backend.bodies('nativeSave'), []);
        });

        it('makes the report of the answers in the window when it can show them', async () => {
            const page = await opened({shows: 'current', record});
            const [words, , buttons] = await asked(page);
            assert.deepEqual([words, buttons], [CAN, ['Cancel', 'Print the saved record', 'Print as it is']]);
            await answer(page, 'Print as it is');
            await dialog(page).locator('iframe').waitFor();
            assert.deepEqual(backend.bodies('nativeReport').map(body => [body.token, body.record, body.set]), [['token-0', null, {guide: 'FAKE nobody'}]]);
            assert.deepEqual([backend.bodies('nativeSave'), await isPrinted(page)], [[], false]);
            await answer(page, 'Close');
            assert.equal(await state(page).textContent(), 'Unsaved changes');
        });

        it('prints the pages from there when an entry beside it is no answer at all', async () => {
            const page = await opened({shows: 'current', guide: null});
            await answer(page, 'Close');
            await fill(page, {guide: 'FAKE nobody', walkDate: '31/02/2026'});
            await button(page, 'FAKE paper').click();
            const [words, wrong, buttons] = await asked(page);
            assert.deepEqual([words, wrong.length, buttons], [CANNOT, 2, ['Cancel', 'Print the pages as they are']]);
            await answer(page, 'Print the pages as they are');
            await page.waitForSelector('body[data-printed]');
        });

        // Only the server knows some of them, such as an entry in the chart that it will not make. Every further press would be refused as well.
        describe('and that only the server finds', () => {
            const WORDS = 'FAKE Weight has a date in the future.';
            const refuses = (code = 'check', ...items) => () => [422, {error: {code, message: '', items: items.map(item => ({item, message: WORDS})), confirm: []}}];
            const refused = ({items = ['guide'], code, ...more} = {}) => opened({guide: 'FAKE Ash', replies: [refuses(code, ...items), refuses(code, ...items)], ...more});

            it('offers the pages or the saved record in place of a report of what is saved', async () => {
                const page = await refused({record});
                assert.deepEqual(await asked(page), [CANNOT, [WORDS], ['Cancel', 'Print the saved record', 'Print the pages as they are']]);
                await answer(page, 'Cancel');
                await eventualFocus(page, 'guide');
                assert.deepEqual([await isPrinted(page), await field(page, 'guide').inputValue()], [false, 'FAKE Ash']);
                assert.equal(await page.locator('.nf-problems li', {hasText: WORDS}).count(), 1);
                await button(page, 'FAKE paper').click();
                await answer(page, 'Print the saved record');
                await dialog(page).locator('iframe').waitFor();
                assert.deepEqual(backend.bodies('nativeReport').map(body => [body.token, body.record, body.set]), [[null, '7', {}]]);
                await answer(page, 'Close');
                backend.next('nativeSave', refuses('check', 'guide'));
                await button(page, 'FAKE paper').click();
                await answer(page, 'Print the pages as they are');
                await page.waitForSelector('body[data-printed]');
                await page.emulateMedia({media: 'print'});
                assert.match(await page.locator('.nf-print-note:visible').textContent(), /not saved/);
                assert.deepEqual([backend.bodies('nativeSave').length, backend.bodies('nativeReport').length], [3, 1]);
            });

            it('makes the report of the answers in the window when it can show them, and nothing of it is saved', async () => {
                const page = await refused({record, shows: 'current'});
                assert.deepEqual(await asked(page), [CAN, [WORDS], ['Cancel', 'Print the saved record', 'Print as it is']]);
                await answer(page, 'Print as it is');
                await dialog(page).locator('iframe').waitFor();
                assert.deepEqual(backend.bodies('nativeReport').map(body => [body.token, body.record, body.set]), [['token-0', null, {guide: 'FAKE Ash'}]]);
                await answer(page, 'Close');
                assert.deepEqual([await state(page).textContent(), await isPrinted(page)], ['Unsaved changes', false]);
            });

            it('asks for no report of a window that the server does not know', async () => {
                const page = await refused({shows: 'current', code: 'invalid'});
                assert.deepEqual(await asked(page), [CANNOT, [WORDS], ['Cancel', 'Print the pages as they are']]);
                await answer(page, 'Print the pages as they are');
                await page.waitForSelector('body[data-printed]');
                assert.deepEqual(backend.bodies('nativeReport'), []);
            });

            it('prints the pages after a save that they were to wait for', async () => {
                const page = await refused({report: null, save: 'changed', items: ['guide', 'distance']});
                assert.deepEqual(await asked(page), [CAN, [WORDS], ['Cancel', 'Print as it is']], 'one sentence for two questions stands once');
                await answer(page, 'Print as it is');
                await page.waitForSelector('body[data-printed]');
            });

            for (const [report, shows] of [[null], ['walk', 'saved'], ['walk', 'current']]) it('prints nothing after a no to a question of the server: ' + (shows ?? 'the pages'), async () => {
                const confirm = [{id: 'FAKE', message: 'FAKE Save it all the same?'}];
                const page = await opened({report, shows, guide: 'FAKE Ash', replies: [() => [422, {error: {code: 'check', message: '', items: [], confirm}}]]});
                assert.deepEqual((await asked(page))[0], ['FAKE Save it all the same?']);
                await answer(page, 'Cancel');
                await page.waitForTimeout(300);
                assert.deepEqual([await dialog(page).count(), await isPrinted(page), backend.bodies('nativeReport'), backend.bodies('nativeSave').length], [0, false, [], 1]);
            });
        });

        it('says the same before the pages themselves are printed, and saves first as soon as nothing is wrong', async () => {
            const page = await opened({report: null, save: 'always'});
            assert.deepEqual((await asked(page)).toSpliced(1, 1), [CAN, ['Cancel', 'Print as it is']]);
            await answer(page, 'Print as it is');
            await page.waitForSelector('body[data-printed]');
            await page.evaluate(() => delete document.body.dataset.printed);
            await fill(page, {guide: 'FAKE Ash'});
            await button(page, 'FAKE paper').click();
            await page.waitForSelector('body[data-printed]');
            assert.deepEqual([backend.bodies('nativeSave').map(({set}) => set), await dialog(page).count()], [[{guide: 'FAKE Ash'}], 0]);
        });

        it('asks nothing about a record that nobody has changed, because nothing has to be saved', async () => {
            const page = await opened({record, guide: null, answers: {values: {guide: ['VALUE', 'FAKE nobody']}, rows: {}}, change: data => { data.behaviour.checks.at(-1).scope = 'always'; }});
            await dialog(page).locator('iframe').waitFor();
            assert.deepEqual(backend.bodies('nativeReport').map(body => body.record), ['7']);
        });
    });

    it('sends the answers of the window for a report of the current answers', async () => {
        const page = await openKite();
        await fill(page, {wind: '3', gust: '4'});
        await button(page, 'PDF').click();
        await answer(page, 'Print without saving');
        await dialog(page).getByText('Which pages?').waitFor();
        await answer(page, 'Calm days');
        await dialog(page).locator('iframe').waitFor();
        const [body] = backend.bodies('nativeReport');
        assert.deepEqual([body.token, body.record, body.report, body.selection, body.set.wind], ['token-0', null, 'sheet', 'calm', '3']);
        assert.equal(await dialog(page).getByRole('link', {name: 'Download'}).getAttribute('download'), 'form.pdf');
        await answer(page, 'Close');
        assert.equal(await state(page).textContent(), 'Unsaved changes');
        await fill(page, {wind: '30', gust: '31'});
        await button(page, 'PDF').click();
        await answer(page, 'Print without saving');
        await dialog(page).getByText('Which pages?').waitFor();
        assert.deepEqual(await dialog(page).getByRole('button').allTextContents(), ['Cancel', 'Front only', 'All pages'], 'a selection without its condition is not offered');
    });

    describe('of ticked pages', () => {
        const openParts = async (change = () => {}, more = {}) => {
            const data = pageData(directory('river-walk'), {reports: {walk: {title: 'FAKE walk', shows: 'saved', selections: []}}, ...more});
            const ids = data.layout.pages.map(({id}) => id);
            data.reports.walk.selections = [...ids, 'extra'].map(id => ({id, label: 'FAKE part ' + id}));
            data.behaviour.commands = {...data.behaviour.commands, parts: {readOnly: true, steps: [{do: 'print', report: 'walk', pages: 'choose', save: 'changed'}]}};
            data.layout.pages[0].items.unshift({kind: 'button', command: 'parts', label: 'FAKE parts'});
            change(data, ids);
            const page = await openData(data);
            await fill(page, {guide: 'FAKE guide'});
            await button(page, 'FAKE parts').click();
            await dialog(page).waitFor();
            return page;
        };
        const boxes = page => dialog(page).getByRole('checkbox');
        const ticked = page => boxes(page).evaluateAll(all => all.filter(({checked}) => checked).map(({value}) => value));

        it('offers every part with a box, first the page on the screen, and sends the ticked ones in the order of the report', async () => {
            let ids;
            const page = await openParts((data, all) => { ids = all; });
            assert.ok(ids.length > 1);
            assert.equal(await dialog(page).getByRole('heading').textContent(), 'FAKE walk');
            assert.equal(await dialog(page).getByRole('group', {name: 'Which pages?'}).count(), 1);
            assert.equal(await boxes(page).count(), ids.length + 1);
            assert.deepEqual(await ticked(page), [ids[0]]);
            const extra = dialog(page).getByRole('checkbox', {name: 'FAKE part extra', exact: true});
            const print = dialog(page).getByRole('button', {name: 'Print', exact: true});
            await page.keyboard.press('Space');
            assert.deepEqual(await ticked(page), [ids[0]], 'the question has the focus');
            // The two buttons for all of them and for none stand before the boxes.
            for (const key of ['Tab', 'Tab', 'Tab', 'Space']) await page.keyboard.press(key);
            assert.deepEqual(await ticked(page), [], 'the first box has the focus');
            assert.equal(await print.isDisabled(), true);
            assert.equal(await dialog(page).getByRole('status').textContent(), 'Tick what is to be printed.');
            await page.keyboard.press('Enter');
            assert.equal(await dialog(page).count(), 1);
            await extra.check();
            await boxes(page).first().check();
            assert.equal(await dialog(page).getByRole('status').textContent(), '');
            await print.click();
            await dialog(page).locator('iframe').waitFor();
            assert.deepEqual(backend.bodies('nativeReport').map(({selection, record}) => [selection, record]), [[ids[0] + ',extra', '501']]);
            await answer(page, 'Close');
        });

        it('has one button for all parts and one for none when there are more than three', async () => {
            const choices = count => async () => openParts((data, ids) => { data.reports.walk.selections = [ids[0], ...'bcde'.slice(0, count - 1)].map(id => ({id, label: 'FAKE part ' + id})); });
            const all = page => dialog(page).getByRole('button', {name: 'Select all', exact: true});
            assert.equal(await all(await choices(3)()).count(), 0);
            const page = await choices(5)();
            const print = dialog(page).getByRole('button', {name: 'Print', exact: true});
            assert.equal((await ticked(page)).length, 1);
            await dialog(page).getByRole('button', {name: 'None', exact: true}).click();
            assert.deepEqual([await ticked(page), await print.isDisabled()], [[], true]);
            await all(page).click();
            assert.deepEqual([(await ticked(page)).length, await print.isDisabled()], [5, false]);
            await print.click();
            await dialog(page).locator('iframe').waitFor();
            assert.match(backend.bodies('nativeReport').at(-1).selection, /^[^,]+,b,c,d,e$/);
            await answer(page, 'Close');
        });

        it('ticks all when none of them is the page on the screen, and sends their names', async () => {
            let all;
            const page = await openParts((data, ids) => { all = ids; data.layout.navigation = {...data.layout.navigation, show: 'all'}; });
            all = [...all, 'extra'];
            assert.deepEqual(await ticked(page), all);
            await page.keyboard.press('Enter');
            assert.equal(await boxes(page).count(), all.length, 'nothing is printed before somebody has looked');
            for (const key of ['Tab', 'Tab', 'Tab', 'Enter']) await page.keyboard.press(key);
            await dialog(page).locator('iframe').waitFor();
            assert.equal(backend.bodies('nativeReport')[0].selection, all.join());
            await answer(page, 'Close');
        });

        it('saves nothing for somebody who cancels, and says which part nobody can decide about', async () => {
            const page = await openParts(data => {
                data.behaviour.operations = {...data.behaviour.operations, late: {load: 'open', input: {}}};
                data.results.late = {state: 'failed', rows: [], message: null};
                const [first, second] = data.reports.walk.selections;
                first.when = {eq: [1, 2]};
                second.when = {answered: {result: 'late', field: 'value'}};
            });
            assert.doesNotMatch(await dialog(page).textContent(), new RegExp('part ' + 'page-1'));
            assert.match(await dialog(page).textContent(), /FAKE part \S+: Chart information that this step needs is not available/);
            await page.keyboard.press('Escape');
            await eventually(async () => assert.equal(await dialog(page).count(), 0));
            assert.deepEqual([...backend.bodies('nativeSave'), ...backend.bodies('nativeReport')], []);
        });
    });

    it('names either the open editor or the saved record for a report, never both', async () => {
        const saved = {values: {wind: ['VALUE', '3'], gust: ['VALUE', '4']}, rows: {}};
        const report = async (page, isChanged) => {
            await button(page, 'PDF').click();
            if (isChanged) await answer(page, 'Print without saving');
            await answer(page, 'Calm days');
            await dialog(page).locator('iframe').waitFor();
            const {token, record: named, set} = backend.bodies('nativeReport').at(-1);
            await answer(page, 'Close');
            return [token, named, set];
        };
        const kite = more => openData(pageData(directory('kite-club'), {...KITE, record, answers: saved, ...more}), {assets: directory('kite-club')});
        const page = await kite({});
        assert.deepEqual(await report(page), [null, '7', {}]);
        await fill(page, {wind: '2'});
        const changed = await report(page, true);
        assert.deepEqual([changed[0], changed[1], changed[2].wind], ['token-0', null, '2']);
        assert.deepEqual(await report(await kite({initial: {remark: ['VALUE', 'FAKE suggested']}, waiting: {remark: ''}})), ['token-0', null, {}], 'the paper shows what the window shows');
    });

    it('makes no record by printing a new form in which nothing was entered', async () => {
        const data = pageData(directory('kite-club'), {...KITE, initial: {wind: ['VALUE', '3'], gust: ['VALUE', '4']}});
        data.behaviour.commands.report.steps = [{do: 'print', report: 'sheet', selection: 'calm', save: 'changed'}];
        data.layout.actions.items.push({kind: 'button', command: 'savedReport', label: 'Kept'});
        const page = await openData(data, {assets: directory('kite-club')});
        await button(page, 'PDF').click();
        await dialog(page).locator('iframe').waitFor();
        await answer(page, 'Close');
        await button(page, 'Kept').click();
        await dialog(page).getByText('Save the form before you print this report.').waitFor();
        assert.deepEqual(backend.bodies('nativeSave'), []);
        assert.equal(backend.bodies('nativeReport').length, 1);
    });

    it('saves a new form in which nothing was entered when its report asks for that, once, also after a lost answer', async () => {
        const data = pageData(directory('kite-club'), {...KITE, initial: {wind: ['VALUE', '3'], gust: ['VALUE', '4']}});
        data.behaviour.commands.report.steps = [{do: 'print', report: 'kept', save: 'always'}];
        const page = await openData(data, {assets: directory('kite-club')});
        const wouldAsk = () => page.evaluate(() => !dispatchEvent(new Event('beforeunload', {cancelable: true})));
        assert.equal(await wouldAsk(), false, 'nothing is lost with it');
        backend.next('nativeSave', lost, lost);
        await button(page, 'PDF').click();
        await notice(page, 'did not confirm').waitFor();
        assert.deepEqual([await wouldAsk(), backend.bodies('nativeReport').length], [true, 0]);
        await button(page, 'PDF').click();
        await dialog(page).locator('iframe').waitFor();
        const [first, ...repeats] = backend.bodies('nativeSave');
        assert.deepEqual(repeats, [first, first]);
        assert.deepEqual(first.set, {}, 'the server has these answers itself, and nobody has entered them');
        assert.deepEqual(backend.bodies('nativeReport').map(({record: id}) => id), ['501']);
        assert.equal([...backend.forms.values()].at(-1).revision, 1);
        await answer(page, 'Close');
        assert.equal(await wouldAsk(), false);
    });

    it('makes one report for two presses in the same moment', async () => {
        const data = pageData(directory('kite-club'), KITE);
        data.behaviour.commands.report.steps = [{do: 'print', report: 'sheet', selection: 'calm', save: 'never'}];
        const page = await openData(data, {assets: directory('kite-club')});
        await button(page, 'PDF').evaluate(pressed => { pressed.click(); pressed.click(); });
        await dialog(page).locator('iframe').waitFor();
        await answer(page, 'Close');
        await page.waitForTimeout(300);
        assert.deepEqual([await dialog(page).count(), backend.bodies('nativeReport').length], [0, 1]);
        await button(page, 'PDF').click();
        await dialog(page).locator('iframe').waitFor();
        assert.equal(backend.bodies('nativeReport').length, 2, 'afterwards the button makes another one');
    });

    it('does not show a report that is not whole', async () => {
        const data = pageData(directory('kite-club'), KITE);
        data.behaviour.commands.report.steps = [{do: 'print', report: 'sheet', selection: 'calm', save: 'never'}];
        const page = await openData(data, {assets: directory('kite-club')});
        for (const text of ['%PDF-1.7\nFAKE first page', 'FAKE no document\n%%EOF', '']) {
            backend.next('nativeReport', () => [200, Buffer.from(text)]);
            await button(page, 'PDF').click();
            await notice(page, 'The report could not be prepared.').waitFor();
            assert.equal(await page.locator('iframe').count(), 0);
            await notice(page, 'The report could not be prepared.').getByRole('button').click();
        }
        await button(page, 'PDF').click();
        await dialog(page).locator('iframe').waitFor();
    });

    it('says with the button of a question whether the answer is only printed or also saved', async () => {
        const data = pageData(directory('kite-club'), KITE);
        data.layout.actions.items.push({kind: 'button', command: 'savedReport', label: 'Kept'});
        const page = await openData(data, {assets: directory('kite-club')});
        await fill(page, {wind: '3', gust: '2'});
        const offered = async (name, wanted) => {
            await button(page, name).click();
            if (wanted) await answer(page, wanted);
            await dialog(page).getByText('The gust is lower than the wind.').waitFor();
            const labels = await dialog(page).getByRole('button').allTextContents();
            await answer(page, 'Cancel');
            return labels;
        };
        assert.deepEqual(await offered('PDF', 'Print without saving'), ['Cancel', 'Print anyway']);
        assert.deepEqual(await offered('PDF', 'Save and print'), ['Cancel', 'Save anyway']);
        assert.deepEqual(await offered('Kept'), ['Cancel', 'Save anyway']);
        assert.deepEqual(await offered('Save'), ['Cancel', 'Save anyway']);
        // A draft may be kept meanwhile, on a slow machine even in this test.
        assert.deepEqual([...backend.bodies('nativeSave'), ...backend.bodies('nativeReport')], []);
    });

    it('saves before a report of the record, and prints nothing that is not saved', async () => {
        const data = pageData(directory('kite-club'), KITE);
        data.layout.actions.items.push({kind: 'button', command: 'savedReport', label: 'Kept'});
        const page = await openData(data, {assets: directory('kite-club')});
        await fill(page, {wind: '3', gust: '2'});
        await button(page, 'Kept').click();
        await dialog(page).getByText('The gust is lower than the wind.').waitFor();
        await answer(page, 'Save anyway');
        await dialog(page).locator('iframe').waitFor();
        const [body] = backend.bodies('nativeReport');
        assert.deepEqual([body.token, body.record, body.report, body.set], [null, '501', 'kept', {}]);
        await answer(page, 'Close');
        backend.next('nativeReport', () => [422, {error: {code: 'report', message: 'It does not fit.', items: [{item: 'wind', message: 'Wind'}], confirm: []}}]);
        await button(page, 'Kept').click();
        await answer(page, 'Print anyway');
        const refusal = notice(page, 'It does not fit.');
        await refusal.waitFor();
        assert.deepEqual(await refusal.locator('li').allTextContents(), ['Wind']);
    });

    for (const [name, words, ...replies] of [['was not confirmed', 'did not confirm', lost, lost], ['met a newer record', 'This record was changed in another window', () => [409, {error: {code: 'stale', message: 'FAKE stale'}}]],
        ['was refused', 'FAKE refused', () => [422, {error: {code: 'check', message: 'FAKE refused', items: []}}]], ['belongs to a session that has ended', 'You have been signed out', () => [401, {}]]])
        it(`prints nothing when the save before the report ${name}, and afterwards what was saved`, async () => {
            const data = pageData(directory('kite-club'), KITE);
            data.layout.actions.items.push({kind: 'button', command: 'savedReport', label: 'Kept'});
            const page = await openData(data, {assets: directory('kite-club')});
            await fill(page, {line1: 'FAKE'});
            backend.next('nativeSave', ...replies);
            await button(page, 'Kept').click();
            await waitForState(page, name === 'was refused' ? 'Unsaved answers kept privately' : 'Unsaved changes');
            await eventually(async () => assert.match(await page.locator('#native-form').textContent(), new RegExp(words)));
            await page.waitForTimeout(300);
            assert.deepEqual([backend.bodies('nativeReport'), await page.locator('iframe').count()], [[], 0]);
            // Only what the server found wrong in the answers leaves something to choose.
            assert.equal(await dialog(page).count(), name === 'was refused' ? 1 : 0);
            if (name === 'was refused') await answer(page, 'Cancel');
            const asked = page.waitForEvent('dialog');
            await page.close({runBeforeUnload: true});
            await (await asked).dismiss();
            await button(page, 'Kept').click();
            await dialog(page).locator('iframe').waitFor();
            assert.deepEqual(backend.bodies('nativeReport').map(({record, report, set}) => [record, report, set]), [['501', 'kept', {}]]);
            assert.equal([...backend.forms.values()].at(-1).revision, 1);
        });
});

describe('the chart around the form', () => {
    it('lets the clinician choose which changed details to take over', async () => {
        const chartRefresh = [{item: 'homeTown', label: 'Town', stored: 'FAKE Old', chart: 'FAKE New', answer: ['VALUE', 'FAKE New']}, {item: 'guide', label: 'Guide', stored: 'FAKE A', chart: '', answer: ['NULL', null]},
            {item: 'walkTown', label: 'Same', stored: 'x', chart: 'x', answer: ['VALUE', 'x']}];
        const page = await openWalk({chartRefresh, record: {id: '7', isNew: false}, answers: {values: {homeTown: ['VALUE', 'FAKE Old'], guide: ['VALUE', 'FAKE A'], walkTown: ['VALUE', 'x']}, rows: {}}});
        await page.locator('.nf-notice', {hasText: 'differ from this record'}).getByRole('button', {name: 'Review'}).click();
        assert.equal(await dialog(page).locator('tbody tr').count(), 2);
        assert.match(await dialog(page).locator('tbody tr').first().textContent(), /TownFAKE OldFAKE New/);
        await dialog(page).getByRole('checkbox', {name: /Town/}).check();
        await answer(page, 'Use the selected details');
        await eventualValue(page, 'homeTown', 'FAKE New');
        assert.equal(await field(page, 'guide').inputValue(), 'FAKE A');
        await button(page, 'Save').click();
        await saved(page);
        const [{set, refresh}] = backend.bodies('nativeSave');
        assert.deepEqual([set, refresh], [{}, ['homeTown']]);
    });

    it('takes over the code of a changed detail and shows its words', async () => {
        const change = (item, stored, chart, code) => ({item, label: 'FAKE ' + item, stored, chart, answer: ['VALUE', code]});
        const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false}, answers: {values: {path: ['VALUE', 'G'], wet: ['VALUE', 'false'], walkDate: ['VALUE', '2026-01-02'], weather: ['VALUE', '1'], sealed: ['VALUE', 'true']}, rows: {}},
            chartRefresh: [change('path', 'Gravel', 'FAKE boards', 'B'), change('wet', 'No', 'Yes', 'true'), change('walkDate', '2026-01-02', '2026-06-03', '2026-06-03'), change('weather', 'Sun', 'Sun', '1'), change('sealed', 'Yes', 'Yes', 'true')]});
        data.questions.path.options = [{code: 'G', display: 'Gravel'}, {code: 'B', display: 'FAKE boards'}];
        const page = await openData(data);
        await page.locator('.nf-notice', {hasText: 'differ from this record'}).getByRole('button', {name: 'Review'}).click();
        assert.deepEqual(await dialog(page).locator('tbody tr').evaluateAll(rows => rows.map(row => [...row.cells].slice(2).map(cell => cell.textContent))),
            [['Gravel', 'FAKE boards'], ['No', 'Yes'], ['02/01/2026', '03/06/2026']], 'an answer that is the same is not a change');
        for (const box of await dialog(page).getByRole('checkbox').all()) await box.check();
        await answer(page, 'Use the selected details');
        await eventualValue(page, 'path', 'B');
        assert.equal(await page.locator('#native-form [aria-invalid]').count(), 0);
        await fill(page, {rain: 'FAKE everywhere'});
        await button(page, 'Save').click();
        await saved(page);
        const [{set, refresh}] = backend.bodies('nativeSave');
        assert.deepEqual([set, refresh], [{rain: 'FAKE everywhere'}, ['path', 'wet', 'walkDate']], 'the server takes the chart values itself');
        await button(page, 'Save').click();
        await waitForState(page, 'no changes');
    });

    describe('a chart value that was taken over', () => {
        const chartRefresh = [{item: 'homeTown', label: 'Town', stored: 'FAKE Old', chart: 'FAKE New', answer: ['VALUE', 'FAKE New']},
            {item: 'guide', label: 'Guide', stored: 'FAKE A', chart: '', answer: ['NULL', null]}];
        const take = async page => {
            await page.locator('.nf-notice', {hasText: 'differ from this record'}).getByRole('button', {name: 'Review'}).click();
            for (const box of await dialog(page).getByRole('checkbox').all()) await box.check();
            await answer(page, 'Use the selected details');
            await eventualValue(page, 'homeTown', 'FAKE New');
        };
        const opened = (autosave, isReadOnly = true) => {
            const data = pageData(directory('river-walk'), {record: {id: '7', isNew: false}, answers: {values: {homeTown: ['VALUE', 'FAKE Old'], guide: ['VALUE', 'FAKE A']}, rows: {}}, chartRefresh});
            for (const item of ['homeTown', 'guide']) data.questions[item].readOnly = isReadOnly;
            data.behaviour.lifecycle.autosave = autosave;
            return data;
        };

        it('is saved in a question that nobody can answer, also when it takes the answer away', async () => {
            const page = await openData(opened({mode: 'off'}), {assets: directory('river-walk')});
            await take(page);
            assert.equal(await field(page, 'guide').inputValue(), '');
            await button(page, 'Save').click();
            await saved(page);
            await fill(page, {startTime: '08:30'});
            await button(page, 'Save').click();
            await eventually(async () => assert.equal(backend.bodies('nativeSave').length, 2));
            await saved(page);
            assert.deepEqual(backend.bodies('nativeSave').map(({set, refresh}) => [set, refresh]), [[{}, ['homeTown', 'guide']], [{startTime: '08:30'}, []]]);
            await page.reload();
            await page.waitForSelector('#native-form[data-state]');
            assert.deepEqual([await field(page, 'homeTown').inputValue(), await field(page, 'guide').inputValue()], ['FAKE New', '']);
        });

        it('is sent again after a save that was refused and after one that was lost, until one is confirmed', async () => {
            const page = await openData(opened({mode: 'off'}), {assets: directory('river-walk')});
            await take(page);
            backend.next('nativeSave', () => [422, {error: {code: 'check', message: 'FAKE refused', items: []}}], lost, lost);
            await button(page, 'Save').click();
            await page.getByText('FAKE refused').first().waitFor();
            await button(page, 'Save').click();
            await notice(page, 'did not confirm').waitFor();
            await notice(page, 'did not confirm').getByRole('button', {name: 'Try again'}).click();
            await saved(page);
            assert.deepEqual(backend.bodies('nativeSave').map(({set, refresh}) => [set, refresh]), Array(4).fill([{}, ['homeTown', 'guide']]));
            await fill(page, {startTime: '08:30'});
            await button(page, 'Save').click();
            await eventually(() => assert.equal(backend.bodies('nativeSave').length, 5));
            assert.deepEqual(backend.bodies('nativeSave')[4].refresh, []);
        });

        for (const [name, end] of [['took over the others', 'Use the selected details'], ['wanted none of them', 'Cancel']])
            it(`does not take away the word about a value that has no room here, also when the clinician ${name}`, async () => {
                const data = opened({mode: 'off'});
                data.notices = [{severity: 'warning', text: 'FAKE The telephone number has no room here.'}];
                const page = await openData(data, {assets: directory('river-walk')});
                await page.locator('.nf-notice', {hasText: 'differ from this record'}).getByRole('button', {name: 'Review'}).click();
                for (const box of await dialog(page).getByRole('checkbox').all()) await box.check();
                await answer(page, end);
                await eventualValue(page, 'homeTown', end === 'Cancel' ? 'FAKE Old' : 'FAKE New');
                assert.equal(await notice(page, 'FAKE The telephone number has no room here.').isVisible(), true);
            });

        it('is saved by the timer as well, but is no part of a draft, which offers it again', async () => {
            const timed = await openData(opened({mode: 'revision', seconds: 1}), {assets: directory('river-walk')});
            await take(timed);
            await saved(timed);
            const [{timed: isTimed, set, refresh}] = backend.bodies('nativeSave');
            assert.deepEqual([isTimed, set, refresh], [true, {}, ['homeTown', 'guide']]);
            await timed.close();
            const page = await openData(opened({mode: 'draft', seconds: 1}), {assets: directory('river-walk')});
            await take(page);
            await page.waitForTimeout(1500);
            assert.deepEqual(backend.bodies('nativeDraft'), [], 'an empty draft would remove an earlier one');
            await fill(page, {startTime: '08:30'});
            await waitForState(page, 'kept privately');
            assert.deepEqual(backend.bodies('nativeDraft').map(body => body.set), [{startTime: '08:30'}]);
        });

        it('gives way to what is typed after it, also to the old answer', async () => {
            const page = await openData(opened({mode: 'off'}, false), {assets: directory('river-walk')});
            await take(page);
            await fill(page, {guide: 'FAKE typed'});
            await page.getByRole('tab', {name: 'Notes'}).click();
            await fill(page, {homeTown: 'FAKE Old'});
            await button(page, 'Save').click();
            await saved(page);
            const [{set, refresh}] = backend.bodies('nativeSave');
            assert.deepEqual([set, refresh], [{guide: 'FAKE typed'}, []]);
        });

        it('is on a report of the current answers', async () => {
            const data = opened({mode: 'off'});
            data.reports = {now: {title: 'Now', shows: 'current', selections: []}};
            data.layout.pages[0].items.push({kind: 'button', command: 'printNow', label: 'Print now'});
            data.behaviour.commands = {...data.behaviour.commands, printNow: {steps: [{do: 'print', report: 'now', save: 'never'}]}};
            const page = await openData(data, {assets: directory('river-walk')});
            await take(page);
            await button(page, 'Print now').click();
            await answer(page, 'Print without saving');
            await dialog(page).locator('iframe').waitFor();
            const [{token, set, refresh}] = backend.bodies('nativeReport');
            assert.deepEqual([token, set, refresh], ['token-0', {}, ['homeTown', 'guide']]);
        });
    });

    it('lists recorded values that have no question, and the notices of the server', async () => {
        const page = await openWalk({record: {id: '7', isNew: false}, undisplayed: [{label: 'old_code', text: 'FAKE 17', group: 'answers'}], notices: [{severity: 'warning', text: 'FAKE warning', url: null}]});
        await page.locator('.nf-notice', {hasText: 'old_code: FAKE 17'}).waitFor();
        await page.locator('.nf-notice.alert-warning', {hasText: 'FAKE warning'}).waitFor();
    });

    it('lists what is recorded and has no visible control, with the mere details folded and last, and on paper without them', async () => {
        const data = pageData(directory('kite-club'), {...KITE, record: {id: '7', isNew: false}, answers: {values: {legacy: ['VALUE', 'FAKE 1']}, rows: {}},
            undisplayed: [{label: 'FAKE clinic', text: 'FAKE Hill', group: 'details'}, {label: 'FAKE finding', text: 'yes', group: 'answers'}, {label: 'FAKE rest', text: 'x', group: 'answers'}]});
        const page = await openData(data, {assets: directory('kite-club')});
        const notice = page.locator('[data-notice=undisplayed]');
        assert.deepEqual(await notice.locator('.nf-notice-text > ul > li').allTextContents(), ['Old number: FAKE 1', 'FAKE finding: yes', 'FAKE rest: x']);
        assert.equal(await notice.locator('details').evaluate(details => details.open), false);
        assert.deepEqual(await notice.locator('details li').allTextContents(), ['FAKE clinic: FAKE Hill']);
        assert.match(await notice.locator('summary').textContent(), /: 1$/);
        await page.evaluate(() => dispatchEvent(new Event('beforeprint')));
        await page.emulateMedia({media: 'print'});
        assert.deepEqual(await page.locator('.nf-print-list').evaluateAll(all => all.map(list => [...list.querySelectorAll('li')].map(line => line.textContent))),
            [['Old number: FAKE 1', 'FAKE finding: yes', 'FAKE rest: x']]);
        data.layout.controls.legacy.group = 'details';
        data.undisplayed = [];
        const only = await openData(data, {assets: directory('kite-club')});
        assert.deepEqual(await only.locator('[data-notice=undisplayed] details li').allTextContents(), ['Old number: FAKE 1']);
        assert.equal(await only.locator('[data-notice=undisplayed] p').count(), 0);
        data.layout.controls.legacy = {control: 'hidden', default: 'FAKE 1'};
        const untouched = await openData(data, {assets: directory('kite-club')});
        await untouched.evaluate(() => dispatchEvent(new Event('beforeprint')));
        assert.deepEqual([await untouched.locator('[data-notice=undisplayed]').count(), await untouched.locator('.nf-print-list').count()], [0, 0], 'the package says that this answer means nothing');
        const other = await openData({...data, answers: {values: {legacy: ['VALUE', 'FAKE 3']}, rows: {}}}, {assets: directory('kite-club')});
        assert.deepEqual(await other.locator('[data-notice=undisplayed] li').allTextContents(), ['Old number: FAKE 3']);
        const fresh = await openData({...data, record: {...data.record, id: null, isNew: true}, answers: {values: {}, rows: {}}, initial: {legacy: ['VALUE', 'FAKE 2']}}, {assets: directory('kite-club')});
        assert.equal(await fresh.locator('[data-notice=undisplayed]').count(), 0, 'nothing is recorded yet');
    });

    it('does not list an answer again that a value of the package shows, neither on the screen nor on paper', async () => {
        const shows = {kind: 'value', value: {item: 'legacy'}};
        const make = change => {
            const data = pageData(directory('kite-club'), {...KITE, record: {id: '7', isNew: false}, answers: {values: {legacy: ['VALUE', 'FAKE 1']}, rows: {}}});
            change(data);
            return openData(data, {assets: directory('kite-club')});
        };
        const onPage = node => data => data.layout.pages[0].items.push(node);
        const inBar = data => { data.layout.actions = {items: ['Old number: ', shows]}; };
        const paragraph = more => ({kind: 'element', tag: 'p', items: ['Old number: ', shows], ...more});
        const listed = 'Old number: FAKE 1';
        for (const [name, change, onScreen, onPaper] of [
            ['a value on the page', onPage(paragraph()), [], []],
            ['a value with a fallback', onPage({...shows, value: {first: [{item: 'legacy'}, 'none']}, classes: ['x']}), [], []],
            ['a value in the bar with the buttons', inBar, [], [listed]],
            ['a value that paper leaves out', data => { onPage(paragraph({classes: ['away']}))(data); data.layout.styles = [{select: '.away', media: 'print', set: {display: 'none'}}]; }, [], [listed]],
            ['a value that is not shown', onPage(paragraph({when: false})), [listed], [listed]],
            ['a value that shows something else', onPage({kind: 'value', value: {concat: [{item: 'legacy'}, ' and more']}}), [listed], [listed]],
            ['no value', () => {}, [listed], [listed]]
        ]) {
            const page = await make(change);
            assert.deepEqual(await page.locator('[data-notice=undisplayed] li').allTextContents(), onScreen, name);
            await page.evaluate(() => dispatchEvent(new Event('beforeprint')));
            assert.deepEqual(await page.locator('.nf-print-list li').allTextContents(), onPaper, name + ', on paper');
            await page.close();
        }
    });

    it('offers the text for the note, and leaves it readable when the note cannot take it', async () => {
        const data = pageData(directory('river-walk'));
        data.behaviour.lifecycle.encounterText = {text: 'noteText', with: {km: {item: 'distance'}}};
        data.messages.noteText = 'FAKE walk of {km} km';
        const page = await openData(data);
        await page.evaluate(() => { window.close = () => { document.body.dataset.closed = 'yes'; }; });
        await completeWalk(page);
        await button(page, 'Save and exit').click();
        await answer(page, 'OK');
        await eventually(async () => assert.equal(await page.locator('#encounterFormReference').inputValue(), 'FAKE walk of 10 km'));
        assert.equal(await page.locator('#encounterFormRecovery').isVisible(), true);
        assert.equal(await page.locator('body[data-closed]').count(), 0);
    });
});

describe('access for everybody', () => {
    it('can be left with the keyboard from every control, in the order of the page', async () => {
        const page = await openWalk();
        await field(page, 'walkDate').focus();
        const seen = [];
        for (let index = 0; index < 60 && seen.at(-1) !== 'Exit'; index++) {
            await page.keyboard.press('Tab');
            seen.push(await page.evaluate(() => document.activeElement.dataset.item ?? document.activeElement.textContent.trim()));
        }
        const wanted = ['guide', 'distance', 'hours', 'wet', 'bootsNone', 'path', 'startTime', 'marked', 'markedAgain', 'Save', 'Save and exit', 'Print', 'Exit'];
        assert.deepEqual(seen.filter(name => wanted.includes(name)).filter((name, index, all) => all[index - 1] !== name), wanted);
    });

    it('stays usable at twice the size', async () => {
        const page = await openData(pageData(directory('river-walk')), {viewport: {width: 600, height: 450}});
        for (const tab of ['Walk', 'Birds', 'Notes']) {
            await page.getByRole('tab', {name: tab}).click();
            assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1), tab + ' does not need sideways scrolling');
        }
    });

    it('shows where the focus is, and gives a dialog the focus and back', async () => {
        const page = await openKite();
        await page.keyboard.press('Tab');
        assert.equal(await page.evaluate(() => getComputedStyle(document.activeElement).outlineStyle), 'solid');
        await fill(page, {line1: 'x'});
        const wipe = button(page, 'Wipe lines');
        await wipe.focus();
        await page.keyboard.press('Enter');
        await dialog(page).waitFor();
        for (let index = 0; index < 6; index++) {
            await page.keyboard.press('Tab');
            assert.equal(await page.evaluate(() => document.activeElement === document.body || document.activeElement.closest('dialog') !== null), true, 'the page behind cannot be reached');
        }
        await page.keyboard.press('Escape');
        await eventually(async () => assert.equal(await focused(page), 'Wipe lines'));
    });

    it('uses no inline script or style', async () => {
        const page = await openKite();
        const html = await page.content();
        assert.doesNotMatch(html.slice(0, html.indexOf('native-form-data')).replace(/style="[^"]*"/g, ''), /\son[a-z]+=|javascript:|<style/i);
    });
});

describe('remediation regressions', () => {
    it('treats a repeated HTML 403 after CSRF refresh as a refusal without signing the session out', async () => {
        const page = await openWalk();
        await completeWalk(page);
        await fill(page, {guide: 'FAKE blocked'});
        backend.next('nativeSave', () => [403, '<h1>Blocked by WAF</h1>'], () => [403, '<h1>Blocked by WAF</h1>']);
        await button(page, 'Save').click();
        await page.locator('.nf-notice', {hasText: 'not allowed to save'}).waitFor();
        assert.equal(await page.locator('.nf-notice', {hasText: 'signed out'}).count(), 0);
        assert.equal(await page.locator('.nf-sheet').evaluate(node => node.inert), false);
        assert.equal(backend.bodies('nativeSave').length, 2);
        await fill(page, {guide: 'FAKE plain'});
        await button(page, 'Save').click();
        await saved(page);
        assert.equal(backend.bodies('nativeSave').length, 3);
    });

    it('updates a repeating-group plot and each list live when a cell inside a row is edited', async () => {
        const data = pageData(directory('river-walk'));
        data.plots.birdPlot = {
            title: 'Birds plot',
            x: {min: 0, max: 100, from: 40, to: 340, label: 'Count'},
            y: {min: 0, max: 100, from: 240, to: 40, label: 'Pairs'},
            series: [{
                label: 'Sightings',
                points: {
                    from: {rows: 'birds'},
                    x: {var: 'row', field: 'birdCount'},
                    y: {var: 'row', field: 'birdPairs'},
                    label: {value: {var: 'row', field: 'birdName'}}
                }
            }]
        };
        data.layout.pages[1].items.push(
            {
                kind: 'element', tag: 'ul', classes: ['bird-summary'],
                items: [{
                    kind: 'each', from: {rows: 'birds'}, as: 'one',
                    items: [{kind: 'element', tag: 'li', items: [{kind: 'value', value: {var: 'one', field: 'birdName'}}, ': ', {kind: 'value', value: {var: 'one', field: 'birdCount'}}]}],
                    empty: [{kind: 'element', tag: 'li', items: ['No birds yet']}]
                }]
            },
            {kind: 'plot', plot: 'birdPlot', style: {width: '320px'}}
        );
        const page = await openData(data, {assets: directory('river-walk')});
        await page.getByRole('tab', {name: 'Birds'}).click();
        assert.deepEqual(await page.locator('.pk-bird-summary li').allTextContents(), ['No birds yet']);
        await button(page, 'Add row').click();
        await fill(page, {birdName: 'FAKE robin', birdCount: '12'});
        await eventually(async () => assert.deepEqual(await page.locator('.pk-bird-summary li').allTextContents(), ['FAKE robin: 12']));
        await eventually(async () => assert.equal(await page.locator('.nf-plot-point').count(), 1));
        assert.match(await page.locator('.nf-plot').textContent(), /FAKE robin/);
        await fill(page, {birdName: 'FAKE heron', birdCount: '20'});
        await eventually(async () => assert.deepEqual(await page.locator('.pk-bird-summary li').allTextContents(), ['FAKE heron: 20']));
        await eventually(async () => assert.match(await page.locator('.nf-plot').textContent(), /FAKE heron.*20/));
    });

    it('preserves encounterFormRecovery and keeps notices interactive when closing a read-only completed form', async () => {
        const data = pageData(directory('river-walk'));
        data.behaviour.lifecycle.encounterText = {text: 'noteText', with: {km: {item: 'distance'}}};
        data.behaviour.lifecycle.submissions = {saveExit: {complete: true, then: 'exit', readOnlyAfter: true}};
        data.messages.noteText = 'FAKE walk of {km} km';
        const page = await openData(data, {assets: directory('river-walk')});
        await page.evaluate(() => {
            window.__sameDocument = true;
            window.close = () => { document.body.dataset.closed = 'yes'; };
        });
        await completeWalk(page);
        await button(page, 'Save and exit').click();
        await answer(page, 'OK');
        await page.locator('#encounterFormRecovery').waitFor();
        await page.waitForTimeout(300);
        assert.equal(await page.evaluate(() => window.__sameDocument), true);
        assert.equal(await page.locator('body[data-closed]').count(), 0);
        assert.equal(await page.locator('#encounterFormReference').inputValue(), 'FAKE walk of 10 km');
        assert.equal(await page.locator('.nf-sheet').evaluate(node => node.inert), true);
        await page.locator('#encounterFormReference').focus();
        assert.equal(await page.evaluate(() => document.activeElement?.id), 'encounterFormReference');
    });

    it('does not double-send a draft when overlapping visibilitychange events fire', async () => {
        const page = await openWalk();
        await fill(page, {guide: 'FAKE overlapping draft'});
        let release;
        const entered = new Promise(resolve => {
            backend.next('nativeDraft', async carryOut => {
                resolve();
                await new Promise(done => { release = done; });
                return carryOut();
            });
        });
        await page.evaluate(() => {
            Object.defineProperty(document, 'visibilityState', {value: 'hidden', configurable: true});
            document.dispatchEvent(new Event('visibilitychange'));
            document.dispatchEvent(new Event('visibilitychange'));
        });
        await entered;
        await page.waitForTimeout(100);
        assert.equal(backend.bodies('nativeDraft').length, 1);
        release();
        await waitForState(page, 'kept privately');
        assert.equal(backend.bodies('nativeDraft').length, 1);
    });

    it('keeps model.page in sync when switching between single pages and combined all-pages view', async () => {
        const page = await openWalk();
        await completeWalk(page);
        await button(page, 'Save').click();
        await saved(page);
        assert.equal(backend.bodies('nativeSave').at(-1).page, 'walk');

        await page.getByRole('tab', {name: 'Notes'}).click();
        await fill(page, {homeTown: 'FAKE town'});
        await button(page, 'Save').click();
        await saved(page);
        assert.equal(backend.bodies('nativeSave').at(-1).page, 'notes');

        await page.getByRole('tab', {name: 'All'}).click();
        await fill(page, {summary: 'FAKE combined'});
        await button(page, 'Save').click();
        await saved(page);
        assert.equal(backend.bodies('nativeSave').at(-1).page, null);

        await page.getByRole('tab', {name: 'Birds'}).click();
        await button(page, 'Add row').click();
        await fill(page, {birdName: 'FAKE wren'});
        await button(page, 'Save').click();
        await saved(page);
        assert.equal(backend.bodies('nativeSave').at(-1).page, 'birds');
    });
});

describe('completed calendar ages', () => {
    const units = ['days', 'weeks', 'months', 'years'];
    // Birth, clinic day, completed days/weeks/months/years, default unit in the 2020 edition.
    const cases = [
        ['2026-01-31', '2026-01-31', [0, 0, 0, 0], 'days'],
        ['2026-02-01', '2026-03-01', [28, 4, 1, 0], 'months'],
        ['2026-01-31', '2026-02-28', [28, 4, 0, 0], 'days'],
        ['2026-01-31', '2026-03-28', [56, 8, 1, 0], 'months'],
        ['2026-05-01', '2026-07-30', [90, 12, 2, 0], 'months'],
        ['2020-02-29', '2024-02-28', [1460, 208, 47, 3], 'years'],
        ['2020-02-29', '2024-02-29', [1461, 208, 48, 4], 'years'],
        ['2023-12-31', '2026-03-01', [791, 113, 26, 2], 'years']
    ];

    for (const [birth, today, expected, defaultUnit] of cases) {
        const dates = {facts: {today}, clinic: {today, now: today + 'T16:00:00Z'}};
        it(`shows the same age in native forms and measurements for ${birth} on ${today}`, async () => {
            const data = pageData(directory('river-walk'), {...dates, initial: {walkDate: ['VALUE', birth]}});
            data.layout.pages[0].items = units.map(unit => ({
                kind: 'value', classes: ['age'], value: {age: [{item: 'walkDate'}, {fact: 'today'}, unit]}
            }));
            const page = await openData(data);
            assert.deepEqual(await page.locator('.pk-age').allTextContents(), expected.map(String));
            await page.addScriptTag({url: '/carlos/share/javascript/forms/completed-age.js'});
            const age = await page.evaluate(([from, on]) => window.completedAge(from, on), [birth, today]);
            assert.deepEqual(units.map(unit => age[unit]), expected);
        });

        // Licensed layouts stay in carlos-forms-rourke. Supply its authoring directory to exercise their commands.
        if (!process.env.ROURKE_AUTHORING) continue;
        for (const edition of [2009, 2017, 2020]) {
            it(`cycles all units in Rourke ${edition} for ${birth} on ${today}`, async t => {
                const source = path.resolve(process.env.ROURKE_AUTHORING, 'rourke-' + edition);
                const data = pageData(source, {...dates, initial: {c_birthDate: ['VALUE', birth]}});
                // The package assembler publishes the author's media directory as assets.
                const assets = fs.mkdtempSync(path.join(os.tmpdir(), 'age-'));
                t.after(() => fs.rmSync(assets, {recursive: true, force: true}));
                fs.symlinkSync(path.join(source, 'media'), path.join(assets, 'assets'), 'dir');
                const page = await openData(data, {assets});
                const age = page.locator('.pk-age-unit:visible').first();
                const start = units.indexOf(edition === 2020 ? defaultUnit : 'days');
                for (let step = 0; step <= units.length; step++) {
                    const index = (start + step) % units.length;
                    await eventually(async () => assert.equal(await age.textContent(), expected[index] + ' ' + units[index]));
                    if (step < units.length) await age.click();
                }
            });
        }
    }
});
