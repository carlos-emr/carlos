/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// Ontario DHDR (#3983): the live region the DHDR page speaks through (CarlosDhdrViews.announce).
// Messages given within one moment are said together. Work in progress ("passing") is said only
// when nothing lasting follows it within that moment, so a quick answer is never read after news
// that is already out of date.

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const SOURCE = fs.readFileSync(
    path.join(__dirname, '../src/main/webapp/share/javascript/dhdr/dhdr-views.js'), 'utf8');

/** Loads the script into a window whose timers run only when the test says so. */
function load() {
    let timers = [];
    const window = {
        document: {},
        setTimeout: (callback, delay) => {
            const timer = {callback, delay, cleared: false};
            timers.push(timer);
            return timer;
        },
        clearTimeout: timer => {
            if (timer) {
                timer.cleared = true;
            }
        }
    };
    vm.runInNewContext(SOURCE, {window});
    return {
        views: window.CarlosDhdrViews,
        /** Runs the timers due, as the moment passes. */
        flush() {
            const due = timers;
            timers = [];
            due.filter(timer => !timer.cleared).forEach(timer => timer.callback());
        },
        pending: () => timers.filter(timer => !timer.cleared)
    };
}

test('says a message once the moment has passed, and not before', () => {
    const page = load();
    const region = {textContent: 'FAKE earlier news'};

    page.views.announce(region, 'FAKE results shown');

    assert.equal(region.textContent, '', 'the region is emptied so the same words are read again');
    assert.equal(page.pending().length, 1);
    assert.equal(page.pending()[0].delay, 50);
    page.flush();
    assert.equal(region.textContent, 'FAKE results shown');
});

test('says lasting messages of one moment together, in order', () => {
    const page = load();
    const region = {textContent: ''};

    page.views.announce(region, 'FAKE consent session closed.');
    page.views.announce(region, 'FAKE 5 events found.');
    page.flush();

    assert.equal(region.textContent, 'FAKE consent session closed. FAKE 5 events found.');
});

test('drops work in progress when a lasting message follows within the moment', () => {
    const page = load();
    const region = {textContent: ''};

    page.views.announce(region, 'FAKE closing the consent session', true);
    page.views.announce(region, 'FAKE consent session closed.');
    page.flush();

    assert.equal(region.textContent, 'FAKE consent session closed.');
});

test('says only the latest work in progress when nothing lasting follows', () => {
    const page = load();
    const region = {textContent: ''};

    page.views.announce(region, 'FAKE recording the decision', true);
    page.views.announce(region, 'FAKE closing the consent session', true);
    page.flush();

    assert.equal(region.textContent, 'FAKE closing the consent session');
});

test('forgets work in progress not yet said when news reaches the user another way', () => {
    const page = load();
    const region = {textContent: ''};

    page.views.announce(region, 'FAKE results shown');
    page.views.announce(region, 'FAKE closing the consent session', true);
    page.views.dropPassing(region);
    page.flush();

    assert.equal(region.textContent, 'FAKE results shown');
});

test('says nothing when every message of the moment was work in progress since dropped', () => {
    const page = load();
    const region = {textContent: ''};

    page.views.announce(region, 'FAKE closing the consent session', true);
    page.views.dropPassing(region);
    page.flush();

    assert.equal(region.textContent, '');
});

test('starts afresh after a moment has been said', () => {
    const page = load();
    const region = {textContent: ''};

    page.views.announce(region, 'FAKE first');
    page.flush();
    page.views.announce(region, 'FAKE second');
    page.flush();

    assert.equal(region.textContent, 'FAKE second');
});

test('ignores an empty message and a missing region', () => {
    const page = load();
    const region = {textContent: 'FAKE kept'};

    page.views.announce(region, '');
    page.views.announce(null, 'FAKE nowhere');
    page.views.dropPassing(null);

    assert.equal(region.textContent, 'FAKE kept');
    assert.equal(page.pending().length, 0);
});
