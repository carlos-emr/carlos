/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const {test} = require('node:test');
const assert = require('node:assert/strict');
const {create} = require('../src/main/webapp/share/javascript/rx-save-checks');

function fixture(t, ...states) {
    const checks = states.map(checkStatus => ({dataset: {checkStatus}}));
    const pharmacy = {value: '{"id":11}'};
    const form = {
        ownerDocument: {getElementById: id => id === 'Calcs' ? pharmacy : null},
        fields: {drugName_1: 'FAKE'}, contains: check => checks.includes(check),
        querySelector: () => form.interaction,
        inlineFields: [],
        querySelectorAll: selector => selector.startsWith('#rxText ') ? form.inlineFields :
            selector.startsWith('#') ? [form.interaction].filter(Boolean) :
            selector === '[data-check-status]' ? checks :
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
        form.refreshes = (form.refreshes || 0) + 1;
        form.interaction.dataset.checkStatus = 'pending';
    }, (id, atc, din) => {
        form.probe = [id, atc, din];
        checks.find(check => check.dataset.rxAllergy === id).dataset.checkStatus = 'pending';
    });
    const saved = [];
    return {form, pharmacy, checks, saved, beginRemoval: afterChecks.beginRemoval, state: () => notice.dataset.state,
        save: (action = 'save', confirm) => afterChecks(() => saved.push(action), confirm),
        answer(index, checkStatus, flags = {}) {
            const oldValue = checks[index].dataset.checkStatus;
            Object.assign(checks[index].dataset, flags, {checkStatus});
            if (listener) listener([{target: checks[index], oldValue}]);
        }};
}

for (const action of ['save', 'print']) {
    for (const [from, to] of [[1, 2], [1, 3], [2, 3], [1, 4]]) {
        test(`${action} pauses once when level ${to} hides a warning shown at level ${from}`, t => {
            const f = fixture(t, 'checked');
            const interaction = f.checks[0];
            f.form.interaction = interaction;
            Object.assign(interaction.dataset, {interactionLevel: String(from), hasWarnings: 'true'});
            interaction.textContent = to === 2 ? 'Minor interaction' : 'Moderate interaction';
            const status = to === 4 ? 'off' : 'checked';
            const flags = {interactionLevel: String(to), hasWarnings: 'false'};

            f.save(action);
            interaction.textContent = 'Warnings suppressed';
            f.answer(0, status, flags);
            assert.equal(f.state(), 'review');
            assert.deepEqual(f.saved, []);

            f.save(action);
            f.answer(0, status, flags);
            assert.deepEqual(f.saved, [action]);
        });
    }

    test(action + ' allows a less restrictive setting when no warnings appear', t => {
        const f = fixture(t, 'checked');
        f.form.interaction = f.checks[0];
        f.form.interaction.dataset.interactionLevel = '3';
        f.save(action);
        f.answer(0, 'checked', {interactionLevel: '2'});
        assert.deepEqual(f.saved, [action]);
    });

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

    for (const status of ['unavailable', 'too_many_codes', 'off']) {
        test(action + ' rechecks interactions after ' + status + ' and pauses for a new warning', t => {
            const f = fixture(t, status, 'pending');
            f.form.interaction = f.checks[0];
            f.form.interaction.textContent = status;
            f.save(action);
            f.answer(1, 'checked');
            assert.equal(f.state(), 'waiting');
            assert.deepEqual(f.saved, []);
            f.form.interaction.textContent = 'Major interaction';
            f.answer(0, 'checked', {hasWarnings: 'true'});
            assert.equal(f.state(), 'review');
            assert.deepEqual(f.saved, []);
        });
    }

    test(action + ' stops when the pharmacy changes during checks', t => {
        const f = fixture(t, 'pending');
        f.save(action);
        f.pharmacy.value = '{"id":22}';
        f.answer(0, 'checked');
        assert.equal(f.state(), 'changed');
        assert.deepEqual(f.saved, []);
        f.save(action);
        assert.deepEqual(f.saved, [action]);
    });

    test(action + ' stops when the pharmacy changes during ReRx cleanup', t => {
        const f = fixture(t, 'checked');
        let cleared;
        f.save(action, callback => { cleared = callback; });
        f.pharmacy.value = '';
        cleared();
        assert.equal(f.state(), 'changed');
        assert.deepEqual(f.saved, []);
    });
}

test('a persistent interaction outage allows submission after the same notice is reviewed', t => {
    const f = fixture(t, 'unavailable');
    f.form.interaction = f.checks[0];
    f.form.interaction.textContent = 'Check unavailable';
    f.save();
    assert.equal(f.state(), 'waiting');
    f.answer(0, 'unavailable');
    assert.deepEqual(f.saved, ['save']);
});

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

test('existing notices and an unchanged off setting do not ask twice', t => {
    const f = fixture(t, 'review', 'unavailable', 'pending');
    f.form.interaction = f.checks[2];
    f.form.interaction.dataset.interactionLevel = '4';
    f.save();
    f.answer(2, 'off');
    assert.deepEqual(f.saved, ['save']);
});

test('a timeout retry retains reviewed warnings only for the same pending checks and draft', t => {
    for (const change of ['none', 'allergy', 'interaction', 'draft']) {
        const f = fixture(t, 'review', 'unavailable');
        const [allergy, interaction] = f.checks;
        f.form.interaction = interaction;
        allergy.dataset.rxAllergy = '1';
        allergy.textContent = 'Severe allergy';
        interaction.textContent = 'Check unavailable';
        f.save();
        allergy.textContent = interaction.textContent = 'Checking…';
        t.mock.timers.tick(4000);
        if (change === 'draft') f.form.fields.drugName_1 = 'OTHER';
        f.save('print');
        allergy.textContent = change === 'allergy' ? 'Different allergy' : 'Severe allergy';
        f.answer(0, 'review');
        assert.deepEqual(f.saved, []);
        interaction.textContent = change === 'interaction' ? 'Code limit' : 'Check unavailable';
        f.answer(1, change === 'interaction' ? 'too_many_codes' : 'unavailable');
        assert.deepEqual(f.saved, change === 'none' ? ['print'] : [], change);
        t.mock.timers.reset();
    }
});

test('an unchanged off setting during a timeout retry does not ask twice', t => {
    const f = fixture(t, 'off');
    f.form.interaction = f.checks[0];
    f.form.interaction.dataset.interactionLevel = '4';
    f.save();
    t.mock.timers.tick(4000);
    f.save();
    f.answer(0, 'off', {interactionLevel: '4'});
    assert.deepEqual(f.saved, ['save']);
});

test('a retry of a pending check pauses when warnings are switched off', t => {
    const f = fixture(t, 'checked');
    f.form.interaction = f.checks[0];
    f.form.interaction.dataset.interactionLevel = '1';
    f.save();
    t.mock.timers.tick(4000);
    f.save();
    f.answer(0, 'off', {interactionLevel: '4'});
    assert.equal(f.state(), 'review');
    assert.deepEqual(f.saved, []);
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

test('a newly scheduled interaction check joins the wait and pauses on a warning', t => {
    const f = fixture(t, 'pending', 'idle');
    f.form.interaction = f.checks[1];
    f.save();
    f.answer(1, 'pending');
    f.answer(0, 'checked');
    f.answer(1, 'checked', {hasWarnings: 'true'});
    assert.equal(f.state(), 'review');
    assert.deepEqual(f.saved, []);
});

for (const change of ['card', 'warning', 'pending']) {
    test('ReRx cleanup cancels submission after a change to ' + change, t => {
        const f = fixture(t, 'checked');
        let cleared;
        f.save('print', callback => { cleared = callback; });
        if (change === 'card') f.form.fields.drugName_2 = 'NEW';
        else f.answer(0, change === 'warning' ? 'review' : 'pending');
        cleared();
        assert.deepEqual(f.saved, []);
        assert.equal(f.state(), change === 'card' ? 'changed' : 'review');
    });
}

test('a threshold change during ReRx cleanup pauses submission even if the text is unchanged', t => {
    const f = fixture(t, 'checked');
    f.form.interaction = f.checks[0];
    f.form.interaction.dataset.interactionLevel = '1';
    let cleared;
    f.save('print', callback => { cleared = callback; });
    f.answer(0, 'checked');
    f.answer(0, 'checked', {interactionLevel: '3'});
    cleared();
    assert.equal(f.state(), 'review');
    assert.deepEqual(f.saved, []);
});

test('only the latest unchanged ReRx cleanup callback can submit', t => {
    const f = fixture(t, 'checked');
    const callbacks = [];
    f.save('print', callback => callbacks.push(callback));
    f.save('save', callback => callbacks.push(callback));
    callbacks.forEach(callback => callback());
    assert.deepEqual(f.saved, ['save']);
});

for (const action of ['save', 'print']) {
    for (const id of ['minimum_1', 'maximum_1', 'siInput_1']) {
        test(`${action} stops for an unblurred ${id} edit during checks or ReRx cleanup`, t => {
            const f = fixture(t, 'pending');
            // These fields persist separately and are absent from FormData.
            const field = {id, value: '1'};
            f.form.inlineFields.push(field);
            f.save(action);
            field.value = '2';
            f.answer(0, 'checked');
            assert.equal(f.state(), 'changed');
            assert.deepEqual(f.saved, []);

            let cleared;
            f.save(action, callback => { cleared = callback; });
            field.value = '3';
            cleared();
            assert.equal(f.state(), 'changed');
            assert.deepEqual(f.saved, []);

            f.save(action, callback => callback());
            assert.deepEqual(f.saved, [action]);
        });
    }
}

test('save replaces pending staging probes once and a timeout retry waits on the save probes', t => {
    const f = fixture(t, 'pending', 'pending');
    f.form.interaction = f.checks[0];
    Object.assign(f.checks[1].dataset, {rxAllergy: '1', atc: 'A01', din: '123'});
    f.save();
    assert.equal(f.form.refreshes, 1);
    assert.deepEqual(f.form.probe, ['1', 'A01', '123']);
    f.form.probe = null;
    t.mock.timers.tick(4000);
    f.save();
    assert.equal(f.form.refreshes, 1);
    assert.equal(f.form.probe, null);
    f.answer(0, 'checked');
    f.answer(1, 'review');
    assert.equal(f.state(), 'review');
    assert.deepEqual(f.saved, []);
});

test('removal invalidates a waiting save immediately and blocks retries until every removal settles', t => {
    const f = fixture(t, 'pending');
    f.save('print');
    const finishDelete = f.beginRemoval();
    const finishReset = f.beginRemoval();
    f.answer(0, 'checked');
    assert.equal(f.state(), 'changed');
    finishDelete();
    f.save();
    assert.deepEqual(f.saved, []);
    finishReset();
    let submit;
    f.save('print', callback => { submit = callback; });
    f.beginRemoval()();
    submit();
    assert.deepEqual(f.saved, []);
    assert.equal(f.state(), 'changed');
    f.save();
    assert.deepEqual(f.saved, ['save']);
});
