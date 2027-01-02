/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// Rx "Add an Allergy" dialogue failure handling (#3355, #3488): a refused dialogue request is
// reported in the page instead of spinning silently, an answer without the expected fragment never
// replaces the dialogue container with nothing, and a save the server does not confirm keeps the
// dialogue and every entered value on screen with a retry that cannot double-record the allergy.

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const dialogModule = require(path.join(__dirname, '../src/main/webapp/share/javascript/rx-allergy-dialog.js'));

const FIELDS = [
    ['CSRF-TOKEN', 'TOKEN-123'],
    ['formDemographicNo', '7'],
    ['demographicNo', '7'],
    ['reactionDescription', 'hives after first dose'],
    // The Penicillin shortcut's form (#4576): an ATC class allergen, no DrugRef id.
    ['ID', ''],
    ['name', 'PENICILLINS'],
    ['type', '8'],
    ['atc', 'J01C'],
    ['startDate', '2024-01-15'],
];

function fakeElement(extra = {}) {
    return Object.assign({
        textContent: '',
        style: {},
        attributes: {},
        setAttribute(name, value) { this.attributes[name] = String(value); },
        getAttribute(name) { return Object.prototype.hasOwnProperty.call(this.attributes, name) ? this.attributes[name] : null; },
        removeAttribute(name) { delete this.attributes[name]; },
    }, extra);
}

function fakePage({ fetchImpl, withStatusRegion = true } = {}) {
    const listeners = [];
    const assigned = [];
    const fetchCalls = [];
    const submitButton = fakeElement({ disabled: false, focused: 0, focus() { this.focused++; } });
    const statusRegion = fakeElement({ className: 'allergySaveStatus' });
    const inserted = [];
    const form = fakeElement({
        id: 'RxAddAllergyForm',
        action: 'https://emr.example/carlos/rx/addAllergy',
        firstChild: null,
        querySelector(selector) {
            if (selector === '.allergySaveStatus') return withStatusRegion ? statusRegion : (inserted[0] || null);
            return null;
        },
        querySelectorAll(selector) {
            assert.match(selector, /type="submit"/);
            return [submitButton];
        },
        insertBefore(node) { inserted.push(node); },
    });
    const requestRegion = fakeElement({ id: 'allergyRequestStatus' });
    const win = {
        document: {
            body: fakeElement({ firstChild: null, insertBefore() {} }),
            createElement() { return fakeElement(); },
            addEventListener(type, listener, capture) { listeners.push({ type, listener, capture }); },
            getElementById(id) { return id === 'allergyRequestStatus' ? requestRegion : null; },
        },
        FormData: class {
            constructor(owner, submitter) {
                assert.equal(owner, form);
                this.entries = FIELDS.slice();
                if (submitter) this.entries.push(['submit', 'Add Allergy']);
            }
            [Symbol.iterator]() { return this.entries[Symbol.iterator](); }
        },
        URLSearchParams,
        fetch(url, options) {
            fetchCalls.push({ url, options });
            return fetchImpl(url, options, fetchCalls.length);
        },
        location: { assign(url) { assigned.push(url); } },
    };
    return { win, form, submitButton, statusRegion, requestRegion, listeners, assigned, fetchCalls, inserted };
}

function response(status, url) {
    return { ok: status >= 200 && status < 300, status, url, text: () => Promise.resolve('<html></html>') };
}

test('a confirmed save posts the form body unchanged and only then opens the allergy list', async () => {
    const listUrl = 'https://emr.example/carlos/rx/showAllergy?demographicNo=7';
    const page = fakePage({ fetchImpl: () => Promise.resolve(response(200, listUrl)) });
    const dialog = dialogModule.create(page.win);

    const outcome = await dialog.save(page.form, page.submitButton);

    assert.equal(outcome, 'saved');
    assert.deepEqual(page.assigned, [listUrl]);
    assert.equal(page.fetchCalls.length, 1);
    const { url, options } = page.fetchCalls[0];
    assert.equal(url, page.form.action);
    assert.equal(options.method, 'POST');
    assert.equal(options.credentials, 'same-origin');
    assert.equal(options.redirect, 'follow');
    const body = new URLSearchParams(options.body);
    // The CSRF token and both halves of the patient binding travel exactly as the classic post sent them.
    assert.equal(body.get('CSRF-TOKEN'), 'TOKEN-123');
    assert.equal(body.get('formDemographicNo'), '7');
    assert.equal(body.get('demographicNo'), '7');
    assert.equal(body.get('reactionDescription'), 'hives after first dose');
    // The allergen's identity too: a class allergen saved without its ATC class could not be checked (#4576).
    assert.equal(body.get('ID'), '');
    assert.equal(body.get('type'), '8');
    assert.equal(body.get('name'), 'PENICILLINS');
    assert.equal(body.get('atc'), 'J01C');
    assert.equal(body.get('submit'), 'Add Allergy');
    assert.equal(page.submitButton.disabled, true, 'the button stays disabled while the list loads');
    assert.equal(page.statusRegion.textContent, '');
});

test('a second submit while the save is out is ignored, so a double click records one allergy', async () => {
    let resolveFetch;
    const page = fakePage({ fetchImpl: () => new Promise((resolve) => { resolveFetch = resolve; }) });
    const dialog = dialogModule.create(page.win);

    const first = dialog.save(page.form, page.submitButton);
    const second = await dialog.save(page.form, page.submitButton);

    assert.equal(second, 'ignored');
    assert.equal(page.fetchCalls.length, 1);
    assert.equal(page.form.getAttribute('aria-busy'), 'true');
    resolveFetch(response(200, '/carlos/rx/showAllergy?demographicNo=7'));
    assert.equal(await first, 'saved');
});

test('a refused save keeps the dialogue, says NOT saved, and re-enables a retry that saves once', async () => {
    const page = fakePage({
        fetchImpl: (url, options, call) => Promise.resolve(call === 1
            ? response(403, url)
            : response(200, '/carlos/rx/showAllergy?demographicNo=7')),
    });
    const dialog = dialogModule.create(page.win);

    assert.equal(await dialog.save(page.form, page.submitButton), 'failed');
    assert.deepEqual(page.assigned, [], 'a refused save must not leave the patient\'s page');
    assert.match(page.statusRegion.textContent, /^Allergy NOT saved: the server refused the request \(HTTP 403\)/);
    assert.match(page.statusRegion.textContent, /Your entries are still in this form\./);
    assert.equal(page.statusRegion.style.display, 'block');
    assert.equal(page.submitButton.disabled, false);
    assert.equal(page.submitButton.focused, 1, 'keyboard focus returns to Add Allergy for the retry');
    assert.equal(page.form.getAttribute('data-allergy-saving'), null);

    assert.equal(await dialog.save(page.form, page.submitButton), 'saved');
    assert.equal(page.fetchCalls.length, 2);
    assert.deepEqual(page.assigned, ['/carlos/rx/showAllergy?demographicNo=7']);
    assert.equal(page.statusRegion.style.display, 'none', 'the retry clears the earlier failure');
});

for (const [label, fetchImpl, expected] of [
    ['an answer that is not the allergy list (the login page)',
        () => Promise.resolve(response(200, 'https://emr.example/carlos/index')),
        /could not be confirmed: the server answered with an unexpected page; your session may have ended/],
    ['a server error', (url) => Promise.resolve(response(500, url)), /could not be confirmed: the server answered HTTP 500/],
    ['no answer at all', () => Promise.reject(new TypeError('Failed to fetch')), /could not be confirmed: the server could not be reached/],
]) {
    test(`${label} is reported as unconfirmed, never as saved, and asks for a check before retrying`, async () => {
        const page = fakePage({ fetchImpl });
        const dialog = dialogModule.create(page.win);

        assert.equal(await dialog.save(page.form, page.submitButton), 'failed');
        assert.deepEqual(page.assigned, []);
        assert.match(page.statusRegion.textContent, expected);
        assert.match(page.statusRegion.textContent, /so it is not recorded twice/);
        assert.equal(page.submitButton.disabled, false);
    });
}

test('a 4xx after the success redirect is unconfirmed, not NOT saved: the allergy may be recorded', async () => {
    const page = fakePage({
        fetchImpl: () => Promise.resolve(Object.assign(response(403, 'https://emr.example/carlos/rx/showAllergy?demographicNo=7'),
            { redirected: true })),
    });
    const dialog = dialogModule.create(page.win);

    assert.equal(await dialog.save(page.form, page.submitButton), 'failed');
    assert.deepEqual(page.assigned, [], 'a 403 on the list is not the list');
    assert.match(page.statusRegion.textContent, /^The allergy save could not be confirmed: the server refused the request \(HTTP 403\)/);
    assert.match(dialogModule.saveFailureMessage(403, null, true), /^The allergy save could not be confirmed/);
    assert.match(dialogModule.saveFailureMessage(403), /^Allergy NOT saved/, 'a direct refusal still says NOT saved');
    assert.match(dialogModule.saveFailureMessage(409, null, false, true), /^The allergy save could not be confirmed/,
        'a save-token conflict may mean an earlier attempt saved, so it is not reported as NOT saved');
});

test('a 409 marked as a save-token conflict is unconfirmed, not the stale-amendment refusal (#3488)', async () => {
    const page = fakePage({
        fetchImpl: (url) => Promise.resolve(Object.assign(response(409, url), {
            headers: { get: (name) => (name === 'X-Allergy-Save-Token' ? 'conflict' : null) },
        })),
    });
    const dialog = dialogModule.create(page.win);

    assert.equal(await dialog.save(page.form, page.submitButton), 'failed');
    assert.deepEqual(page.assigned, []);
    assert.match(page.statusRegion.textContent, /^The allergy save could not be confirmed/);
    assert.match(page.statusRegion.textContent, /Your entries are still in this form\./);
    assert.equal(page.submitButton.disabled, false);
});

test('a 409 stale-amendment refusal keeps the entries and sends the clinician to the current list (#4410)', async () => {
    const page = fakePage({ fetchImpl: (url) => Promise.resolve(response(409, url)) });
    const dialog = dialogModule.create(page.win);

    assert.equal(await dialog.save(page.form, page.submitButton), 'failed');
    assert.deepEqual(page.assigned, [], 'a stale amendment must not leave the patient\'s page');
    assert.match(page.statusRegion.textContent, /^Allergy not saved\. Copy your entries from this form/);
    assert.doesNotMatch(page.statusRegion.textContent, /changed or inactivated|second version/);
    assert.match(page.statusRegion.textContent, /review the patient\u2019s current allergies/);
    assert.equal(page.submitButton.disabled, false);
    // Only /rx/addAllergy's own 409 is the stale refusal; one after the redirect stays unconfirmed.
    assert.match(dialogModule.saveFailureMessage(409, null, true), /^The allergy save could not be confirmed/);
});

test('a refused start date or age of onset is named in the dialogue, and the entries stay', async () => {
    for (const [field, expected] of [
        ['startDate', /^Allergy NOT saved: the start date is not a date on the calendar\./],
        ['ageOfOnset', /^Allergy NOT saved: the age of onset must be a whole number/],
        // An entry this script does not know is still reported as a refusal.
        ['other', /^Allergy NOT saved: the server answered HTTP 400/],
    ]) {
        const page = fakePage({
            fetchImpl: (url) => Promise.resolve(Object.assign(response(400, url), {
                headers: { get: (name) => (name === 'X-Allergy-Invalid-Field' ? field : null) },
            })),
        });
        const dialog = dialogModule.create(page.win);

        assert.equal(await dialog.save(page.form, page.submitButton), 'failed');
        assert.deepEqual(page.assigned, []);
        assert.match(page.statusRegion.textContent, expected);
        assert.match(page.statusRegion.textContent, /Your entries are still in this form\./);
        assert.equal(page.submitButton.disabled, false);
    }
});

test('a start date must exist on the calendar, as a year, a year and month, or a day', () => {
    for (const real of ['2019', '2024-05', '2024-5', '2024-02-29', '2024-5-3', '2000-02-29', '2023-12-31']) {
        assert.equal(dialogModule.isStartDate(real), true, real);
    }
    // Chromium reads 2024-02-30 as 1 March, so its own Date cannot be asked.
    for (const wrong of ['2024-02-30', '2024-04-31', '2023-02-29', '1900-02-29', '2024-13-45', '2024-13', '2024-00',
        '2024-05-00', '0000', '2024/02/15', '2024-', '20240215', 'abcd', '12']) {
        assert.equal(dialogModule.isStartDate(wrong), false, wrong);
    }
});

// The blur checks of the form itself, run as js/rx/addReaction.js defines them.
test('the form warns about an impossible start date but not about an age it already held', () => {
    const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/rx/AddReaction2.jsp'), 'utf8');
    assert.match(jsp, /\/js\/rx\/addReaction\.js/);
    assert.match(jsp, /data-on-blur="rx\.checkStartDate"/);
    assert.match(jsp, /data-on-blur="rx\.checkAgeOfOnset"/);
    const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/rx/addReaction.js'), 'utf8');
    const alerts = [];
    const handlers = {};
    const field = (value, defaultValue) => ({ value, defaultValue, focus() {} });
    const win = {
        CarlosAllergyDialog: dialogModule,
        alert: (text) => alerts.push(text),
    };
    const context = vm.createContext({
        window: win,
        document: { addEventListener() {} },
        carlosPage: { start() {}, on(type, map) { handlers[type] = map; } },
        setTimeout: () => 0,
    });
    vm.runInContext(script, context);
    const warnings = (action, input) => {
        alerts.length = 0;
        handlers.blur[action](input);
        return alerts.length;
    };

    assert.equal(warnings('rx.checkStartDate', field('2024-02-30', '')), 1, '30 February');
    assert.equal(warnings('rx.checkStartDate', field('2024-02-29', '')), 0, '29 February of a leap year');
    assert.equal(warnings('rx.checkStartDate', field('2019', '')), 0, 'a year');
    assert.equal(warnings('rx.checkStartDate', field(' ', '')), 0, 'no date');
    assert.equal(warnings('rx.checkAgeOfOnset', field('abc', '')), 1, 'typed text');
    assert.equal(warnings('rx.checkAgeOfOnset', field('40s', '40s')), 0, 'an imported age left as it was');
    assert.equal(warnings('rx.checkAgeOfOnset', field('7', '40s')), 0, 'a number');
});

test('a form rendered without a status region gets one, announced as an alert', async () => {
    const page = fakePage({
        withStatusRegion: false,
        fetchImpl: (url) => Promise.resolve(response(403, url)),
    });
    const dialog = dialogModule.create(page.win);

    await dialog.save(page.form, page.submitButton);

    assert.equal(page.inserted.length, 1);
    assert.equal(page.inserted[0].getAttribute('role'), 'alert');
    assert.match(page.inserted[0].textContent, /Allergy NOT saved/);
});

function formListeners(page) {
    page.form.listeners = [];
    page.form.addEventListener = (type, listener, capture) => page.form.listeners.push({ type, listener, capture });
}

function submitEvent(target, page, defaultPrevented = false) {
    return {
        target, currentTarget: target, defaultPrevented, submitter: page.submitButton, prevented: false,
        preventDefault() { this.prevented = true; this.defaultPrevented = true; },
    };
}

test('the save is bound on the allergy form itself, from a capture-phase document listener', () => {
    const page = fakePage({ fetchImpl: () => new Promise(() => {}) });
    formListeners(page);
    const dialog = dialogModule.create(page.win);
    dialog.install();
    dialog.install();
    const documentListeners = page.listeners.filter((entry) => entry.type === 'submit');
    assert.equal(documentListeners.length, 1, 'installing twice must not double-bind');
    // The injected form sits inside the allergy search form, and Blink stops a nested form's submit
    // event at the enclosing form: only capture is guaranteed to reach the document.
    assert.equal(documentListeners[0].capture, true);
    const bind = documentListeners[0].listener;

    bind(submitEvent(fakeElement({ id: 'searchAllergy2', addEventListener: () => assert.fail('only the allergy form is bound') }), page));
    bind(submitEvent(page.form, page));
    bind(submitEvent(page.form, page));
    assert.equal(page.form.listeners.length, 1, 'each form element is bound once');
    assert.equal(page.form.listeners[0].capture, false,
        'target phase: after CSRFGuard\'s capture-phase hook has put the current token in the form');
    assert.equal(page.fetchCalls.length, 0, 'binding alone sends nothing');

    const onSubmit = page.form.listeners[0].listener;
    const cancelled = submitEvent(page.form, page, true);
    onSubmit(cancelled);
    assert.equal(page.fetchCalls.length, 0, 'a submission another handler cancelled is left alone');

    const allergy = submitEvent(page.form, page);
    onSubmit(allergy);
    assert.equal(allergy.prevented, true);
    assert.equal(page.fetchCalls.length, 1);
});

test('without fetch the allergy form is not taken over and posts the classic way, as before', () => {
    const page = fakePage({ fetchImpl: () => assert.fail('fetch must not be called') });
    formListeners(page);
    delete page.win.fetch;
    const dialog = dialogModule.create(page.win);
    dialog.install();
    const bind = page.listeners.find((entry) => entry.type === 'submit').listener;
    const allergy = submitEvent(page.form, page);

    bind(allergy);

    assert.equal(page.form.listeners.length, 0);
    assert.equal(allergy.prevented, false);
});

test('a failed dialogue request names the step and what it means for the chart, never echoing the URL', () => {
    const cases = [
        ['/carlos/rx/addReaction', 403, /^The allergy details form could not be opened: the server refused the request \(HTTP 403\); your session may have ended\. Nothing was saved\.$/],
        ['/carlos/rx/addReaction?ID=0&name=%3Cscript%3E', 200, /^The allergy details form could not be opened: the server answered with an unexpected page/],
        ['/carlos/rx/inactivateAllergy', 0, /^The allergy could not be inactivated: the server could not be reached\. Reload this page to check/],
        ['/carlos/rx/reactivateAllergy', 409, /^The allergy could not be reactivated: the server answered HTTP 409\. Reload this page to check the allergy’s current status/],
        ['/carlos/rx/searchAllergy', 503, /Try a more specific search term or try again later/],
        ['/carlos/rx/searchAllergy', 500, /^The allergy search did not complete: the server answered HTTP 500\. Nothing was saved\.$/],
        ['/carlos/rx/unknown', 502, /^The allergy request did not complete: the server answered HTTP 502\. Reload this page/],
    ];
    for (const [url, status, expected] of cases) {
        const message = dialogModule.requestFailureMessage(url, status);
        assert.match(message, expected, url);
        assert.ok(!message.includes('script') && !message.includes('?'), `${url} leaked into the message`);
    }
});

test('reportRequestFailure fills the page region as text and clearRequestFailure hides it again', () => {
    const page = fakePage({ fetchImpl: () => assert.fail('no save expected') });
    const dialog = dialogModule.create(page.win);

    dialog.reportRequestFailure('/carlos/rx/addReaction', 403);
    assert.match(page.requestRegion.textContent, /could not be opened/);
    assert.equal(page.requestRegion.style.display, 'block');

    dialog.clearRequestFailure();
    assert.equal(page.requestRegion.textContent, '');
    assert.equal(page.requestRegion.style.display, 'none');
});

// ShowAllergies2.jsp's AJAX plumbing, run as js/rx/showAllergies.js defines it.
function loadAllergyPageScript() {
    const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/rx/showAllergies.js'), 'utf8');
    const start = source.indexOf('var settings = {};');
    const end = source.indexOf('carlosPage.start(', start);
    assert.ok(start > 0 && end > start, 'showAllergies.js AJAX helpers not found');
    return source.slice(start, end)
        + '\nsettings = pageSettings;';
}

function allergyPageContext({ iNKDA = '0' } = {}) {
    const calls = { ajax: [], replaced: [], removedLoader: 0, reports: [], cleared: 0, reloads: 0, alerts: [], highlighted: [] };
    const selection = (selector) => ({
        selector,
        removeClass() { calls.removedLoader++; return this; },
        addClass(name) { calls.highlighted.push({ selector, name }); return this; },
        empty() { calls.emptied = selector; return this; },
        replaceWith(found) { calls.replaced.push({ selector, found }); return this; },
        bindActionEvents() {},
    });
    const $ = (selector) => selection(selector);
    $.ajax = (options) => calls.ajax.push(options);
    $.each = (items, fn) => items.forEach((item, i) => fn(i, item));
    const context = {
        $,
        jQuery: (selector, html) => ({ length: String(html).includes(`data-target="${selector}"`) ? 1 : 0, selector }),
        document: {
            forms: { searchAllergy2: { iNKDA: { value: iNKDA }, hasDrugAllergy: { value: 'false' } } },
            getElementById: () => null,
            addEventListener() {},
        },
        location: { reload() { calls.reloads++; } },
        alert: (message) => calls.alerts.push(message),
        encodeURIComponent,
        pageSettings: {
            addReactionUrl: '/carlos/rx/addReaction',
            nkdaParam: 'name=No Known Drug Allergies',
            checkNkda: true,
        },
        CarlosAllergyDialog: {
            reportRequestFailure(url, status) { calls.reports.push({ url, status }); },
            clearRequestFailure() { calls.cleared++; },
        },
    };
    context.window = context;
    vm.runInNewContext(loadAllergyPageScript(), context);
    return { context, calls };
}
test('the allergy page reports a refused dialogue request instead of spinning silently (#3355)', () => {
    const { context, calls } = allergyPageContext();

    context.sendSearchRequest('/carlos/rx/addReaction', 'ID=&type=8&name=PENICILLINS&atc=J01C', '#addAllergyDialogue');
    assert.equal(calls.ajax.length, 1);
    assert.equal(typeof calls.ajax[0].error, 'function', 'the dialogue request has no error handler');
    calls.ajax[0].error({ status: 403 });

    assert.deepEqual(calls.reports, [{ url: '/carlos/rx/addReaction', status: 403 }]);
    assert.ok(calls.removedLoader > 0, 'the spinner was left turning');
    assert.deepEqual(calls.replaced, []);
});

// The Penicillin and Sulfa shortcuts (#4576) open the dialogue for an ATC class allergen.
test('a class shortcut asks for the dialogue of an ATC class allergen, with no DrugRef id', () => {
    const { context, calls } = allergyPageContext();

    context.addAtcClassAllergy('PENICILLINS', 'J01C', 'Penicillin');

    assert.equal(calls.ajax.length, 1);
    assert.equal(calls.ajax[0].url, '/carlos/rx/addReaction');
    assert.equal(calls.ajax[0].type, 'POST');
    assert.equal(calls.ajax[0].data, 'ID=&type=8&name=PENICILLINS&atc=J01C');
    assert.deepEqual(calls.highlighted, [{ selector: "input[value='Penicillin']", name: 'highLightButton' }]);
});

// The form itself offers to replace the entry, see carlosrx-nkda.test.js.
test('a class shortcut opens the dialogue beside an active NKDA entry', () => {
    const { context, calls } = allergyPageContext({ iNKDA: '77' });

    context.addAtcClassAllergy('SULFONAMIDES', 'J01E', 'Sulfa');

    assert.equal(calls.ajax[0].data, 'ID=&type=8&name=SULFONAMIDES&atc=J01E');
});

test('the class shortcuts take their class codes from AllergyAtcClass and post no fixed DrugRef id', () => {
    const rx = path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/rx');
    const jsDir = path.join(__dirname, '../src/main/webapp/js/rx');
    for (const [page, scriptName] of [['ShowAllergies2.jsp', 'showAllergies.js'], ['ChooseAllergy2.jsp', 'chooseAllergy.js']]) {
        const source = fs.readFileSync(path.join(rx, page), 'utf8');
        const script = fs.readFileSync(path.join(jsDir, scriptName), 'utf8');
        // The ids the shortcuts used to post name other products in current DrugRef data (finding 215).
        assert.doesNotMatch(source, /44452|44159/, `${page} still posts a fixed DrugRef id`);
        assert.doesNotMatch(script, /44452|44159/, `${scriptName} still posts a fixed DrugRef id`);
        assert.match(source, /data-on-click="rx\.addPenicillinAllergy"/);
        assert.match(source, /data-on-click="rx\.addSulfaAllergy"/);
        assert.match(script, /settings\.penicillinAllergen/);
        assert.match(script, /settings\.penicillinAtc/);
        assert.match(script, /settings\.sulfaAllergen/);
        assert.match(script, /settings\.sulfaAtc/);
    }
    const assembler = fs.readFileSync(path.join(__dirname,
        '../src/main/java/io/github/carlos_emr/carlos/prescript/web/RxAllergyPageViewModelAssembler.java'), 'utf8');
    for (const shortcut of ['PENICILLINS', 'SULFONAMIDES']) {
        for (const part of ['allergen', 'atcClass']) {
            const count = (assembler.split(`AllergyAtcClass.Shortcut.${shortcut}.${part}()`).length - 1);
            assert.equal(count, 2, `RxAllergyPageViewModelAssembler must supply ${shortcut}.${part}() for both list and search`);
        }
    }
    // The dialogue form carries the class code, inside the form that rx-allergy-dialog.js posts whole.
    const form = fs.readFileSync(path.join(rx, 'AddReaction2.jsp'), 'utf8');
    const formStart = form.indexOf('id="RxAddAllergyForm"');
    const atcInput = form.indexOf('<input type="hidden" name="atc"');
    assert.ok(formStart > 0 && atcInput > formStart && atcInput < form.indexOf('</form>', formStart),
        'AddReaction2.jsp does not post the ATC class with the reaction form');
    const java = fs.readFileSync(path.join(__dirname,
        '../src/main/java/io/github/carlos_emr/carlos/prescript/data/AllergyAtcClass.java'), 'utf8');
    assert.match(java, /PENICILLINS\("PENICILLINS", "J01C"/);
    assert.match(java, /SULFONAMIDES\("SULFONAMIDES", "J01E"/);
});

test('an answer without the dialogue fragment is reported and never replaces the container with nothing', () => {
    const { context, calls } = allergyPageContext();

    context.sendSearchRequest('/carlos/rx/addReaction', 'ID=0&type=0&name=X', '#addAllergyDialogue');
    calls.ajax[0].success('<html><body>Please log in</body></html>');

    assert.deepEqual(calls.replaced, [], 'replaceWith() with nothing would delete the dialogue container');
    assert.equal(calls.emptied, undefined, 'the open dialogue must keep its contents');
    assert.deepEqual(calls.reports, [{ url: '/carlos/rx/addReaction', status: 200 }]);
});

test('a search response without the results fragment clears stale matches and allows retry', () => {
    const { context, calls } = allergyPageContext();
    const url = '/carlos/rx/searchAllergy';
    const target = '#searchResultsContainer';
    const results = '<td data-target="#searchResultsContainer">Match</td>';
    const loginPage = '<html><body>Please log in</body></html>';

    context.sendSearchRequest(url, 'searchString=First', target);
    calls.ajax[0].success(results);
    context.sendSearchRequest(url, 'searchString=Second', target);
    calls.ajax[1].success(loginPage);
    assert.equal(calls.emptied, target);
    assert.equal(calls.replaced.length, 1, 'keep the results container for the next search');
    assert.deepEqual(calls.reports, [{ url, status: 200 }]);

    calls.emptied = null;
    context.sendSearchRequest(url, 'searchString=Second', target);
    context.sendSearchRequest(url, 'searchString=Latest', target);
    calls.ajax[3].success(results);
    calls.ajax[2].success(loginPage);
    assert.equal(calls.emptied, null, 'a late response must not erase newer results');
    assert.equal(calls.reports.length, 1);
    assert.equal(calls.replaced.length, 2);
    assert.equal(calls.cleared, 2);
});

test('a usable answer is rendered and clears an earlier failure; a failed inactivation does not reload', () => {
    const { context, calls } = allergyPageContext();

    context.sendSearchRequest('/carlos/rx/addReaction', 'ID=0&type=0&name=X', '#addAllergyDialogue');
    calls.ajax[0].success('<td id="addAllergyDialogue" data-target="#addAllergyDialogue"></td>');
    assert.equal(calls.replaced.length, 1);
    assert.equal(calls.replaced[0].selector, '#addAllergyDialogue');
    assert.equal(calls.cleared, 1);
    assert.equal(calls.reloads, 0);

    context.sendSearchRequest('/carlos/rx/inactivateAllergy', 'ID=5&demographicNo=7', '.Step1Text');
    calls.ajax[1].success('<html>login</html>');
    assert.equal(calls.reloads, 0, 'a reload would wipe the failure the clinician needs to see');
    assert.deepEqual(calls.reports.at(-1), { url: '/carlos/rx/inactivateAllergy', status: 200 });

    calls.ajax[1].success('<td class="Step1Text" data-target=".Step1Text"></td>');
    assert.equal(calls.reloads, 1);
});

// Localization: the page's messages win, the built-in English covers anything missing, and the
// script, allergyDialog.jspf and every oscarResources bundle agree on the message set.
test('page-supplied messages are used, with {0} filled in, and English covers any that are missing', () => {
    const french = {
        msgReasonRefused: 'le serveur a refusé la demande (HTTP {0})',
        msgSaveRefused: 'Allergie NON enregistrée : {0}.',
        msgOpenFormFailed: '???rx.allergyDialog.msgOpenFormFailed???',
    };
    assert.equal(dialogModule.saveFailureMessage(403, french), 'Allergie NON enregistrée : le serveur a refusé la demande (HTTP 403).');
    assert.equal(dialogModule.requestFailureMessage('/carlos/rx/addReaction', 403, french),
        'The allergy details form could not be opened: le serveur a refusé la demande (HTTP 403). Nothing was saved.',
        'a missing bundle key (???key???) must fall back to English, not be shown');

    const page = fakePage({ fetchImpl: (url) => Promise.resolve(response(403, url)) });
    page.win.CarlosAllergyDialogMessages = french;
    return dialogModule.create(page.win).save(page.form, page.submitButton).then(() => {
        assert.equal(page.statusRegion.textContent, 'Allergie NON enregistrée : le serveur a refusé la demande (HTTP 403).');
    });
});

function readBundle(locale) {
    const text = fs.readFileSync(path.join(__dirname, `../src/main/resources/oscarResources_${locale}.properties`), 'utf8');
    const entries = {};
    for (const line of text.split(/\r?\n/)) {
        const match = line.match(/^rx\.allergyDialog\.(\w+)=(.*)$/);
        if (match) {
            entries[match[1]] = match[2].replace(/\\u([0-9a-fA-F]{4})/g, (_, hex) => String.fromCharCode(parseInt(hex, 16)));
        }
    }
    return entries;
}

test('the script, allergyDialog.jspf and every locale bundle carry the same messages', () => {
    const names = Object.keys(dialogModule.DEFAULT_MESSAGES).sort();
    const jspf = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/rx/allergyDialog.jspf'), 'utf8');
    const fetched = [...jspf.matchAll(/<fmt:message key="rx\.allergyDialog\.(\w+)" var="rxAllergy(\w+)"\/>/g)];
    assert.deepEqual(fetched.map(([, key]) => key).sort(), names, 'allergyDialog.jspf fetches a different message set');
    assert.ok(jspf.includes('<carlos:script src="/share/javascript/rx-allergy-dialog-messages.js"'),
        'allergyDialog.jspf does not load rx-allergy-dialog-messages.js via <carlos:script>');
    assert.ok(!jspf.includes('<script'), 'allergyDialog.jspf should not contain an inline <script> tag');
    assert.ok(!jspf.includes('carlos:forJavaScript'), 'allergyDialog.jspf must not double-encode messages');
    for (const [, key, variable] of fetched) {
        assert.equal(`msg${variable.replace(/^Msg/, '')}`, key, `${key} is read into the wrong variable`);
        const attr = `data-${key.replace(/[A-Z]/g, (ch) => `-${ch.toLowerCase()}`)}`;
        assert.ok(jspf.includes(`${attr}="\${rxAllergy${variable}}"`),
            `${key} is not published as raw EL attribute ${attr}`);
    }
    const messagesScript = fs.readFileSync(
        path.join(__dirname, '../src/main/webapp/share/javascript/rx-allergy-dialog-messages.js'), 'utf8');
    const dataset = {};
    for (const name of names) {
        dataset[name] = `msg:${name}`;
    }
    const win = {};
    vm.runInNewContext(messagesScript, {
        window: win,
        document: { currentScript: { dataset } },
    });
    assert.deepEqual({ ...win.CarlosAllergyDialogMessages }, dataset,
        'rx-allergy-dialog-messages.js did not copy every message from dataset');
    const presetWin = { CarlosAllergyDialogMessages: { msgReasonRefused: 'custom' } };
    vm.runInNewContext(messagesScript, {
        window: presetWin,
        document: { currentScript: { dataset } },
    });
    assert.equal(presetWin.CarlosAllergyDialogMessages.msgReasonRefused, 'custom',
        'rx-allergy-dialog-messages.js must preserve pre-set keys');

    const english = readBundle('en');
    assert.deepEqual(english, dialogModule.DEFAULT_MESSAGES, 'the built-in English drifted from oscarResources_en.properties');
    for (const locale of ['es', 'fr', 'pl', 'pt_BR']) {
        const bundle = readBundle(locale);
        assert.deepEqual(Object.keys(bundle).sort(), names, `oscarResources_${locale} has a different message set`);
        for (const name of names) {
            assert.equal(bundle[name].includes('{0}'), english[name].includes('{0}'), `${locale} ${name} lost or gained its {0}`);
            assert.notEqual(bundle[name], english[name], `${locale} ${name} is untranslated`);
        }
    }
});

test('a failed allergy search clears previous matches and permits a retry', () => {
    const { context, calls } = allergyPageContext();
    const url = '/carlos/rx/searchAllergy';
    const target = '#searchResultsContainer';
    context.sendSearchRequest(url, 'searchString=Synthetic', target);
    calls.ajax[0].error({ status: 503 });
    assert.deepEqual(calls.reports, [{ url, status: 503 }]);
    assert.equal(calls.emptied, target);
    assert.ok(calls.removedLoader > 0);

    context.sendSearchRequest(url, 'searchString=Synthetic', target);
    calls.ajax[1].success('<td data-target="#searchResultsContainer"></td>');
    assert.equal(calls.replaced[0].selector, target);
    assert.equal(calls.cleared, 1);

    // A late error must not erase newer results, nor may a late success replace them.
    calls.emptied = null;
    context.sendSearchRequest(url, 'searchString=First', target);
    context.sendSearchRequest(url, 'searchString=Second', target);
    context.sendSearchRequest(url, 'searchString=Latest', target);
    calls.ajax[4].success('<td data-target="#searchResultsContainer">Latest</td>');
    assert.equal(calls.replaced.length, 2);
    const removedLoader = calls.removedLoader;
    calls.ajax[2].error({ status: 504 });
    calls.ajax[3].success('<td data-target="#searchResultsContainer">Second</td>');
    assert.equal(calls.emptied, null);
    assert.equal(calls.replaced.length, 2);
    assert.deepEqual(calls.reports, [{ url, status: 503 }]);
    assert.equal(calls.cleared, 2);
    assert.equal(calls.removedLoader, removedLoader);
});
