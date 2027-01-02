/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const modules = ['carlosrx', 'rx'];
const read = (moduleName, jsp) => fs.readFileSync(
    path.join(__dirname, '../src/main/webapp/WEB-INF/jsp', moduleName, jsp + '.jsp'), 'utf8');

const chooseDrugScript = fs.readFileSync(
    path.join(__dirname, '../src/main/webapp/js/rx/chooseDrug.js'), 'utf8');

function editorForm(moduleName) {
    const form = read(moduleName, moduleName === 'carlosrx' ? 'SearchDrug' : 'SearchDrug3').match(/<form\b[^>]*id="drugForm"[^>]*>/)[0];
    const action = form.match(/action="([^"]+)"/)[1].replace(/^\$\{[^}]+\}/, '/clinic');
    return {closest() { return null; }, getAttribute(name) { return name === 'action' ? action : null; }};
}

function openPicker(moduleName, chartContext) {
    const picker = read(moduleName, 'ChooseDrug');
    const searchActionUrl = picker.match(/data-search-action-url="([^"]+)"/)[1]
        .replace(/^\$\{carlos:forHtmlAttribute\(chooseDrugView\.searchDrugUrl\)\}$/, '/clinic/' + moduleName + '/searchDrug')
        .replace(/^\$\{carlos:forHtmlAttribute\(pageContext\.request\.contextPath\)\}/, '/clinic');
    const carlosRx = picker.match(/data-carlos-rx="(true|false)"/)[1];
    const events = [];
    const context = {demographicNo: '11', chartContext};
    const editor = {
        RxPatientContext: {...context},
        document: {getElementById(id) { return id === 'drugForm' ? editorForm(moduleName) : null; }},
        setSearchedDrug(id, name) { events.push([id, name]); }
    };
    const handlers = {};
    let startFn;
    const window = {
        RxPatientContext: context,
        opener: editor,
        close() { events.push('closed'); },
        alert(message) { events.push(message); },
        carlosPage: {
            start(_name, fn) { startFn = fn; },
            on(type, map) { handlers[type] = map; },
        },
    };
    vm.runInNewContext(chooseDrugScript, {window, document: {getElementById: () => null}});
    startFn({dataset: {searchActionUrl, stalePickerWarning: 'stale', carlosRx}});
    return {
        window,
        editor,
        pick() {
            handlers.click['rx-choose.pick-popup'](
                {dataset: {drugId: '17', drugName: 'Test drug'}},
                {preventDefault() {}}
            );
            return events;
        },
    };
}

test('a drug picker stages only in its matching writable editor and then closes', () => {
    for (const moduleName of modules) {
        for (const token of ['chart-A', '']) {
            assert.deepEqual(openPicker(moduleName, token).pick(), [['17', 'Test drug'], 'closed']);
        }
    }
});

test('a schedule window reused for another patient, chart or module refuses the old selection', () => {
    for (const moduleName of modules) {
        for (const change of [{demographicNo: '22'}, {chartContext: 'chart-B'}, {chartContext: ''}]) {
            const {editor, pick} = openPicker(moduleName, 'chart-A');
            Object.assign(editor.RxPatientContext, change);
            assert.deepEqual(pick(), ['stale']);
        }
        const {editor, pick} = openPicker(moduleName, '');
        editor.document.getElementById = () => editorForm(moduleName === 'rx' ? 'carlosrx' : 'rx');
        assert.deepEqual(pick(), ['stale']);
    }
});

test('an unavailable, unidentified or read-only editor cannot receive a drug selection', () => {
    for (const moduleName of modules) {
        for (const change of [
            ({window}) => { window.opener = null; },
            ({window}) => { window.RxPatientContext.demographicNo = null; },
            ({editor}) => { editor.closed = true; },
            ({editor}) => { editor.RxPatientContext = null; },
            ({editor}) => { editor.setSearchedDrug = undefined; },
            ({editor}) => { editor.document.getElementById = () => null; },
            ({editor}) => { Object.defineProperty(editor, 'document', {get() { throw Error('navigated'); }}); }
        ]) {
            const picker = openPicker(moduleName, '');
            change(picker);
            assert.deepEqual(picker.pick(), ['stale']);
        }
    }
});

test('a surviving picker waits for the same patient editor to finish restoring drafts', () => {
    const {editor, pick} = openPicker('carlosrx', 'chart-A');
    const form = editorForm('carlosrx');
    let restoring = true;
    form.closest = selector => selector === '[inert]' && restoring ? {} : null;
    editor.document.getElementById = () => form;
    assert.deepEqual(pick(), ['stale']);
    restoring = false;
    assert.deepEqual(pick(), ['stale', ['17', 'Test drug'], 'closed']);
});
