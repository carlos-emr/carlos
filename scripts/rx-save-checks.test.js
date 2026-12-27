/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const {test} = require('node:test');
const assert = require('node:assert/strict');
const {create} = require('../src/main/webapp/share/javascript/rx-save-checks');

function fixture(t, ...states) {
    const checks = states.map(checkStatus => ({dataset: {checkStatus}}));
    const form = {
        fields: {drugName_1: 'FAKE'}, contains: check => checks.includes(check),
        querySelector: () => form.interaction,
        querySelectorAll: selector => selector.startsWith('#') ? [form.interaction] :
            selector === '[data-rx-allergy]' ? checks.filter(check => check.dataset.rxAllergy) :
            checks.filter(check => check.dataset.checkStatus === 'pending')
    };
    const notice = {dataset: {}};
    let listener;
    const globals = {MutationObserver:global.MutationObserver, FormData:global.FormData};
    global.FormData = class {constructor(form) {return form.fields;}};
    global.MutationObserver = class {
        constructor(fn) {listener = fn;}
        observe() {}
        disconnect() {listener = null;}
    };
    t.after(() => Object.assign(global, globals));
    t.mock.timers.enable({apis: ['setTimeout']});
    const afterChecks = create(form, notice, () => {
        form.interaction.dataset.checkStatus = 'pending';
    }, (id, atc, din) => {
        form.probe = [id, atc, din];
        checks.find(check => check.dataset.rxAllergy === id).dataset.checkStatus = 'pending';
    });
    const saved = [];
    return {form, checks, saved, state: () => notice.dataset.state,
        save: (action = 'save') => afterChecks(() => saved.push(action)),
        answer(index, checkStatus, flags = {}) {
            Object.assign(checks[index].dataset, flags, {checkStatus});
            if (listener) listener();
        }};
}

for (const action of ['save', 'print']) {
    test(action + ' waits for both results and resumes once if clear', t => {
        const f = fixture(t, 'pending', 'pending');
        f.save(action);
        f.save(action);
        f.answer(1, 'checked');
        assert.equal(f.state(), 'waiting');
        assert.deepEqual(f.saved, []);
        f.answer(0, 'checked');
        t.mock.timers.tick(5000);
        assert.deepEqual(f.saved, [action]);
        assert.equal(f.state(), '');
    });
}

for (const [status, flags] of [['review'], ['unavailable'], ['too_many_codes'],
        ['checked', {hasWarnings: 'true'}], ['checked', {hasUnchecked: 'true'}]]) {
    test('late result stays for review ' + status + ' ' + JSON.stringify(flags), t => {
        const f = fixture(t, 'pending');
        f.save();
        f.answer(0, status, flags);
        assert.deepEqual(f.saved, []);
        assert.equal(f.state(), 'review');
        f.save();
        assert.deepEqual(f.saved, ['save']);
    });
}

test('existing notices and an off response do not ask twice', t => {
    const f = fixture(t, 'review', 'unavailable', 'pending');
    f.save();
    f.answer(2, 'off');
    assert.deepEqual(f.saved, ['save']);
});

test('a timeout requires an explicit second click, with no automatic late save', t => {
    const f = fixture(t, 'pending');
    f.save();
    t.mock.timers.tick(4000);
    assert.equal(f.state(), 'timeout');
    assert.deepEqual(f.saved, []);
    f.save();
    assert.deepEqual(f.saved, []);
    f.answer(0, 'checked');
    assert.deepEqual(f.saved, ['save']);
});

test('a changed draft cannot use the previous timeout to save', t => {
    const f = fixture(t, 'pending');
    f.save();
    t.mock.timers.tick(4000);
    f.form.fields.drugName_1 = 'ANOTHER';
    f.save();
    assert.equal(f.state(), 'waiting');
    assert.deepEqual(f.saved, []);
    f.answer(0, 'review');
    assert.deepEqual(f.saved, []);
});

test('editing a prescription while it waits cancels the automatic save', t => {
    const f = fixture(t, 'pending');
    f.save();
    f.form.fields.directions_1 = 'changed';
    f.answer(0, 'checked');
    assert.equal(f.state(), 'changed');
    assert.deepEqual(f.saved, []);
});

test('a late warning replaces the timeout notice without saving', t => {
    const f = fixture(t, 'pending');
    f.save();
    t.mock.timers.tick(4000);
    f.answer(0, 'review');
    assert.equal(f.state(), 'review');
    f.save();
    assert.equal(f.state(), 'review');
    assert.deepEqual(f.saved, []);
    f.save();
    assert.deepEqual(f.saved, ['save']);
});

test('a new search is not an edit to the prescription', t => {
    const f = fixture(t, 'pending');
    f.save();
    f.form.fields.searchString = 'another search';
    f.answer(0, 'checked');
    assert.deepEqual(f.saved, ['save']);
});

test('a new interaction on a fresh check pauses the save, an unchanged warning does not', t => {
    const f = fixture(t, 'checked');
    f.form.interaction = f.checks[0];
    f.save();
    assert.equal(f.state(), 'waiting');
    f.form.interaction.textContent = 'New warning';
    f.answer(0, 'checked', {hasWarnings: 'true'});
    assert.equal(f.state(), 'review');
    assert.deepEqual(f.saved, []);
    f.save();
    f.answer(0, 'checked', {hasWarnings: 'true'});
    assert.deepEqual(f.saved, ['save']);
});

test('a timeout retry pauses for an incomplete result even while another check is pending', t => {
    const f = fixture(t, 'pending', 'pending');
    f.save('print');
    t.mock.timers.tick(4000);
    f.answer(0, 'unavailable');
    f.save('print');
    assert.deepEqual(f.saved, []);
    assert.equal(f.state(), 'review');
    f.answer(1, 'checked');
    f.save('print');
    assert.deepEqual(f.saved, ['print']);
});

test('a clear result after timeout allows a manual retry without auto-saving', t => {
    const f = fixture(t, 'pending');
    f.save();
    t.mock.timers.tick(4000);
    f.answer(0, 'checked');
    assert.deepEqual(f.saved, []);
    f.save();
    assert.deepEqual(f.saved, ['save']);
});

test('a timeout retry still waits for the last check and pauses on a new warning', t => {
    const f = fixture(t, 'pending', 'pending');
    f.save();
    t.mock.timers.tick(4000);
    f.answer(0, 'checked');
    f.save();
    assert.equal(f.state(), 'waiting');
    assert.deepEqual(f.saved, []);
    f.answer(1, 'review');
    assert.equal(f.state(), 'review');
    assert.deepEqual(f.saved, []);
});

test('a new allergy pauses print, an unchanged recheck allows the next print', t => {
    const f = fixture(t, 'checked');
    Object.assign(f.checks[0].dataset, {rxAllergy: '1', atc: 'A01', din: '123'});
    f.save('print');
    assert.deepEqual(f.form.probe, ['1', 'A01', '123']);
    assert.equal(f.state(), 'waiting');
    f.checks[0].textContent = 'Severe allergy';
    f.answer(0, 'review');
    assert.equal(f.state(), 'review');
    assert.deepEqual(f.saved, []);
    f.save('print');
    f.answer(0, 'review');
    assert.deepEqual(f.saved, ['print']);
});

test('a retry lets a consistently slow recheck finish without bypassing it', t => {
    const f = fixture(t, 'checked');
    f.form.interaction = f.checks[0];
    f.save();
    t.mock.timers.tick(5000);
    f.answer(0, 'checked');
    assert.deepEqual(f.saved, []);
    f.save();
    t.mock.timers.tick(5000);
    assert.equal(f.state(), 'waiting');
    assert.deepEqual(f.saved, []);
    f.answer(0, 'checked');
    assert.deepEqual(f.saved, ['save']);
});
