/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const read = file => fs.readFileSync(path.join(__dirname, '../src/main/webapp', file), 'utf8');
const page = read('WEB-INF/jsp/carlosrx/SearchDrug3.jsp');
const list = read('WEB-INF/jsp/carlosrx/ListDrugs.jsp');

test('moving a medication only refreshes the saved profile and leaves staged prescriptions intact', () => {
    const requests = [];
    let refreshes = 0;
    let refusals = 0;
    const context = {
        CarlosAjax: {request: (url, options) => requests.push({url, ...options})},
        resetStash() { assert.fail('reordering must not discard drafts'); },
        refreshDrugProfile() { refreshes++; },
        reportRefusedRequest() { refusals++; }
    };
    vm.runInNewContext(page.slice(page.indexOf('function moveDrug('), page.indexOf('function showPreviousPrints(')), context);
    for (const direction of ['up', 'down']) {
        context.moveDrug(direction, 12, 42, 13);
        const request = requests.shift();
        assert.ok(request.url.endsWith('/carlosrx/reorderDrug'));
        assert.equal(request.method, 'post');
        assert.deepEqual({...request.parameters}, {method: 'update', direction, drugId: 12, swapDrugId: 42, demographicNo: 13});
        request.onSuccess({responseText: 'ok\n'});
        assert.equal(requests.length, 0);
    }
    context.moveDrug('up', 12, 42, 13);
    requests.shift().onFailure({status: 409});
    context.moveDrug('down', 12, 42, 13);
    requests.shift().onSuccess({responseText: '<html>Expired session</html>'});
    assert.equal(refreshes, 2);
    assert.equal(refusals, 2);
});

test('manual reordering uses neighboring rows in the filtered position order', () => {
    assert.doesNotMatch(list, /START_DATE_COMPARATOR/);
    assert.match(list, /prescriptDrugs\.removeIf\([\s\S]+?for \(int x = 0; x < prescriptDrugs\.size\(\)/);
    assert.match(list, /moveDrug\('down',.*prescriptDrugs\.get\(x\+1\)\.getId\(\)/);
    assert.match(list, /moveDrug\('up',.*prescriptDrugs\.get\(x-1\)\.getId\(\)/);
    assert.match(list, /current\.getPosition\(\) != null && neighbor\.getPosition\(\) != null/);
    assert.match(read('carlosrx/workspace.css'), /:has\(\.sortarrow\[sortdir\]\) \.rx-reorder button \{ display: none/);
});

test('the combined profile renders external prescriptions only once so each Hide CPP control has one target', () => {
    const loader = require('../src/main/webapp/carlosrx/js/rx-profile-loader.js');
    const locations = [];
    loader.create({
        url: '/carlosrx/ViewListDrugs', demographicNo: '13', loading() {},
        updater(container, url, options) {
            locations.push(new URL(url, 'https://example.test').searchParams.get('drugLocation'));
            options.onComplete({status: 200});
        }
    }).select('combined');
    assert.deepEqual(locations, ['internal', 'internal', 'internal', 'external']);
    assert.match(list, /"internal".equals\(location\) && drug.isExternal\(\)/);
    assert.match(list, /"external".equals\(location\) && !drug.isExternal\(\)/);
});
