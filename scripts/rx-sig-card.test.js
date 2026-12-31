/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const RxSigCard = require('../src/main/webapp/share/javascript/rx-sig-card');

const root = path.join(__dirname, '..');
const scriptPath = path.join(root, 'src/main/webapp/share/javascript/rx-sig-card.js');
const scriptSource = fs.readFileSync(scriptPath, 'utf8');
const searchDrug = fs.readFileSync(path.join(root, 'src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp'), 'utf8');
const prescribe = fs.readFileSync(path.join(root, 'src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp'), 'utf8');

test('SearchDrug3.jsp links rx-sig-card.js with a matching SHA-384 integrity digest', () => {
    const expected = 'sha384-' + crypto.createHash('sha384').update(scriptSource, 'utf8').digest('base64');
    const match = searchDrug.match(
        /<script\b[^>]*src="[^"]*\/share\/javascript\/rx-sig-card\.js"[^>]*integrity="(sha384-[A-Za-z0-9+/=]+)"[^>]*>/
    );
    assert.ok(match, 'SearchDrug3.jsp must include share/javascript/rx-sig-card.js with an integrity attribute');
    assert.equal(match[1], expected, 'rx-sig-card.js SHA-384 integrity hash in SearchDrug3.jsp is out of date');
    assert.doesNotMatch(prescribe, /rx-sig-card\.js/,
        'prescribe.jsp must not load external rx-sig-card.js because CarlosAjax only evaluates inline card scripts');
});

test('SearchDrug3.jsp does not duplicate the extracted card calculation state machine inline', () => {
    for (const fn of [
        'function keepQuantityFocusedUntilSaveClick(',
        'function requestRxCalculation(',
        'function applyRxCalculation(',
        'function showRxCalculationState(',
        'function validRxCalculation(',
        'function retryRxCalculation(',
        'function isStaleRxCalculationConflict(',
    ]) {
        assert.equal(searchDrug.includes(fn), false, `${fn} should live in rx-sig-card.js, not inline in SearchDrug3.jsp`);
    }
});

test('rx-sig-card.js never writes raw HTML into DOM nodes', () => {
    assert.doesNotMatch(scriptSource, /\.(?:innerHTML|outerHTML)\b|insertAdjacentHTML\b|document\.write\b/);
});

test('prescribe.jsp places the calculation notice beside the quantity field with accessible labelling', () => {
    const qtyIndex = prescribe.indexOf('id="quantity_');
    const noticeIndex = prescribe.indexOf('id="rxCalculationStatus_');
    const medTermIndex = prescribe.indexOf('id="medTerm_');
    const instructionsIndex = prescribe.indexOf('id="instructions_');
    assert.ok(qtyIndex > 0 && noticeIndex > qtyIndex,
        'rxCalculationStatus_ should appear immediately after the quantity control');
    assert.ok(medTermIndex > noticeIndex,
        'rxCalculationStatus_ should sit between the quantity row and the long-term medication controls');
    assert.ok(instructionsIndex > 0 && instructionsIndex < qtyIndex);
    assert.match(prescribe, /<label id="labelQuantity_[\s\S]*?for="quantity_/);
    assert.match(prescribe, /id="quantity_[\s\S]*?aria-describedby="rxCalculationStatus_/);
    assert.match(prescribe, /<div class="rx-calculation-line"[^>]*min-height:\s*1lh/);
});

test('only literal, current English and French notice excerpts are highlighted as text', () => {
    const excerpt = "de\u0301but\tl’œil <b>";
    const input = { value: '1 drop ' + excerpt };
    const status = {
        dataset: { pending: 'Calculating' },
        set textContent(value) { this.nodes = [value]; },
        get textContent() { return this.nodes.map(node => node.textContent ?? node).join(''); },
        replaceChildren(...nodes) { this.nodes = nodes; },
    };
    const elements = { rxCalculationStatus_42: status, instructions_42: input };
    const api = RxSigCard.create({ document: {
        getElementById: id => elements[id],
        createElement: tag => ({ tag }),
    } });
    const card = { setAttribute() {}, removeAttribute() {} };
    for (const notice of [`“${excerpt}” was not understood.`, `Texte non compris : « ${excerpt} ».`]) {
        card._rxQuantityNotice = notice;
        api.showRxCalculationState(card, '42');
        assert.equal(status.textContent, notice);
        assert.deepEqual(status.nodes[1], { tag: 'mark', textContent: excerpt });
        assert.equal(input.value, '1 drop ' + excerpt);
    }
    input.value = '1 drop per eye';
    api.showRxCalculationState(card, '42');
    assert.deepEqual(status.nodes, [card._rxQuantityNotice]);
    card._rxCalculationPending = true;
    api.showRxCalculationState(card, '42');
    assert.deepEqual(status.nodes, ['Calculating']);
});

test('RxSigCard handles a server calculation JSON reply and clears stale notices when recalculated', () => {
    const elements = new Map();
    for (const id of ['saveButton', 'saveOnlyButton']) {
        elements.set(id, { disabled: false });
    }
    for (const prefix of ['set', 'instructions', 'quantity', 'cost', 'method', 'route', 'frequency',
        'minimum', 'maximum', 'duration', 'durationUnit', 'quantityStr', 'unitName', 'prn', 'prnVal']) {
        const attributes = new Map();
        elements.set(`${prefix}_42`, {
            id: `${prefix}_42`,
            value: '',
            textContent: '',
            style: {},
            dataset: {},
            attributes,
            setAttribute(k, v) { attributes.set(k, String(v)); },
            removeAttribute(k) { attributes.delete(k); },
        });
    }
    elements.set('draftRevision_42', { value: 'rev-1' });
    elements.set('calculationAck_42', { value: '0' });
    elements.set('rxCalculationStatus_42', { textContent: '', dataset: { pending: 'Calculating', failure: 'Failed' } });
    elements.set('rxCalculationRetry_42', { hidden: true });
    const card = elements.get('set_42');
    card.querySelector = () => elements.get('quantity_42');

    const requests = [];
    const priced = [];
    const env = {
        ctx: '/carlos',
        crypto: crypto.webcrypto,
        encodeURIComponent,
        document: { getElementById: id => elements.get(id) },
        CarlosAjax: { request(url, options) { requests.push({ url, options }); } },
        refreshDrugPrice(rand, qty) { priced.push({ rand, qty }); },
        clearDrugPrice() {},
        showRxLookupError() {},
    };
    const api = RxSigCard.create(env);

    elements.get('instructions_42').value = 'Take 1 tab PO BID x 10 days';
    assert.equal(api.parseIntr(elements.get('instructions_42')), true);
    assert.equal(requests.length, 1);
    const params = new URLSearchParams(requests[0].options.parameters);
    assert.equal(params.get('calculationSequence'), '1');
    assert.equal(params.get('draftRevision'), 'rev-1');

    requests[0].options.onSuccess({
        responseText: JSON.stringify({
            calculationSequence: 1,
            method: 'Take',
            route: 'PO',
            takeMin: 1,
            takeMax: 1,
            frequency: 'BID',
            duration: '10',
            durationUnit: 'D',
            calQuantity: '20',
            priceQuantity: '20',
            unitName: 'tab',
            prn: false,
            policyViolations: [],
            quantityNotice: '',
            clearCalculatedQuantity: false,
        }),
    });

    assert.equal(elements.get('quantity_42').value, '20 tab');
    assert.equal(elements.get('quantityStr_42').textContent, '20');
    assert.equal(elements.get('unitName_42').textContent, 'tab');
    assert.equal(String(elements.get('calculationAck_42').value), '1');
    assert.equal(elements.get('rxCalculationStatus_42').textContent, '');
    assert.deepEqual(priced, [{ rand: '42', qty: '20' }]);
    assert.equal(RxSigCard.formatPlainDose(1e-7), '0.0000001');

    // Synchronous failure returns false so callers do not chain follow-up quantity requests.
    env.CarlosAjax = { request(_url, options) { options.onFailure({ status: 503 }); } };
    const failingApi = RxSigCard.create(env);
    assert.equal(failingApi.parseIntr(elements.get('instructions_42'), true), false);
});

test('both editors load the shared calculation handlers and submit only to their own workspace', () => {
    const vm = require('node:vm');
    const modern = fs.readFileSync(path.join(root, 'src/main/webapp/WEB-INF/jsp/carlosrx/SearchDrug.jsp'), 'utf8');
    const expected = 'sha384-' + crypto.createHash('sha384').update(scriptSource, 'utf8').digest('base64');
    for (const [workspace, source] of [['rx', searchDrug], ['carlosrx', modern]]) {
        const route = source.match(/<c:set var="rxActionPath" value="(rx|carlosrx)"\/>/)[1];
        assert.equal(route, workspace);
        const tags = source.match(/<script\b[^>]*src="[^"]*\/share\/javascript\/rx-sig-card\.js"[^>]*>/g);
        assert.equal(tags.length, 1);
        assert.ok(tags[0].includes('integrity="' + expected + '"'));
        assert.ok(tags[0].includes('data-rx-action-path="${carlos:forHtmlAttribute(rxActionPath)}"'));
        const card = {setAttribute() {}, removeAttribute() {}};
        const document = {
            currentScript: {dataset: {rxActionPath: route}},
            getElementById: id => id === 'set_42' ? card : null,
        };
        const requests = [];
        const window = {ctx: '/clinic', document, crypto: crypto.webcrypto,
            CarlosAjax: {request(url, options) { requests.push({url, options}); }}};
        vm.runInNewContext(scriptSource, {window, document});
        document.currentScript = null;
        window.updateQty({id: 'quantity_42', value: '10'});
        window.parseIntr({id: 'instructions_42', value: 'Take 1 daily'});
        assert.deepEqual(requests.map(request => request.url),
            ['/clinic/' + workspace + '/writeScriptUpdateQuantity',
                '/clinic/' + workspace + '/writeScriptParseInstructions']);
        assert.equal(requests[0].options.failureTimeoutMs, 15000);
        assert.equal(requests[1].options.synchronous, true);
    }
});
