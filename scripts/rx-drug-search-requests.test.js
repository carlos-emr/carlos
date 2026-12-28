/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const readRxCardPage = require('./lib/read-rx-card-page');
const path = require('node:path');
const {test} = require('node:test');
const vm = require('node:vm');

const jsp = readRxCardPage(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp'), 'utf8');
const start = jsp.indexOf('let drugSearchSequence = 0;');
const end = jsp.indexOf('delay: 400,', start);
assert.ok(start >= 0 && end > start);
const widget = jsp.slice(start, end) + '});';

function fixture() {
    const requests = [];
    const alerts = [];
    const replies = [];
    const events = {};
    const state = {exact: false, term: '', abortImmediately: true, closes: 0};
    let source;
    function search(term) {
        state.term = term;
        source({term}, rows => replies.push(Array.from(rows, row => row.id)));
        return requests.at(-1);
    }
    const box = {
        on(event, handler) { events[event] = handler; },
        autocomplete(option) {
            if (typeof option === 'object') source = option.source;
            if (option === 'search') search(state.term);
            if (option === 'close') state.closes++;
        }
    };
    function jQuery(selector) {
        if (selector === '#searchString') return box;
        if (selector === '#searchParamSet, #drugCategorySet') return box;
        return {serialize: () => selector === '#drugCategorySet' ? 'method=searchAllCategories' : 'wildcard=' + state.exact};
    }
    jQuery.map = (values, mapper) => values.map(mapper);
    jQuery.ajax = options => {
        let complete;
        const request = {
            parameters: new URLSearchParams(options.data),
            aborts: 0,
            always(callback) { complete = callback; },
            abort() { this.aborts++; if (state.abortImmediately) this.fail('abort'); },
            succeed(payload) { options.success(payload); complete(); },
            fail(status) { options.error({statusText: status}, status); complete(); }
        };
        assert.equal(options.type, 'POST');
        assert.equal(options.dataType, 'json');
        assert.equal(options.timeout, 30000);
        requests.push(request);
        return request;
    };
    vm.runInNewContext(widget, {jQuery, setDrugSearchAlert: value => alerts.push(value),
        msgDrugrefUnavailableContact: 'unavailable', toDrugSearchItem: item => item});
    return {search, requests, alerts, replies, events, state};
}

test('each repeated term opens one live POST and preserves encoded text and search mode', () => {
    const f = fixture();
    for (const [i, term] of ['met', 'metf', 'met', 'metf', 'a+b & ñ'].entries()) {
        f.state.exact = Boolean(i % 2);
        const request = f.search(term);
        assert.equal(request.parameters.get('query'), term.toUpperCase());
        assert.equal(request.parameters.get('wildcard'), String(f.state.exact));
        request.succeed({results: [{id: i + 1}]});
    }
    assert.equal(f.requests.length, 5);
    assert.deepEqual(f.replies, [[1], [2], [3], [4], [5]]);
    assert.ok(f.requests.every(request => request.aborts === 0));
});

test('a superseded error or success leaves the current search alert and menu alone', () => {
    for (const late of ['error', 'success']) {
        const f = fixture();
        f.state.abortImmediately = false;
        const old = f.search('MET');
        const current = f.search('METF');
        assert.equal(old.aborts, 1);
        if (late === 'error') {
            current.succeed({results: [{id: 23}]});
            old.fail('timeout');
            assert.deepEqual(f.alerts, [null]);
        } else {
            current.fail('timeout');
            old.succeed({results: [{id: 17}]});
            assert.deepEqual(f.alerts, ['unavailable']);
        }
        assert.deepEqual(f.replies.at(-1), []);
    }
});

test('editing text cancels pending work and a mode change searches the current catalogue again', () => {
    const f = fixture();
    const pending = f.search('SYN');
    f.events.input();
    assert.equal(pending.aborts, 1);
    assert.equal(f.state.closes, 1);
    assert.deepEqual(f.alerts, []);
    f.state.exact = true;
    f.events.change();
    assert.equal(f.state.closes, 2);
    assert.equal(f.requests.length, 2);
    assert.equal(f.requests[1].parameters.get('wildcard'), 'true');
    f.requests[1].succeed({results: [{id: 0}]});
    assert.deepEqual(f.replies, [[], [0]]);
});

test('unavailable and malformed results are visible and recover on a genuine no-match response', () => {
    const f = fixture();
    f.search('SYN').fail('timeout');
    f.search('SYN').succeed({results: []});
    f.search('SYN').succeed({});
    f.search('SYN').succeed({results: [null]});
    f.search('SYN').succeed({results: [{name: 'Unknown'}]});
    f.search('SYN').succeed({results: [{id: 0}]});
    assert.deepEqual(f.alerts, ['unavailable', 'unavailable', 'unavailable', 'unavailable', 'unavailable', null]);
    assert.deepEqual(f.replies, [[], [], [], [], [], [0]]);
});
