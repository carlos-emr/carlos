/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const dir = path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/rx');
const jsDir = path.join(__dirname, '../src/main/webapp/js/rx');
const searchDrugJs = fs.readFileSync(path.join(jsDir, 'searchDrug.js'), 'utf8');

function loadPharmacyModule(scriptName, settings, { $, doc, extraWindow = {}, alert } = {}) {
    const source = fs.readFileSync(path.join(jsDir, scriptName), 'utf8');
    let starter;
    let ajaxError;
    const handlers = {};
    const jQuery = $ || ((target) => {
        if (target === doc) return { ajaxError(fn) { ajaxError = fn; } };
        return {
            attr() { return this; },
            css() { return this; },
            each() {},
            val() { return ''; },
        };
    });
    if (!$) {
        jQuery.post = () => ({ fail() { return this; } });
    }
    const carlosPage = {
        start(_name, fn) { starter = fn; },
        on(type, map) { handlers[type] = map; },
    };
    const context = {
        carlosPage,
        document: doc || { getElementById: () => null },
        alert,
        prompt: extraWindow.prompt,
        setTimeout: callback => callback(),
        URLSearchParams,
        encodeURIComponent,
    };
    context.window = Object.assign(context, { jQuery }, extraWindow);
    vm.runInNewContext(source, context);
    assert.ok(starter, `${scriptName} starter not registered`);
    starter({ dataset: { settings: JSON.stringify(settings) } });
    return { context, handlers, reportPharmacyFailure: (...args) => ajaxError(...args) };
}

for (const [name, scriptName, changes] of [
    ['ManagePharmacy2.jsp', 'managePharmacy.js', ['addPharmacy', 'savePharmacy']],
    ['SelectPharmacy2.jsp', 'selectPharmacy.js', ['deletePharmacy', 'setPreferredPharmacy', 'unlinkPharmacy']],
]) {
    const page = fs.readFileSync(path.join(dir, name), 'utf8');
    assert.match(page, new RegExp(`/js/rx/${scriptName.replace('.', '\\.')}`));
    test(`${name} explains failed writes and releases its spinner without reloading`, () => {
        const alerts = [];
        let released = 0;
        const doc = { getElementById: () => null };
        const { reportPharmacyFailure } = loadPharmacyModule(scriptName, {
            basePath: '/rx',
            incompleteMessage: 'review pharmacies before retrying',
            refusedMessage: 'request refused',
        }, {
            doc,
            alert: message => alerts.push(message),
            extraWindow: { HideSpin() { released++; } },
        });
        for (const change of changes) {
            alerts.length = 0;
            released = 0;
            reportPharmacyFailure(null, {status: 500}, {url: '/carlos/rx/' + change});
            reportPharmacyFailure(null, {status: 403}, {url: '/carlos/rx/' + change});
            assert.deepEqual(alerts, ['review pharmacies before retrying', 'request refused'], change);
            assert.equal(released, 2);
        }
        alerts.length = 0;
        for (const lookup of ['patientPharmacies?demographicNo=42', 'pharmacyDetails', 'countPharmacyPatients']) {
            reportPharmacyFailure(null, {status: 500}, {url: '/carlos/rx/' + lookup});
        }
        reportPharmacyFailure(null, {status: 500}, {url: '/unrelated'});
        assert.deepEqual(alerts, ['request refused', 'request refused', 'request refused']);
    });
}

function loadDiscontinueScript(startMarker) {
    const start = searchDrugJs.indexOf(startMarker);
    const end = searchDrugJs.indexOf('function rePrescribeLongTerm(', start);
    assert.ok(start >= 0 && end > start, `${startMarker} not found in js/rx/searchDrug.js`);
    return searchDrugJs.slice(start, end);
}

test('a new Discontinue target clears the old answer and refuses an empty reason before posting', () => {
    const code = loadDiscontinueScript('function discontinue(');
    const fields = {
        discontinueUI: {style: {}, offsetWidth: 400, offsetHeight: 220},
        disDrugId: {value: '1'}, disDrug: {}, prescrip_2: {textContent: 'FAKE medication 2'},
        disReason: {value: 'allergy', focus() {}}, disComment: {value: 'previous comment'},
        disReasonRequired: {}, discontinueChanged: {},
    };
    const requests = [];
    const context = {
        document: {getElementById: id => fields[id], documentElement: {clientWidth: 1920}},
        innerHeight: 580, ctx: '/carlos', demoNo: '42',
        CarlosAjax: {request(url, options) { requests.push(new URLSearchParams(options.postBody)); }},
    };
    context.window = context;
    vm.runInNewContext(code, context);
    context.discontinue(null, {id: 'discont_2', getBoundingClientRect: () => ({left: 1700, top: 550, height: 16})});
    assert.equal(fields.disDrugId.value, '2');
    assert.equal(fields.disDrug.textContent, 'FAKE medication 2');
    assert.equal(fields.disReason.value, '');
    assert.equal(fields.disComment.value, '');
    context.discontinue2('2', '', '', fields.disDrug.textContent);
    assert.equal(requests.length, 0);
    assert.equal(fields.disReasonRequired.hidden, false);
    context.discontinue2(fields.disDrugId.value, 'doseChange', 'FAKE reason', fields.disDrug.textContent);
    assert.equal(requests.length, 1);
    assert.equal(requests[0].get('drugId'), '2');
    assert.equal(requests[0].get('reason'), 'doseChange');
    assert.equal(requests[0].get('comment'), 'FAKE reason');
});

test('a discontinuation that was rolled back keeps the dialog and says that the drug is still active', () => {
    const code = loadDiscontinueScript('function discontinue2(');
    const requests = [];
    const alerts = [];
    const context = {
        ctx: '/carlos', demoNo: '42', CarlosAjax: {request(url, options) { requests.push(options); }},
        jsMsg: {discontinueFailed: 'not discontinued, try again'},
        alert: message => alerts.push(message), reportRefusedRequest() {alerts.push('request refused');},
        document: { getElementById() {assert.fail('failure must not hide the dialog or mark the drug discontinued');}},
    };
    context.window = context;
    vm.runInNewContext(code, context);
    context.discontinue2('42', 'allergy', 'owned note', 'drug');
    requests[0].onFailure({status: 500, responseJSON: {error: 'RX_DISCONTINUE_FAILED'}});
    requests[0].onFailure({status: 403});
    requests[0].onSuccess({status: 200, responseText: '<html>login</html>'});
    requests[0].onSuccess({status: 200, responseText: '{"id":99}'});
    assert.deepEqual(alerts, ['not discontinued, try again',
        'request refused', 'request refused', 'request refused']);
});

test('stale discontinuation shows the reload message while keeping the form and typed comment', () => {
    const code = loadDiscontinueScript('function discontinue2(');
    let request;
    const notice = {hidden: true};
    const context = {
        ctx: '/carlos', demoNo: '42', CarlosAjax: {request(url, options) { request = options; }},
        document: {getElementById(id) {
            if (id === 'disDrugId') return {value: '42'};
            assert.equal(id, 'discontinueChanged', 'The stale refusal must not alter the form or profile');
            return notice;
        }},
        reportRefusedRequest() {assert.fail('A stale conflict needs its specific message');},
    };
    context.window = context;
    vm.runInNewContext(code, context);
    context.discontinue2('42', 'allergy', 'Keep my typed comment', 'drug');
    request.onFailure({status: 409, responseJSON: {error: 'STALE_RX_DISCONTINUE'}});
    assert.equal(notice.hidden, false);
});

test('an earlier discontinuation can update its own row without closing or flagging another dialog', () => {
    const code = loadDiscontinueScript('function discontinue2(');
    const fields = {
        disDrugId: {value: '1'}, discontinueUI: {style: {display: ''}}, discontinueChanged: {hidden: true},
        rxDate_1: {style: {}}, reRx_1: {style: {}}, del_1: {style: {}}, discont_1: {}, prescrip_1: {style: {}},
    };
    let request;
    let refreshes = 0;
    const context = {
        ctx: '/carlos', demoNo: '42', CarlosAjax: {request(url, options) { request = options; }},
        document: {getElementById: id => fields[id]}, updateCurrentInteractions() {refreshes++;},
    };
    context.window = context;
    vm.runInNewContext(code, context);
    context.discontinue2('1', 'allergy', '', 'FAKE medication 1');
    fields.disDrugId.value = '2';
    request.onFailure({status: 409, responseJSON: {error: 'STALE_RX_DISCONTINUE'}});
    assert.equal(fields.discontinueChanged.hidden, true);
    request.onSuccess({responseText: '{"id":1,"reason":"allergy"}'});
    assert.equal(fields.discontinueUI.style.display, '');
    assert.equal(fields.discont_1.textContent, 'allergy');
    assert.equal(refreshes, 1);
});

test('a long-term status conflict reloads the chart version and other failures restore the checkbox', () => {
    const start = searchDrugJs.indexOf('function changeLt(');
    const end = searchDrugJs.indexOf('function checkboxRevertStatus(', start);
    assert.ok(start >= 0 && end > start, 'changeLt not found in js/rx/searchDrug.js');
    const code = searchDrugJs.slice(start, end);
    const checkbox = {checked: true, dataset: {version: '7'}};
    let request;
    let refreshes = 0;
    let reversions = 0;
    const warnings = [];
    const context = {
        ctx: '/carlos', ds: {}, confirm: () => true,
        jsMsg: {longTermConflict: 'Review the refreshed profile.'},
        alert(message) { warnings.push(message); },
        CarlosAjax: {request(url, options) { request = options; }},
        checkboxRevertStatus(element) { assert.equal(element, checkbox); reversions++; },
        refreshDrugProfile() { refreshes++; },
    };
    context.window = context;
    vm.runInNewContext(code, context);
    context.changeLt(checkbox, 42);
    assert.match(request.parameters, /originalVersion=7/);
    request.onFailure({status: 409});
    assert.equal(refreshes, 1);
    request.onFailure({status: 403});
    assert.equal(refreshes, 1);
    assert.equal(reversions, 2);
    assert.deepEqual(warnings, ['Review the refreshed profile.']);
});

for (const mode of ['add', 'edit']) {
    test(`pharmacy ${mode} checks the form before confirmation and keeps typed fields on refusal`, () => {
        const fields = {
            pharmacyId: {value: mode === 'edit' ? '42' : ''},
            pharmacyName: {value: 'Test pharmacy'},
            pharmacyPhone1: {value: ''}, pharmacyPhone2: {value: ''}, pharmacyFax: {value: ''},
            pharmacyAddress: {value: 'Fixture address'}, pharmacyNotes: {value: 'fixture'},
        };
        const form = {elements: fields};
        let focused;
        const controls = {pharmacyForm: form, savePharmacyButton: {disabled: false}, ...fields};
        for (const name of ['pharmacyPhone1', 'pharmacyPhone2', 'pharmacyFax']) {
            const attributes = new Map();
            fields[name] = Object.assign(new EventTarget(), fields[name], {
                id: name, focus() { focused = name; },
                getAttribute: key => attributes.get(key) ?? null,
                setAttribute: (key, value) => attributes.set(key, value),
                removeAttribute: key => attributes.delete(key),
            });
            controls[name] = fields[name];
            controls[name + 'Error'] = {textContent: ''};
        }
        let accepted = true;
        let confirmations = 0;
        const alerts = [];
        const posts = [];
        const doc = {
            getElementById: id => controls[id],
            querySelectorAll: selector => selector === 'textarea' ? [fields.pharmacyNotes]
                : Object.entries(fields).filter(([name]) => !['pharmacyId', 'pharmacyNotes'].includes(name))
                    .map(([, input]) => input),
        };
        function $(selector) {
            if (selector === doc) return {ajaxError(fn) { doc.ajaxError = fn; }};
            const field = controls[selector.slice(1)];
            return {val: () => field.value, focus: () => field.focus(), serialize: () => new URLSearchParams(
                Object.entries(fields).map(([key, element]) => [key, element.value])).toString()};
        }
        let lastFail;
        $.post = (url, payload) => {
            posts.push({url, payload});
            return {fail(fn) { lastFail = fn; return this; }};
        };
        const helper = {check(scope) { assert.equal(scope, form); return accepted; }};
        const sanitizer = fs.readFileSync(path.join(dir, '../../../js/validateTextInputs.js'), 'utf8');
        const manageSource = fs.readFileSync(path.join(jsDir, 'managePharmacy.js'), 'utf8');
        let starter;
        const handlers = {};
        const context = {
            $, document: doc,
            carlosPage: {
                start(_name, fn) { starter = fn; },
                on(type, map) { handlers[type] = map; },
            },
            URLSearchParams,
            setTimeout: callback => callback(),
            prompt() { confirmations++; return 'yes'; },
            alert: message => alerts.push(message),
        };
        context.window = Object.assign(context, {jQuery: $});
        vm.runInNewContext(sanitizer + '\n' + manageSource, context);
        starter({dataset: {settings: JSON.stringify({
            basePath: '/rx',
            addUrl: '/carlos/rx/addPharmacy',
            saveUrl: '/carlos/rx/savePharmacy',
            editing: mode === 'edit',
            requestedId: mode === 'edit' ? '42' : '',
            shouldLoadDetails: false,
            faxRequiredMessage: 'msg_faxRequired',
            incompleteMessage: 'msg_pharmacyIncomplete',
            refusedMessage: 'msg_pharmacyRefused',
        })}});
        const savePharmacy = () => handlers.click['rx.managePharmacy.save']();
        // With the shared helper blocked, the sanitizer can empty a nonempty fax control.
        fields.pharmacyFax.value = '\x7f';
        savePharmacy();
        assert.equal(posts.length, 0);
        assert.equal(confirmations, 0);
        assert.equal(focused, 'pharmacyFax');
        assert.ok(alerts.some(message => message.includes('msg_faxRequired')));
        fields.pharmacyFax.value = '604-555-0101 ext. 22';
        context.window.carlosPhoneInput = helper;
        accepted = false;
        savePharmacy();
        assert.equal(posts.length, 0);
        assert.equal(confirmations, 0);
        accepted = true;
        savePharmacy();
        assert.equal(confirmations, mode === 'edit' ? 1 : 0);
        assert.equal(posts.length, 1);
        assert.equal(posts[0].url, '/carlos/rx/' + (mode === 'edit' ? 'savePharmacy' : 'addPharmacy'));
        assert.ok(new URLSearchParams(posts[0].payload).has('pharmacyFax'));
        const errors = {pharmacyPhone2: '<localized reason>', pharmacyFax: 'second reason'};
        const settings = {url: posts[0].url};
        for (const available of [true, false]) {
            if (!available) delete context.window.carlosPhoneInput;
            const refusal = {status: 400, responseJSON: {success: false, errors}};
            doc.ajaxError(null, refusal, settings);
            if (lastFail) lastFail(refusal);
            assert.equal(controls.pharmacyPhone2Error.textContent, errors.pharmacyPhone2);
            assert.equal(controls.pharmacyFaxError.textContent, errors.pharmacyFax);
            assert.equal(fields.pharmacyPhone2.getAttribute('aria-invalid'), 'true');
            assert.equal(fields.pharmacyFax.getAttribute('aria-invalid'), 'true');
            assert.equal(focused, 'pharmacyPhone2');
            assert.ok(fields.pharmacyFax.value === '604-555-0101 ext. 22');

            fields.pharmacyPhone2.value = '604-555-0102';
            fields.pharmacyPhone2.dispatchEvent(new Event('input'));
            assert.equal(controls.pharmacyPhone2Error.textContent, '');
            assert.equal(fields.pharmacyPhone2.getAttribute('aria-invalid'), null);
            if (available) {
                accepted = false;
                savePharmacy();
                assert.equal(posts.length, 1);
                assert.equal(confirmations, mode === 'edit' ? 1 : 0);
                accepted = true;
            }
            assert.equal(controls.pharmacyFaxError.textContent, errors.pharmacyFax);
            assert.equal(fields.pharmacyFax.getAttribute('aria-invalid'), 'true');
            fields.pharmacyFax.dispatchEvent(new Event('input'));
            assert.equal(controls.pharmacyFaxError.textContent, '');
            assert.equal(fields.pharmacyFax.getAttribute('aria-invalid'), null);
        }
        // An unrelated address edit may still submit a nonempty, unchanged legacy fax.
        fields.pharmacyFax.value = 'legacy text';
        fields.pharmacyAddress.value = 'Edited address';
        savePharmacy();
        assert.equal(posts.length, 2);
        const retry = new URLSearchParams(posts[1].payload);
        assert.equal(retry.get('pharmacyAddress'), 'Edited address');
        assert.ok(retry.get('pharmacyFax') === fields.pharmacyFax.value);
        assert.equal(fields.pharmacyNotes.value, 'fixture');
    });
}
