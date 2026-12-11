/* SPDX-License-Identifier: GPL-2.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const dir = path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/rx');
for (const name of ['ManagePharmacy2.jsp', 'SelectPharmacy2.jsp']) {
    const source = fs.readFileSync(path.join(dir, name), 'utf8');
    const start = source.indexOf('function reportPharmacyFailure(');
    const end = source.indexOf('jQuery(document).ajaxError(reportPharmacyFailure);', start);
    const code = source.slice(start, end)
        .replace('${carlos:forJavaScript(msg_pharmacyIncomplete)}', 'review pharmacies before retrying')
        .replace('${carlos:forJavaScript(msg_pharmacyRefused)}', 'request refused');
    test(`${name} explains failed writes and releases its spinner without reloading`, () => {
        const alerts = [];
        let released = 0;
        const context = {alert: message => alerts.push(message), HideSpin() {released++;}};
        vm.runInNewContext(code, context);
        context.reportPharmacyFailure(null, {status: 500, responseJSON: {error: 'INCOMPLETE_PHARMACY_UPDATE'}},
            {url: '/carlos/rx/managePharmacy?method=setPreferred'});
        context.reportPharmacyFailure(null, {status: 403}, {url: '/carlos/rx/managePharmacy?method=save'});
        context.reportPharmacyFailure(null, {status: 500}, {url: '/unrelated'});
        assert.deepEqual(alerts, ['review pharmacies before retrying', 'request refused']);
        assert.equal(released, 2);
    });
}
test('discontinuation failure keeps the dialog and explains partial persistence instead of signalling success', () => {
    const source = fs.readFileSync(path.join(dir, 'SearchDrug3.jsp'), 'utf8');
    const start = source.indexOf('function Discontinue2(');
    const code = source.slice(start, source.indexOf('//represcribe long term meds', start))
        .replace(/<%[\s\S]*?%>/g, '42');
    const requests = [];
    const alerts = [];
    const context = {
        ctx: '/carlos', CarlosAjax: {request(url, options) { requests.push(options); }},
        alert: message => alerts.push(message), reportRefusedRequest() {alerts.push('request refused');},
        document: { getElementById() {assert.fail('failure must not hide the dialog or mark the drug discontinued');}},
    };
    vm.runInNewContext(code, context);
    context.Discontinue2('42', 'allergy', 'owned note', 'drug');
    // The discontinue and its chart note commit together: a failed or stale request saved nothing.
    requests[0].onFailure({status: 500, responseJSON: {error: 'RX_DISCONTINUE_FAILED'}});
    requests[0].onFailure({status: 409});
    requests[0].onFailure({status: 403});
    requests[0].onSuccess({status: 200, responseText: '<html>login</html>'});
    requests[0].onSuccess({status: 200, responseText: '{"id":99}'});
    assert.deepEqual(alerts, ['request refused', 'request refused', 'request refused', 'request refused',
        'request refused']);
});

test('stale discontinuation shows the reload message while keeping the form and typed comment', () => {
    const source = fs.readFileSync(path.join(dir, 'SearchDrug3.jsp'), 'utf8');
    const start = source.indexOf('function Discontinue2(');
    const code = source.slice(start, source.indexOf('//represcribe long term meds', start))
        .replace(/<%[\s\S]*?%>/g, '42');
    let request;
    const notice = {hidden: true};
    const context = {
        ctx: '/carlos', CarlosAjax: {request(url, options) { request = options; }},
        document: {getElementById(id) {
            assert.equal(id, 'discontinueChanged', 'The stale refusal must not alter the form or profile');
            return notice;
        }},
        reportRefusedRequest() {assert.fail('A stale conflict needs its specific message');},
    };
    vm.runInNewContext(code, context);
    context.Discontinue2('42', 'allergy', 'Keep my typed comment', 'drug');
    request.onFailure({status: 409, responseJSON: {error: 'STALE_RX_DISCONTINUE'}});
    assert.equal(notice.hidden, false);
});

test('a long-term status conflict reloads the chart version and other failures restore the checkbox', () => {
    const source = fs.readFileSync(path.join(dir, 'SearchDrug3.jsp'), 'utf8');
    const start = source.indexOf('function changeLt(');
    const code = source.slice(start, source.indexOf('function checkboxRevertStatus(', start));
    const checkbox = {checked: true, dataset: {version: '7'}};
    let request;
    let refreshes = 0;
    let reversions = 0;
    const warnings = [];
    const context = {
        ctx: '/carlos', confirm: () => true,
        jsMsg: {longTermConflict: 'Review the refreshed profile.'},
        alert(message) { warnings.push(message); },
        CarlosAjax: {request(url, options) { request = options; }},
        checkboxRevertStatus(element) { assert.equal(element, checkbox); reversions++; },
        refreshDrugProfile() { refreshes++; },
    };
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
