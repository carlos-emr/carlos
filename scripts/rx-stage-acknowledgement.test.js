/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const js = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/rx/searchDrug.js'), 'utf8');
function between(start, end) {
    const from = js.indexOf(start);
    const to = js.indexOf(end, from);
    assert.ok(from >= 0 && to > from);
    return js.slice(from, to);
}
function fixture() {
    const requests = [];
    const alerts = [];
    const boxes = new Map([[11, {checked: true}], [22, {checked: true}]]);
    const win = {location: {href: 'https://example.test/carlos/rx/choosePatient'}};
    const context = {
        ctx: '/carlos', selectedReRxIDs: [11, 22],
        URL, window: win,
        document: {
            getElementById: id => {
                const match = /^reRxCheckBox_(\d+)$/.exec(id);
                return match ? boxes.get(Number(match[1])) || null : null;
            },
        },
        CarlosAjax: { updater(container, url, options) { requests.push({container, url, options}); } },
        removeReRxDrugId(drugId, onSuccess, onFailure) { requests.push({drugId, onSuccess, onFailure}); },
        beginInsertedCards() {},
        updateReRxStageConfirmBoxVisibility() {}, renderRxStage() {},
        reportRefusedRequest() { alerts.push('stage refused'); },
        reportRefusedRemoval() { alerts.push('removal refused'); },
    };
    win.CarlosAjax = context.CarlosAjax;
    win.selectedReRxIDs = context.selectedReRxIDs;
    vm.runInNewContext(between('    function cancelAndClearSelection(', '    function addDrugToReRxListInSession('), context);
    return {requests, alerts, boxes, context};
}
for (const status of [0, 403, 409, 500]) {
    test(`refused staging (${status}) retains pending selections and does not insert the error response`, () => {
        const f = fixture();
        f.context.stageSelectedReRxMedications();
        const request = f.requests[0];
        assert.equal(request.container.success, 'rxText');
        assert.equal(request.container.failure, undefined);
        assert.match(request.options.parameters, /drugIds=11%2C22/);
        request.options.onFailure({status});
        request.options.onComplete({status});
        assert.deepEqual(Array.from(f.context.window.selectedReRxIDs), [11, 22]);
        assert.deepEqual(f.alerts, ['stage refused']);
        f.context.stageSelectedReRxMedications();
        const accepted = {status: 200, responseURL: 'https://example.test/carlos/rx/rePrescribeSelected?demographicNo=42', responseText: '<fieldset></fieldset>'};
        f.requests[1].options.onSuccess(accepted);
        f.requests[1].options.onComplete(accepted);
        assert.deepEqual(Array.from(f.context.window.selectedReRxIDs), []);
    });
}
test('cancel retains refused selections and save does not proceed after a partial cancellation', () => {
    const f = fixture();
    let saved = 0;
    f.context.cancelAndClearSelection(() => saved++);
    assert.equal(f.boxes.get(11).checked, true);
    f.requests[0].onSuccess();
    f.requests[1].onFailure();
    assert.equal(saved, 0);
    assert.equal(f.boxes.get(11).checked, false);
    assert.equal(f.boxes.get(22).checked, true);
    assert.deepEqual(Array.from(f.context.window.selectedReRxIDs), [22]);
    f.context.cancelAndClearSelection(() => saved++);
    f.requests[2].onSuccess();
    assert.equal(saved, 1);
    assert.deepEqual(Array.from(f.context.window.selectedReRxIDs), []);
});

for (const [url, body] of [
    ['https://example.test/carlos/login', '<html>login</html>'],
    ['https://other.test/carlos/rx/rePrescribeSelected', '<fieldset></fieldset>'],
    ['https://example.test/carlos/rx/rePrescribeSelected', '<!doctype html><html>error</html>'],
]) {
    test(`successful error or redirected staging response retains selection: ${url}`, () => {
        const f = fixture();
        f.context.stageSelectedReRxMedications();
        const response = {status: 200, responseURL: url, responseText: body};
        f.requests[0].options.onSuccess(response);
        assert.equal(response.responseText, null, 'updater must receive no login/error HTML to insert');
        f.requests[0].options.onComplete(response);
        assert.deepEqual(Array.from(f.context.window.selectedReRxIDs), [11, 22]);
        assert.deepEqual(f.alerts, ['stage refused']);
    });
}
