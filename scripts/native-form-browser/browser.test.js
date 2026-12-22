/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-only */
'use strict';

/*
 * Browser tests of the native form runtime with two invented forms and a small backend.
 *
 *   node --test scripts/native-form-browser/browser.test.js
 *
 * Needs Playwright with Chromium. CARLOS, Tomcat and a database are not needed.
 */
const assert = require('node:assert/strict');
const path = require('node:path');
const {after, afterEach, before, describe, it} = require('node:test');
const {chromium} = require('playwright');
const {pageData, start} = require('./server.js');

const directory = name => path.join(__dirname, 'forms', name);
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
    backend.requests = [];
    backend.queue = {};
    backend.invoked = {};
    backend.isSignedOut = false;
    assert.deepEqual(faults ?? [], [], 'nothing may be reported in the console');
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
const button = (page, name) => page.getByRole('button', {name, exact: true}).first();
const dialog = page => page.locator('dialog.nf-dialog[open]');
const answer = (page, name) => dialog(page).getByRole('button', {name, exact: true}).click();
const state = page => page.locator('.nf-state');
const waitForState = (page, text) => page.waitForFunction(wanted => document.querySelector('.nf-state').textContent.includes(wanted), text);
const saved = page => waitForState(page, 'Saved at');
const fill = async (page, answers) => { for (const [item, text] of Object.entries(answers)) await field(page, item).fill(text); };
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
        assert.equal(await page.locator('input').count(), 0);
        faults = [];
    });
});
