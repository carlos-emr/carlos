/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const RxSigCard = require('../src/main/webapp/share/javascript/rx-sig-card');

const jsp = require('./lib/read-rx-card-page')('src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp', 'utf8');
const searchDrugJs = fs.readFileSync('src/main/webapp/js/rx/searchDrug.js', 'utf8');
const modernSearchDrugJs = fs.readFileSync('src/main/webapp/js/carlosrx/searchDrug.js', 'utf8');
const prescribeCardsJs = fs.readFileSync('src/main/webapp/js/rx/prescribeCards.js', 'utf8');

function fixture() {
  const elements = new Map();
  for (const id of ['saveButton', 'saveOnlyButton']) elements.set(id, { disabled: false });
  for (const card of ['11', '22']) {
    for (const prefix of ['set', 'instructions', 'quantity', 'cost', 'method', 'route', 'frequency',
      'minimum', 'maximum', 'duration', 'durationUnit', 'quantityStr', 'unitName', 'prn', 'prnVal']) {
      const id = `${prefix}_${card}`;
      // The page clears a refused dose's aria-invalid flag when the server recalculates it.
      const attributes = new Map();
      elements.set(id, {
        id, value: '', textContent: '', attributes, style: {}, dataset: {},
        setAttribute(name, value) { attributes.set(name, String(value)); },
        removeAttribute(name) { attributes.delete(name); },
      });
    }
    elements.set('draftRevision_' + card, { value: 'current-draft' });
    elements.set('calculationAck_' + card, { value: '0' });
    elements.set('rxCalculationStatus_' + card, { dataset: { failure: 'Retry calculation', pending: 'Calculating' } });
    elements.set('rxCalculationRetry_' + card, { hidden: true });
  }
  const requests = [];
  const quotes = [];
  const failures = [];
  const context = {
    ctx: '/carlos', crypto: require('node:crypto').webcrypto, encodeURIComponent, alert() {},
    jsMsg: { quantityUpdateFailed: 'Could not update the quantity. Try again.' },
    refreshDrugPrice(card, quantity) { quotes.push({ card, quantity }); },
    clearDrugPrice(id) {
      const panel = elements.get(id);
      panel.textContent = '';
      return panel;
    },
    showRxLookupError(panel, message, status) { failures.push({ id: panel.id, message, status }); },
    document: { getElementById: id => elements.get(id) },
    CarlosAjax: { request(url, options) { requests.push({ url, options }); } },
  };
  Object.assign(context, RxSigCard.create(context));
  const reply = (request, values) => request.options.onSuccess({ responseText: JSON.stringify({
    calculationSequence: Number(new URLSearchParams(request.options.parameters).get('calculationSequence')),
    method: 'tab', route: 'PO', takeMin: 1, takeMax: 1, frequency: 'BID', duration: '14',
    durationUnit: 'D', calQuantity: '28', priceQuantity: '28', unitName: null, prn: false,
    policyViolations: [], quantityNotice: '', ...values,
  }) });
  return { context, elements, requests, quotes, failures, reply,
    field: (prefix, card = '11') => elements.get(`${prefix}_${card}`) };
}

test('tabbing past an untouched renewal quantity preserves its exemption until a real edit', () => {
  const f = fixture();
  const quantity = f.field('quantity');
  quantity.value = quantity.defaultValue = '14';
  f.field('instructions').value = '1 drop OD x 7 days';
  f.field('set').dataset.unchangedRenewal = 'true';
  const cardJsp = fs.readFileSync('src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp', 'utf8');
  const cardAssembler = fs.readFileSync('src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxPrescribeViewModelAssembler.java', 'utf8');
  assert.match(cardJsp, /data-unchanged-renewal="\$\{carlos:forHtmlAttribute\(card\.unchangedIssuedRenewal\)\}"/);
  assert.match(cardAssembler, /rx\.isUnchangedIssuedRenewal\(\)/);
  assert.match(cardJsp, /data-on-blur="rx-card\.quantity-blur"/);
  assert.match(prescribeCardsJs, /'rx-card\.quantity-blur':[\s\S]*?window\.commitRxQuantityOnBlur\(control,\s*event\.relatedTarget\);/);

  f.context.commitRxQuantityOnBlur(quantity, {id: 'repeats_11'});
  f.context.commitRxQuantityOnBlur(quantity, {id: 'saveButton'});
  assert.equal(f.requests.length, 0);
  assert.equal(f.field('calculationAck').value, '0');

  // Retyping the original value still claims the quantity and triggers the clinical checks.
  f.context.markRxQuantityInput(quantity);
  f.context.commitRxQuantityOnBlur(quantity, {id: 'saveButton'});
  assert.equal(f.requests.length, 1);
  assert.equal(f.requests[0].options.synchronous, true);
  assert.equal(new URLSearchParams(f.requests[0].options.parameters).get('quantityTyped'), 'true');
  f.reply(f.requests[0], {policyViolations: ['Clarify OD']});
  assert.equal(f.field('calculationAck').value, '1');
  assert.ok(f.field('set').attributes.has('data-calculation-blocked'));
});

test('a direct prescription Save keeps its click target and completes the quantity calculation before validation', () => {
  const f = fixture();
  let quantityFocused = true;
  f.context.document.activeElement = { matches: () => quantityFocused };
  let prevented = 0;
  const pointer = {isPrimary: true, button: 0, preventDefault() { prevented++; }};
  f.context.keepQuantityFocusedUntilSaveClick(pointer);
  f.context.keepQuantityFocusedUntilSaveClick({...pointer, button: 2});
  f.context.keepQuantityFocusedUntilSaveClick({...pointer, isPrimary: false});
  quantityFocused = false;
  f.context.keepQuantityFocusedUntilSaveClick(pointer);
  assert.equal(prevented, 1);
  for (const id of ['saveOnlyButton', 'saveButton', 'otherField']) {
    f.context.updateQty(f.field('quantity'), {id});
    const request = f.requests.at(-1);
    assert.equal(request.options.synchronous, id !== 'otherField');
    if (id === 'saveOnlyButton') {
      request.options.onFailure({status: 409});
      assert.ok(f.field('set').attributes.has('data-calculation-blocked'));
    } else {
      f.reply(request);
      assert.equal(f.field('set').attributes.has('data-calculation-blocked'), false);
    }
  }
});

for (const action of ['parseIntr', 'updateQty']) {
  test(action + ' displays and records the server-calculated dose in plain notation', () => {
    const f = fixture();
    f.field('minimum').dataset.storedDose = '1';
    f.context[action](f.field(action === 'parseIntr' ? 'instructions' : 'quantity'));
    f.reply(f.requests[0], { takeMin: 0.0009765625, takeMax: null });
    assert.equal(f.field('minimum').dataset.storedDose, '0.0009765625');
    assert.equal(f.field('minimum').value, '0.0009765625');
    assert.equal(f.field('maximum').dataset.storedDose, '');
    f.context[action](f.field(action === 'parseIntr' ? 'instructions' : 'quantity'));
    f.reply(f.requests[1], { takeMin: 1e-10 });
    assert.equal(f.field('minimum').dataset.storedDose, '0.0000000001');
    assert.equal(f.field('minimum').value, '0.0000000001');
  });
}

test('a delayed staging quantity response cannot erase newer parsed directions (#5183)', () => {
  const f = fixture();
  f.field('prn').style.textDecoration = 'line-through';
  f.field('minimum').setAttribute('aria-invalid', 'true');
  f.context.updateQty(f.field('quantity'));
  f.field('instructions').value = '1 tab PO BID x 14 days';
  f.context.parseIntr(f.field('instructions'));
  f.reply(f.requests[1]);
  assert.equal(f.field('prn').style.textDecoration, 'none');
  f.reply(f.requests[0], { frequency: '', duration: '', calQuantity: '' });
  assert.equal(f.field('frequency').value, 'BID');
  assert.equal(f.field('duration').value, '14');
  assert.equal(f.field('quantityStr').textContent, '28');
  assert.equal(f.field('quantity').value, '28');
  assert.equal(f.field('minimum').attributes.has('aria-invalid'), false);
  assert.deepEqual(f.quotes, [{ card: '11', quantity: '28' }]);
});

test('retry keeps the last observed sequence and requires reopening on a stale refill edit', () => {
  const f = fixture();
  const otherWindow = fixture();
  f.context.updateQty(f.field('quantity'));
  f.requests[0].options.onFailure({status: 503});
  f.context.retryRxCalculation({closest: () => f.field('set')});
  otherWindow.context.updateQty(otherWindow.field('quantity'));

  const original = new URLSearchParams(f.requests[0].options.parameters);
  const retry = new URLSearchParams(f.requests[1].options.parameters);
  const other = new URLSearchParams(otherWindow.requests[0].options.parameters);
  assert.equal(retry.get('calculationAck'), '0');
  assert.equal(retry.get('calculationSequence'), '2');
  assert.equal(retry.get('calculationWindow'), original.get('calculationWindow'));
  assert.notEqual(retry.get('calculationWindow'), other.get('calculationWindow'));

  f.requests[1].options.onFailure({status: 409, responseJSON: {error: 'STALE_RX_STASH'}});
  assert.equal(f.field('set').attributes.get('data-calculation-blocked'), 'true');
  assert.equal(f.elements.get('rxCalculationRetry_11').hidden, true);
  assert.equal(f.field('calculationAck').value, '0');
});

test('a confirmed parsed quantity clears a failed quantity edit only while that edit is current', () => {
  for (const [returned, edit, accepted] of [['30', null, true], ['0', null, false], ['', null, false], ['30', '42', false]]) {
    const f = fixture();
    const quantity = f.field('quantity');
    f.field('set').querySelector = selector => selector === '#quantity_11' ? quantity : null;
    quantity.value = '24';
    f.context.updateQty(quantity);
    f.requests[0].options.onFailure({status: 503});
    f.context.parseIntr(f.field('instructions'));
    if (edit !== null) quantity.value = edit;
    f.reply(f.requests[1], {calQuantity: returned, unitName: 'tablets'});
    assert.equal(f.field('set').attributes.has('data-calculation-blocked'), !accepted);
    assert.equal(quantity.value, accepted ? '30 tablets' : (edit || '24'));
  }
});

test('the latest quantity calculation updates its card and does not invalidate another card', () => {
  const f = fixture();
  f.context.updateQty(f.field('quantity'));
  f.context.updateQty(f.field('quantity', '22'));
  f.context.updateQty(f.field('quantity'));
  f.reply(f.requests[2], { duration: '7', calQuantity: '14', priceQuantity: '14' });
  f.reply(f.requests[1], { frequency: 'OD', duration: '30', calQuantity: '30', priceQuantity: '30' });
  f.reply(f.requests[0]);
  assert.equal(f.field('duration').value, '7');
  assert.equal(f.field('quantityStr').textContent, '14');
  assert.equal(f.field('frequency', '22').value, 'OD');
  assert.equal(f.field('duration', '22').value, '30');
  assert.deepEqual(f.quotes, [{ card: '11', quantity: '14' }, { card: '22', quantity: '30' }]);
});

test('a quantity calculation completed during a subsequent edit cannot quote the previous value', () => {
  const f = fixture();
  f.field('quantity').value = '30 tabs';
  f.context.updateQty(f.field('quantity'));
  f.field('quantity').value = '30 days';
  f.reply(f.requests[0], { calQuantity: '30', priceQuantity: '30' });
  assert.deepEqual(f.quotes, []);
  f.context.updateQty(f.field('quantity'));
  f.reply(f.requests[1], { calQuantity: '30', priceQuantity: null, unitName: 'days' });
  assert.deepEqual(f.quotes, [{ card: '11', quantity: null }]);
});

test('a failed or malformed quantity update reports an error on its card without quoting a price', () => {
  const f = fixture();
  f.context.updateQty(f.field('quantity'));
  f.requests[0].options.onFailure({ status: 500 });
  for (const responseText of ['<html>', 'null', '{}', '{"calQuantity":"30"}']) {
    f.context.updateQty(f.field('quantity', '22'));
    f.requests.at(-1).options.onSuccess({ responseText });
  }
  const message = f.context.jsMsg.quantityUpdateFailed;
  assert.deepEqual(f.failures, [
    { id: 'cost_11', message, status: 500 },
    ...Array.from({ length: 4 }, () => ({ id: 'cost_22', message, status: undefined })),
  ]);
  assert.deepEqual(f.quotes, []);
});

test('a failed update is ignored after a newer request, edit, or card replacement', () => {
  const f = fixture();
  f.context.updateQty(f.field('quantity'));
  f.context.updateQty(f.field('quantity'));
  f.requests[0].options.onFailure({ status: 500 });
  f.field('quantity').value = '30 days';
  f.requests[1].options.onFailure({ status: 500 });
  f.context.updateQty(f.field('quantity'));
  f.elements.set('set_11', {});
  f.requests[2].options.onFailure({ status: 500 });
  assert.deepEqual(f.failures, []);
});

test('a response for a discarded card cannot change a replacement with the same id', () => {
  const f = fixture();
  f.field('prn').style.textDecoration = 'line-through';
  f.field('minimum').setAttribute('aria-invalid', 'true');
  f.context.updateQty(f.field('quantity'));
  f.elements.set('set_11', {});
  f.reply(f.requests[0]);
  assert.equal(f.field('frequency').value, '');
  assert.equal(f.field('minimum').attributes.get('aria-invalid'), 'true');
});

test('HTTP and malformed success failures block only the affected card until retry', () => {
  const f = fixture();
  f.field('instructions').value = 'Keep this text on failure';
  f.context.parseIntr(f.field('instructions'));
  f.requests[0].options.onSuccess({responseText: '{}'});
  assert.equal(f.field('set').attributes.get('data-calculation-blocked'), 'true');
  assert.match(f.elements.get('rxCalculationStatus_11').textContent, /Retry/);
  assert.equal(f.field('instructions').value, 'Keep this text on failure');
  f.context.updateQty(f.field('quantity', '22'));
  f.reply(f.requests[1]);
  assert.equal(f.field('set').attributes.get('data-calculation-blocked'), 'true');
  assert.equal(f.field('set', '22').attributes.has('data-calculation-blocked'), false);
  f.context.parseIntr(f.field('instructions'));
  f.requests[2].options.onFailure({status: 500});
  assert.equal(f.field('set').attributes.get('data-calculation-blocked'), 'true');
  f.context.parseIntr(f.field('instructions'));
  f.reply(f.requests[3]);
  assert.equal(f.field('set').attributes.has('data-calculation-blocked'), false);
});

test('an omitted or malformed dose bound blocks calculation without replacing the displayed dose', () => {
  for (const field of ['takeMin', 'takeMax']) {
    for (const value of [undefined, 'unknown']) {
      const f = fixture();
      f.field('minimum').value = '0.5';
      f.context.updateQty(f.field('quantity'));
      f.reply(f.requests[0], {[field]: value});
      assert.equal(f.field('set').attributes.get('data-calculation-blocked'), 'true');
      assert.equal(f.field('minimum').value, '0.5');
    }
  }
});

test('a parseIntr reply with calQuantity 0 keeps the displayed quantity and unit unchanged', () => {
  const f = fixture();
  f.field('quantity').value = '200';
  f.field('quantityStr').textContent = '200';
  f.field('unitName').textContent = 'mL';
  f.field('instructions').value = '20mg/ml';
  f.context.parseIntr(f.field('instructions'));
  f.reply(f.requests[0], { calQuantity: '0', priceQuantity: null, unitName: null });
  assert.equal(f.field('quantity').value, '200');
  assert.equal(f.field('quantityStr').textContent, '200');
  assert.equal(f.field('unitName').textContent, 'mL');
  assert.deepEqual(f.quotes, []);
});

test('calculated small takeMin/takeMax values format as plain decimals accepted by isDoseAmount', () => {
  const f = fixture();
  const RxInputValidation = require('../src/main/webapp/share/javascript/rx-input-validation.js');
  f.context.updateQty(f.field('quantity'));
  f.reply(f.requests[0], { takeMin: 0.0000001, takeMax: 0.00000025 });
  assert.equal(f.field('minimum').value, '0.0000001');
  assert.equal(f.field('maximum').value, '0.00000025');
  assert.equal(RxInputValidation.isDoseAmount(f.field('minimum').value), true);
  assert.equal(RxInputValidation.isDoseAmount(f.field('maximum').value), true);
});

test('a returning calculation does not overwrite an inline dose edited after the request started', () => {
  const f = fixture();
  f.context.updateQty(f.field('quantity'));
  f.field('maximum').value = '2';
  f.context.RxInputValidation = {showDoseNotation() {}};
  f.context.markRxDoseInput(f.field('maximum'));
  f.field('maximum').setAttribute('aria-invalid', 'true');
  f.reply(f.requests[0], { takeMin: 0.5, takeMax: 1, duration: '30' });
  assert.equal(f.field('minimum').value, '0.5');
  assert.equal(f.field('maximum').value, '2');
  assert.equal(f.field('maximum').attributes.get('aria-invalid'), 'true');
});

test('a quantity response preserves a duration being typed before blur and keeps the card blocked', () => {
  const f = fixtureWithInlineEdits((page, options) => {
    const sent = new URLSearchParams(options.parameters);
    assert.equal(sent.get('elementId'), 'duration_11');
    assert.equal(sent.get('propertyValue'), '7');
    assert.equal(sent.get('calculationAck'), '1');
    options.onSuccess({responseJSON: {calculationSequence: 2}});
  });
  f.context.updateQty(f.field('quantity'));
  const duration = f.field('duration');
  duration.value = '7';
  const template = fs.readFileSync('src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp', 'utf8');
  const durationTag = template.match(/<[^>]*id="duration_[\s\S]*?data-on-blur=[^>]*>/s)?.[0];
  assert.ok(durationTag);
  assert.match(durationTag, /data-on-input="rx-card\.text-input"/);
  assert.match(prescribeCardsJs, /'rx-card\.text-input':[\s\S]*?window\.markRxTextInput\(control\);/);
  f.context.markRxTextInput(duration);
  f.reply(f.requests[0], {duration: '14'});
  assert.equal(duration.value, '7');
  assert.equal(f.field('set').attributes.get('data-calculation-blocked'), 'true');
  assert.equal(f.field('frequency').value, 'BID');
  assert.equal(f.requests.length, 1);
  f.context.updateProperty(duration.id);
  assert.equal(f.requests.length, 3);
  f.reply(f.requests[2], {duration: '7'});
  assert.equal(duration.value, '7');
  assert.equal(f.field('set').attributes.has('data-calculation-blocked'), false);
  assert.equal(String(f.elements.get('calculationAck_11').value), '3');
});

test('a 409 STALE_RX_STASH calculation conflict offers Reopen instead of Retry', () => {
  const f = fixture();
  f.elements.get('rxCalculationStatus_11').dataset.conflict = 'Draft changed in another window';
  f.elements.set('rxCalculationReopen_11', { hidden: true });
  f.context.updateQty(f.field('quantity'));
  f.requests[0].options.onFailure({ status: 409, responseText: JSON.stringify({ error: 'STALE_RX_STASH' }) });
  assert.equal(f.field('set').attributes.get('data-calculation-blocked'), 'true');
  assert.equal(f.elements.get('rxCalculationStatus_11').textContent, 'Draft changed in another window');
  assert.equal(f.elements.get('rxCalculationRetry_11').hidden, true);
  assert.equal(f.elements.get('rxCalculationReopen_11').hidden, false);
});

test('a returning calculation acknowledges its version but keeps Save blocked during inline reconciliation', () => {
  const f = fixture();
  f.elements.set('calculationAck_11', { value: '0' });
  f.context.updateQty(f.field('quantity'));
  f.field('set')._rxNeedsReconciliation = true;
  f.field('set')._rxPropertyVersions = { maximum: 1 };
  f.field('maximum').value = '2';
  f.reply(f.requests[0], { takeMax: 1, duration: '30' });
  assert.equal(f.field('maximum').value, '2');
  assert.equal(f.elements.get('calculationAck_11').value, '1');
  assert.equal(f.field('set').attributes.get('data-calculation-blocked'), 'true');
});


test('editing a conflicted quantity cannot silently bypass the reopen requirement', () => {
  const f = fixture();
  f.context.updateQty(f.field('quantity'));
  f.requests[0].options.onFailure({status: 409, responseJSON: {error: 'STALE_RX_STASH'}});
  f.field('quantity').value = '31';
  assert.equal(f.context.updateQty(f.field('quantity')), false);
  assert.equal(f.requests.length, 1);
  assert.equal(f.field('set').attributes.get('data-calculation-blocked'), 'true');
});

test('pending inline edits resume only after calculation fields and acknowledgement are applied', () => {
  const f = fixture();
  const ack = {value: '0'};
  f.elements.set('calculationAck_11', ack);
  f.context.updateQty(f.field('quantity'));
  const resumed = [];
  f.field('set')._rxNeedsReconciliation = true;
  f.field('set')._rxPendingPropertyEdits = {route: () => resumed.push([ack.value, f.field('duration').value])};
  f.reply(f.requests[0], {duration: '90'});
  assert.deepEqual(resumed, [['1', '90']]);
});

test('overlapping calculations preserve queued inline edits instead of overwriting them before resume', () => {
  const f = fixture();
  const ack = {value: '0'};
  f.elements.set('calculationAck_11', ack);
  f.context.updateQty(f.field('quantity'));
  f.field('maximum').value = '2';
  f.field('set')._rxPropertyVersions = {maximum: 1};
  f.field('set')._rxNeedsReconciliation = true;
  const postedValues = [];
  f.field('set')._rxPendingPropertyEdits = {maximum_11: () => postedValues.push(f.field('maximum').value)};
  // Second calculation starts while the inline edit is still queued and unsent.
  f.context.updateQty(f.field('quantity'));
  f.reply(f.requests[1], {takeMax: 1, duration: '30'});
  assert.equal(f.field('maximum').value, '2');
  assert.deepEqual(postedValues, ['2']);
});

test('a calculation failure with a queued inline edit keeps Retry visible so reconciliation can recover', () => {
  const f = fixture();
  f.context.updateQty(f.field('quantity'));
  f.field('maximum').value = '2';
  f.field('set')._rxPropertyVersions = {maximum: 1};
  f.field('set')._rxNeedsReconciliation = true;
  const resumed = [];
  f.field('set')._rxPendingPropertyEdits = {maximum_11: () => resumed.push(f.field('maximum').value)};
  f.requests[0].options.onFailure({status: 500});
  assert.equal(f.field('set').attributes.get('data-calculation-blocked'), 'true');
  assert.equal(f.elements.get('rxCalculationRetry_11').hidden, false);
  f.context.retryRxCalculation({closest: () => f.field('set')});
  assert.equal(f.elements.get('rxCalculationRetry_11').hidden, true);
  f.reply(f.requests[1], {takeMax: 1});
  assert.equal(f.field('maximum').value, '2');
  assert.deepEqual(resumed, ['2']);
});

test('server recalculation refreshes the ISMP dose-notation advisory when minimum and maximum change', () => {
  const f = fixture();
  const RxInputValidation = require('../src/main/webapp/share/javascript/rx-input-validation.js');
  const status = {id: 'rxDoseNotation_11', textContent: '', dataset: {message: 'Use leading zero'}};
  f.elements.set('rxDoseNotation_11', status);
  // The editable dose fields carry textContent and have no value property.
  delete f.field('minimum').value;
  delete f.field('maximum').value;
  const fullContext = {
    ...f.context,
    RxInputValidation,
    document: {getElementById: id => f.elements.get(id)},
  };
  Object.assign(fullContext, RxSigCard.create(fullContext));
  f.field('minimum').value = '.5';
  global.document = {getElementById: id => f.elements.get(id)};
  try {
    RxInputValidation.showDoseNotation(f.field('minimum'), 'rxDoseNotation_11');
    assert.equal(status.textContent, 'Use leading zero');
    fullContext.updateQty(f.field('quantity'));
    f.reply(f.requests[0], {takeMin: 1, takeMax: 1});
    assert.equal(f.field('minimum').value, '1');
    assert.equal(status.textContent, '');
  } finally {
    delete global.document;
  }
});

function fixtureWithInlineEdits(onProperty) {
  const f = fixture();
  f.context.RxInputValidation = require('../src/main/webapp/share/javascript/rx-input-validation.js');
  f.context.reportRefusedRequest = () => {};
  const from = jsp.indexOf('    function updateProperty(elementId){');
  const to = jsp.indexOf('    function lookNonEdittable(elementId){', from);
  assert.ok(from >= 0 && to > from);
  vm.runInNewContext(jsp.slice(from, to), f.context);
  const request = f.context.CarlosAjax.request;
  f.context.CarlosAjax.request = (url, options) => {
    request(url, options);
    if (options.synchronous) onProperty(f, options);
  };
  return f;
}

test('a transport failure during a queued minimum edit preserves the remaining maximum edit', () => {
  const calls = [];
  const f = fixtureWithInlineEdits((page, options) => {
    const id = new URLSearchParams(options.parameters).get('elementId');
    calls.push(id);
    if (id === 'minimum_11') {
      options.onFailure({status: 503});
      assert.ok(Object.hasOwn(page.field('set')._rxPendingPropertyEdits, 'maximum_11'));
    } else {
      options.onSuccess({responseJSON: {calculationSequence: 2}});
    }
  });
  f.context.updateQty(f.field('quantity'));
  f.field('minimum').value = '0.5';
  f.field('maximum').value = '2';
  f.context.updateProperty('minimum_11');
  f.context.updateProperty('maximum_11');
  f.reply(f.requests[0], {takeMin: 1, takeMax: 1});
  assert.deepEqual(calls, ['minimum_11', 'maximum_11']);
  assert.equal(f.field('minimum').attributes.get('aria-invalid'), 'true');
  assert.deepEqual(Object.keys(f.field('set')._rxPendingPropertyEdits), []);
});

test('failed queued inline edits stay protected with aria-invalid through updateQty reconciliation', () => {
  const f = fixtureWithInlineEdits((page, options) => {
    const id = new URLSearchParams(options.parameters).get('elementId');
    if (id === 'minimum_11') options.onFailure({status: 503});
    else options.onSuccess({responseJSON: {calculationSequence: 2}});
  });
  f.context.updateQty(f.field('quantity'));
  f.field('minimum').value = '0.5';
  f.field('maximum').value = '2';
  f.context.updateProperty('minimum_11');
  f.context.updateProperty('maximum_11');
  f.reply(f.requests[0], {takeMin: 1, takeMax: 1});
  const calculation = f.requests.at(-1);
  assert.equal(calculation.options.synchronous, false);
  f.reply(calculation, {takeMin: 1, takeMax: 2});
  assert.equal(f.field('minimum').value, '0.5');
  assert.equal(f.field('minimum').attributes.get('aria-invalid'), 'true');
  assert.equal(f.field('maximum').value, '2');

  f.context.parseIntr(f.field('instructions'));
  f.reply(f.requests.at(-1), {takeMin: 1, takeMax: 1});
  assert.equal(f.field('minimum').value, '1');
  assert.equal(f.field('minimum').attributes.has('aria-invalid'), false);
  assert.equal(Object.hasOwn(f.field('set')._rxFailedPropertyEdits, 'minimum'), false);
});

test('draining two queued inline calculation edits sends one batched updateQty after both finish', () => {
  const f = fixture();
  const ack = {value: '0'};
  f.elements.set('calculationAck_11', ack);
  f.context.updateQty(f.field('quantity'));
  assert.equal(f.requests.length, 1);
  let reconcileCalls = 0;
  f.field('set')._rxNeedsReconciliation = true;
  f.field('set')._rxPendingPropertyEdits = {
    minimum_11: () => {
      assert.equal(f.field('set')._rxDrainingPropertyEdits, true);
      f.field('set')._rxBatchAcceptedCalculationEdit = true;
      f.field('set')._rxObservedSequence = 2;
    },
    maximum_11: () => {
      assert.equal(f.field('set')._rxDrainingPropertyEdits, true);
      f.field('set')._rxBatchAcceptedCalculationEdit = true;
      f.field('set')._rxObservedSequence = 3;
    },
  };
  const origUpdateQty = f.context.updateQty;
  f.context.updateQty = el => { reconcileCalls++; return origUpdateQty(el); };
  f.reply(f.requests[0], {takeMin: 1, takeMax: 1});
  assert.equal(reconcileCalls, 1, 'both queued inline edits must reconcile with a single updateQty');
  assert.equal(f.field('set')._rxDrainingPropertyEdits, false);
  assert.equal(f.field('set')._rxNeedsReconciliation, false);
});

test('a queued repeat edit that advances server sequence updates calculationAck after draining', () => {
  const f = fixture();
  const ack = {value: '0'};
  f.elements.set('calculationAck_11', ack);
  f.context.updateQty(f.field('quantity'));
  f.field('set')._rxPendingPropertyEdits = {
    repeats_11: () => {
      assert.equal(f.field('set')._rxDrainingPropertyEdits, true);
      f.field('set')._rxObservedSequence = 2;
      f.field('set')._rxSequence = 2;
    },
  };
  f.reply(f.requests[0], {takeMin: 1, takeMax: 1});
  assert.equal(f.field('set')._rxDrainingPropertyEdits, false);
  assert.equal(ack.value, '2', 'queued repeat edit sequence must be reflected in calculationAck after drain');
});

test('a successful parseIntr clears aria-invalid and failed edit state on a previously failed route link', () => {
  const f = fixture();
  const ack = {value: '0'};
  f.elements.set('calculationAck_11', ack);
  f.field('route').value = 'SL';
  f.field('route').attributes.set('aria-invalid', 'true');
  f.field('set')._rxFailedPropertyEdits = {route: true};

  // updateQty must NOT clear a failed route edit.
  f.context.updateQty(f.field('quantity'));
  f.reply(f.requests[0], {route: 'PO'});
  assert.equal(f.field('route').value, 'SL');
  assert.equal(f.field('route').attributes.get('aria-invalid'), 'true');
  assert.equal(f.field('set')._rxFailedPropertyEdits.route, true);

  // parseIntr confirms the server route and clears both aria-invalid and _rxFailedPropertyEdits.
  f.context.parseIntr(f.field('instructions'));
  f.reply(f.requests[1], {route: 'PO'});
  assert.equal(f.field('route').value, 'PO');
  assert.equal(f.field('route').attributes.has('aria-invalid'), false);
  assert.equal(Object.prototype.hasOwnProperty.call(f.field('set')._rxFailedPropertyEdits, 'route'), false);
});

function customStrengthFixture() {
  const f = fixture();
  const attrs = new Map();
  const name = {id: 'drugName_11', value: 'Metformin 500 mg', dataset: {customNote: 'false'},
    hasAttribute: attribute => attribute === 'data-custom-note',
    setAttribute: (key, value) => attrs.set(key, value), removeAttribute: key => attrs.delete(key)};
  f.elements.set(name.id, name);
  f.field('set').querySelector = () => f.field('quantity');
  vm.runInNewContext(jsp.slice(jsp.indexOf('function saveCustomName('),
    jsp.indexOf('function initRxDrugSearch(')), f.context);
  f.field('instructions').value = 'Take 1000 mg BID x 7 days';
  f.context.parseIntr(f.field('instructions'));
  f.reply(f.requests[0], {takeMin: 2, takeMax: 2, duration: '7', calQuantity: '28'});
  assert.equal(f.field('quantity').value, '28');
  name.value = 'Metformin 1000 mg';
  return {...f, name, attrs};
}

test('renaming a custom product replaces its calculated dose and quantity together (#7327)', () => {
  const f = customStrengthFixture();
  f.context.saveCustomName(f.name);
  assert.equal(new URLSearchParams(f.requests[1].options.parameters).get('calculationAck'), '1');
  f.reply(f.requests[1], {calculationSequence: 2, takeMin: 1, takeMax: 1, duration: '7',
    calQuantity: '14', priceQuantity: '14'});
  assert.equal(f.field('calculationAck').value, '2');
  assert.equal(f.field('minimum').value, '1');
  assert.equal(f.field('maximum').dataset.storedDose, '1');
  assert.equal(f.field('quantity').value, '14');
  assert.equal(f.field('quantityStr').textContent, '14');
  assert.equal(f.quotes.at(-1).quantity, '14');
  f.context.saveCustomName(f.name);
  assert.equal(f.requests.length, 2, 'no second calculation is needed on save');
  f.name.value = 'Metformin';
  f.context.saveCustomName(f.name);
  f.reply(f.requests[2], {calculationSequence: 3, takeMin: 0, takeMax: 0, calQuantity: '',
    clearCalculatedQuantity: true, quantityNotice: 'Strength unknown', priceQuantity: null});
  assert.equal(f.field('quantity').value, '');
  assert.equal(f.field('rxCalculationStatus').textContent, 'Strength unknown');
});

test('a custom product change waits for a manual amount and keeps it when the server reports no suggestion', () => {
  const f = customStrengthFixture();
  const quantity = f.field('quantity');
  quantity.value = '2 boxes';
  f.context.markRxQuantityInput(quantity);
  f.context.updateQty(quantity);
  f.context.saveCustomName(f.name);
  assert.equal(f.requests.length, 2);
  f.reply(f.requests[1], {takeMin: 2, takeMax: 2, calQuantity: '2', unitName: 'boxes'});
  assert.equal(new URLSearchParams(f.requests[2].options.parameters).get('calculationAck'), '2');
  f.reply(f.requests[2], {calculationSequence: 3, calQuantity: '0', unitName: 'boxes',
    quantityNotice: 'Check the quantity.'});
  assert.equal(quantity.value, '2 boxes');
  assert.equal(f.field('maximum').value, '1');
  assert.equal(f.field('rxCalculationStatus').textContent, 'Check the quantity.');
});

test('a quantity typed to match the original suggestion stays manual through a queued rename', () => {
  const f = customStrengthFixture();
  const quantity = f.field('quantity');
  f.context.markRxQuantityInput(quantity);
  f.context.updateQty(quantity);
  f.context.saveCustomName(f.name);
  assert.equal(new URLSearchParams(f.requests[1].options.parameters).get('quantityTyped'), 'true');
  f.reply(f.requests[1], {takeMin: 2, takeMax: 2, calQuantity: '28'});
  f.reply(f.requests[2], {calculationSequence: 3, calQuantity: '0', quantityNotice: 'Check the quantity.'});
  assert.equal(quantity.value, '28');
  assert.equal(f.field('maximum').value, '1');
});

for (const amount of ['21', '28']) {
  test(`a queued custom rename keeps quantity ${amount} typed after the previous blur`, () => {
    const f = customStrengthFixture();
    const quantity = f.field('quantity');
    // Blur the untouched suggestion into Name. Return to Quantity before that request finishes.
    f.context.commitRxQuantityOnBlur(quantity, f.name);
    f.context.saveCustomName(f.name);
    assert.equal(f.requests.length, 2);
    quantity.value = amount;
    f.context.markRxQuantityInput(quantity);

    f.reply(f.requests[1], {takeMin: 2, takeMax: 2, calQuantity: '28'});
    f.reply(f.requests[2], {calculationSequence: 3, calQuantity: '14', priceQuantity: '14'});
    assert.equal(quantity.value, amount);
    assert.equal(f.field('maximum').value, '1');
    assert.equal(f.field('calculationAck').value, '3');
    assert.equal(f.quotes.length, 1, 'only the initial calculation may quote a price before blur');

    f.context.commitRxQuantityOnBlur(quantity, {id: 'saveOnlyButton'});
    const params = new URLSearchParams(f.requests[3].options.parameters);
    assert.equal(params.get('quantity'), amount);
    assert.equal(params.get('quantityTyped'), 'true');
    assert.equal(params.get('calculationAck'), '3');
    f.reply(f.requests[3], {calQuantity: amount, priceQuantity: amount});
    assert.equal(f.quotes.at(-1).quantity, amount);
    assert.equal(f.field('set').attributes.has('data-calculation-blocked'), false);
  });
}

test('a replacement card restores blocking policy warnings without a second calculation', () => {
  const f = fixture();
  f.context.window = f.context;
  vm.runInNewContext(searchDrugJs.slice(searchDrugJs.indexOf('    function calculateRxData('), searchDrugJs.indexOf('    function delete2(')), f.context);
  f.field('rxCalculationStatus').dataset.policy = 'Clarify the dose frequency.';
  f.context.calculateRxData('11', '14', true);
  assert.equal(f.requests.length, 0);
  assert.equal(f.field('set').attributes.get('data-calculation-blocked'), 'true');
  assert.equal(f.field('rxCalculationStatus').textContent, 'Clarify the dose frequency.');
});

test('a sequence alone cannot acknowledge a medication rename or authorize a stale amount', () => {
  const f = customStrengthFixture();
  let refused = 0;
  f.context.reportRefusedRequest = () => { refused++; };
  f.context.saveCustomName(f.name);
  f.requests[1].options.onSuccess({responseText: '{"calculationSequence":2}'});
  assert.equal(String(f.field('calculationAck').value), '1');
  assert.equal(f.attrs.get('aria-invalid'), 'true');
  assert.equal(refused, 1);
  assert.equal(f.name._rxAcceptedName, undefined);
});

test('typing and clearing a custom note title waits for the initial calculation and posts its latest spelling', () => {
  const f = fixture();
  const attrs = new Map();
  const element = {id: 'drugName_11', value: 'Typed title', dataset: {customNote: 'true'},
    setAttribute: (key, val) => attrs.set(key, val), removeAttribute: key => attrs.delete(key)};
  f.context.reportRefusedRequest = () => { throw new Error('rename was refused'); };
  vm.runInNewContext(jsp.slice(jsp.indexOf('function saveCustomName('),
    jsp.indexOf('function initRxDrugSearch(')), f.context);
  f.context.updateQty(f.field('quantity'));
  f.context.saveCustomName(element);
  element.value = '';
  f.context.saveCustomName(element);
  assert.equal(f.requests.length, 1);
  f.reply(f.requests[0]);
  assert.equal(f.requests.length, 2);
  const params = new URLSearchParams(f.requests[1].options.parameters);
  assert.equal(params.get('calculationAck'), '1');
  assert.equal(params.get('customName'), '');
  f.requests[1].options.onSuccess({responseText: '{"calculationSequence":2}'});
  assert.equal(f.field('calculationAck').value, '2');
  element.dataset.customNote = 'false';
  f.context.saveCustomName(element);
  assert.equal(f.requests.length, 2);
  element.value = 'New name';
  let refused = 0;
  f.context.reportRefusedRequest = () => { refused++; };
  f.context.saveCustomName(element);
  f.requests[2].options.onSuccess({responseText: 'incomplete'});
  assert.equal(refused, 1);
  assert.equal(attrs.get('aria-invalid'), 'true');
  assert.equal(f.field('calculationAck').value, '2');
});

test('renaming a medication waits for pending edits and verifies the replacement card before removing the old one', () => {
  const start = searchDrugJs.indexOf('    function changeDrugName(');
  const end = searchDrugJs.indexOf('    function clearStashDisplay(', start);
  const requests = [];
  const refusals = [];
  const parent = {insertBefore(card) { card.isConnected = true; }};
  const card = {id: 'set_11', _rxCalculationPending: true, _rxObservedSequence: 4, parentNode: parent,
    isConnected: true, remove() { this.isConnected = false; }};
  const input = {id: 'drugName_11', value: 'Edited name'};
  const controls = {set_11: card, drugName_11: input, calculationAck_11: {value: '2'}, draftRevision_11: {value: 'draft'}};
  const context = {ctx: '/carlos', jsMsg: {confirmChangeDrugName: 'Confirm'}, confirm: () => true,
    document: {getElementById: id => controls[id]}, URLSearchParams,
    DOMParser: class { parseFromString(raw) { const values = JSON.parse(raw); return {getElementById: id => values[id]}; }},
    isStaleRxCalculationConflict: t => t.status === 409, showRxCalculationState() {}, renderRxStage() {}, beginInsertedCards() {},
    reportRefusedRequest(t) { refusals.push(t.status); },
    CarlosAjax: {updater(target, url, callbacks) { requests.push(callbacks); }}};
  context.window = context;
  vm.runInNewContext(searchDrugJs.slice(start, end), context);
  context.changeDrugName('11', 'Original');
  assert.equal(requests.length, 0);
  card._rxCalculationPending = false;
  card._rxPendingPropertyEdits.drugName_11();
  assert.equal(new URLSearchParams(requests[0].parameters).get('calculationAck'), '4');
  assert.equal(requests[0].evalScripts, true);
  assert.equal(card.inert, true);
  requests[0].onFailure({status: 422});
  assert.equal(card.isConnected, true);
  assert.equal(card.inert, false);
  assert.equal(input.value, 'Original');
  input.value = 'Edited name';
  context.changeDrugName('11', 'Original');
  assert.throws(() => requests[1].onSuccess({status: 200, responseText: '{}'}), /could not be verified/);
  assert.equal(card.isConnected, true);
  assert.equal(card._rxCalculationConflict, true);
  assert.deepEqual(refusals, [422, 200]);
  card._rxCalculationConflict = false;
  input.value = 'Edited name';
  context.changeDrugName('11', 'Original');
  const transport = {status: 200, responseText: JSON.stringify({
    set_11: {}, calculationAck_11: {value: '5'}, draftRevision_11: {value: 'draft'}})};
  requests[2].onSuccess(transport);
  assert.equal(card.isConnected, false);
  requests[2].onComplete({...transport, updateSucceeded: false});
  assert.equal(card.isConnected, true);
  assert.equal(card._rxCalculationConflict, true);
});

test('custom drug names validate locally as they are typed and can be cleared on commit', () => {
  const f = fixture();
  const attrs = new Map();
  const element = {id: 'drugName_11', dataset: {customNote: 'false'}, value: 'Null',
    setAttribute: (name, value) => attrs.set(name, value), removeAttribute: name => attrs.delete(name)};
  vm.runInNewContext(jsp.slice(jsp.indexOf('function saveCustomName('), jsp.indexOf('function initRxDrugSearch(')), f.context);
  assert.equal(f.context.validateCustomName(element), false);
  assert.equal(attrs.get('aria-invalid'), 'true');
  element.value = 'Nulliparous';
  assert.equal(f.context.validateCustomName(element), true);
  element.value = '💊'.repeat(121);
  assert.equal(f.context.validateCustomName(element), false);
  assert.equal(f.requests.length, 0);
  element.value = '';
  f.context.saveCustomName(element);
  assert.equal(new URLSearchParams(f.requests[0].options.parameters).get('customName'), '');
});

test('the calculation status line reserves its height so a blur does not move the card under the pointer', () => {
  // Filling an empty status line on quantity blur moved the LU code links 18px down between
  // mousedown and click, so the first LU code click was lost (rx-limited-use-code-persistence).
  const prescribe = fs.readFileSync('src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp', 'utf8');
  const status = prescribe.indexOf('id="rxCalculationStatus_');
  assert.ok(status > 0, 'prescribe.jsp renders the calculation status');
  const container = prescribe.lastIndexOf('<div', status);
  const openTag = prescribe.slice(container, prescribe.indexOf('>', container) + 1);
  assert.match(openTag, /min-height:\s*1lh/, 'the status container must reserve one line');
});

test('an ambiguous eye instruction clears only the unchanged suggestion and blocks issue until corrected', () => {
  for (const newerQuantity of ['', '1 bottle']) {
    const f = fixture();
    const quantity = f.field('quantity');
    f.field('set').querySelector = () => quantity;
    quantity.value = f.field('quantityStr').textContent = '28';
    f.field('quantity', '22').value = '9';
    f.field('instructions').value = 'Instill 1 drop OD 2 or 3 times a day for 7 days';
    f.context.parseIntr(f.field('instructions'));
    if (newerQuantity) quantity.value = newerQuantity;
    f.reply(f.requests[0], {
      frequency: '', calQuantity: '', priceQuantity: null, clearCalculatedQuantity: true,
      policyViolations: ['Clarify the dose frequency.'],
    });
    assert.equal(quantity.value, newerQuantity);
    assert.equal(f.field('quantity', '22').value, '9');
    assert.equal(f.field('set').attributes.get('data-calculation-blocked'), 'true');
    if (!newerQuantity) assert.equal(f.field('quantityStr').textContent, '');
    assert.equal(f.elements.get('rxCalculationStatus_11').textContent, 'Clarify the dose frequency.');
    f.field('instructions').value = 'Instill 1 drop in each eye twice daily for 7 days';
    f.context.parseIntr(f.field('instructions'));
    f.reply(f.requests[1], newerQuantity
      ? {route: 'OU', calQuantity: '0', priceQuantity: null, unitName: 'bottle'}
      : {route: 'OU', calQuantity: '28'});
    assert.equal(f.field('set').attributes.has('data-calculation-blocked'), false);
    assert.equal(quantity.value, newerQuantity || '28');
  }
});

test('a written count conflict keeps the typed quantity visible and blocks saving until corrected', () => {
  const f = fixture();
  const card = f.field('set');
  const quantity = f.field('quantity');
  const directions = f.field('instructions');
  const status = f.elements.get('rxCalculationStatus_11');
  const warning = 'Check the written dispensing quantity against the dose and course duration.';
  card.querySelector = () => quantity;
  quantity.value = f.field('quantityStr').textContent = '21';
  directions.value = 'Take 1 tablet BID (dispense 7 tablets for 7 days)';
  f.context.parseIntr(directions);
  f.reply(f.requests[0], {duration: '7', calQuantity: '0', priceQuantity: '21', policyViolations: [warning]});
  assert.equal(quantity.value, '21');
  assert.equal(f.field('quantityStr').textContent, '21');
  assert.equal(card.attributes.get('data-calculation-blocked'), 'true');
  assert.equal(status.textContent, warning);
  assert.equal(f.field('set', '22').attributes.has('data-calculation-blocked'), false);

  directions.value = 'Take 1 tablet BID (dispense 14 tablets for 7 days)';
  f.context.parseIntr(directions);
  f.reply(f.requests[1], {duration: '7', calQuantity: '14', priceQuantity: '14'});
  assert.equal(quantity.value, '14');
  assert.equal(f.field('quantityStr').textContent, '14');
  assert.equal(status.textContent, '');
  assert.equal(card.attributes.has('data-calculation-blocked'), false);
});

test('directions that cannot be counted empty a suggested quantity and say why without blocking Save (#7327)', () => {
  const f = fixture();
  const card = f.field('set');
  const quantity = f.field('quantity');
  const status = f.elements.get('rxCalculationStatus_11');
  card.querySelector = () => quantity;
  quantity.value = f.field('quantityStr').textContent = '30';
  f.context.parseIntr(f.field('instructions'));
  assert.equal(new URLSearchParams(f.requests[0].options.parameters).get('quantityTyped'), 'false');
  f.reply(f.requests[0], {frequency: '', calQuantity: '', priceQuantity: null, clearCalculatedQuantity: true,
    quantityNotice: 'Quantity not calculated: no clear dose.'});

  assert.equal(quantity.value, '');
  assert.equal(f.field('quantityStr').textContent, '');
  assert.equal(status.textContent, 'Quantity not calculated: no clear dose.');
  assert.equal(card.attributes.has('data-calculation-blocked'), false);

  f.context.parseIntr(f.field('instructions'));
  assert.equal(status.textContent, 'Calculating');
  f.reply(f.requests[1], {calQuantity: '14', priceQuantity: '14'});
  assert.equal(quantity.value, '14');
  assert.equal(status.textContent, '');
});

test('a typed quantity is reported as typed until a calculated one replaces it (#7327)', () => {
  const f = fixture();
  const quantity = f.field('quantity');
  const typed = index => new URLSearchParams(f.requests[index].options.parameters).get('quantityTyped');
  f.field('set').querySelector = () => quantity;
  quantity.value = '30';
  f.context.markRxQuantityInput(quantity);
  f.context.updateQty(quantity);
  assert.equal(typed(0), 'true');
  f.reply(f.requests[0], {calQuantity: '30'});

  f.context.parseIntr(f.field('instructions'));
  assert.equal(typed(1), 'true');
  f.reply(f.requests[1], {calQuantity: '0', quantityNotice: 'Check the quantity, not calculated: no clear dose.'});
  assert.equal(quantity.value, '30');
  assert.equal(f.elements.get('rxCalculationStatus_11').textContent, 'Check the quantity, not calculated: no clear dose.');

  f.context.parseIntr(f.field('instructions'));
  f.reply(f.requests[2], {calQuantity: '14'});
  assert.equal(quantity.value, '14');
  f.context.parseIntr(f.field('instructions'));
  assert.equal(typed(3), 'false');
});

test('a redrawn card keeps the quantity notice, and a question that blocks Save is shown before it (#7327)', () => {
  const f = fixture();
  const card = f.field('set');
  const status = f.elements.get('rxCalculationStatus_11');
  status.dataset.quantityNotice = 'Quantity not calculated: no clear dose.';
  f.context.showRxCalculationState(card, '11');
  assert.equal(status.textContent, 'Quantity not calculated: no clear dose.');

  f.context.parseIntr(f.field('instructions'));
  f.reply(f.requests[0], {calQuantity: '0', policyViolations: ['Clarify the dose frequency.'],
    quantityNotice: 'Quantity not calculated: no clear frequency.'});
  assert.equal(status.textContent, 'Clarify the dose frequency.');
  assert.equal(card.attributes.get('data-calculation-blocked'), 'true');
});

test('Save pauses once within one second after a calculation clears the quantity, then allows Save (#7327)', () => {
  const f = fixture();
  const card = f.field('set');
  const quantity = f.field('quantity');
  let focused = 0;
  quantity.focus = () => { focused++; };
  card.querySelector = selector => selector.includes('quantity_') ? quantity : null;
  f.context.document.querySelector = () => null;
  f.context.document.querySelectorAll = selector => selector.includes('[id^="set_"]') ? [card] : [];
  vm.runInNewContext(jsp.slice(jsp.indexOf('function validateCardProperties('),
    jsp.indexOf('function finishDoseOnEnter(')), f.context);

  quantity.value = f.field('quantityStr').textContent = '30';
  f.context.parseIntr(f.field('instructions'));
  f.reply(f.requests[0], {frequency: '', calQuantity: '', priceQuantity: null, clearCalculatedQuantity: true,
    quantityNotice: 'Quantity not calculated: no clear dose.'});

  assert.equal(quantity.value, '');
  assert.equal(typeof card._rxClearedQuantityAt, 'number');
  assert.equal(f.context.validateCardProperties(), false, 'first Save click pauses so the prescriber sees the cleared quantity');
  assert.equal(focused, 1, 'focus moves to the blank quantity field');
  assert.equal(card._rxClearedQuantityAt, undefined, 'pause fires only once');
  assert.equal(f.context.validateCardProperties(), true, 'second Save click proceeds');
});

test('inline dosing edits send durationUnit on duration changes and show returned quantityNotice (#7327)', () => {
  const f = fixture();
  const card = f.field('set');
  const duration = f.field('duration');
  const durationUnit = f.field('durationUnit');
  const status = f.elements.get('rxCalculationStatus_11');
  duration.value = '14';
  durationUnit.value = '';
  card.closest = () => card;
  duration.closest = () => card;
  f.context.RxInputValidation = {
    isDoseAmount: () => true,
    format: (msg, val) => `${msg}:${val}`,
    showDoseNotation() {},
  };
  vm.runInNewContext(jsp.slice(jsp.indexOf('function updateProperty('),
    jsp.indexOf('function checkPickupField(')), f.context);

  f.context.updateProperty('duration_11');
  assert.equal(f.requests.length, 1);
  const params = new URLSearchParams(f.requests[0].options.parameters);
  assert.equal(params.get('elementId'), 'duration_11');
  assert.equal(params.get('propertyValue'), '14');
  assert.equal(params.get('durationUnit'), '');

  f.requests[0].options.onSuccess({
    responseText: JSON.stringify({
      calculationSequence: 1,
      duration: '14',
      durationUnit: 'D',
      quantityNotice: 'Dosing field changed; check the quantity.',
    }),
  });
  assert.equal(durationUnit.value, 'D');
  assert.equal(status.textContent, 'Dosing field changed; check the quantity.');
});

test('async typed quantity update carries pendingQuantity (including cleared "") into parseInstructions, survives 503, and refreshes price', () => {
  const f = fixture();
  const card = f.field('set');
  const qty = f.field('quantity');
  const instr = f.field('instructions');
  card.querySelector = s => (s === '#quantity_11' ? qty : null);

  // User types 45, blurs (async updateQty fails 503), then edits directions -> parseIntr carries pendingQuantity=45.
  qty.value = '45';
  f.context.markRxQuantityInput(qty);
  f.context.updateQty(qty);
  assert.deepEqual(card._rxPendingQuantityUpdate, { sequence: 1, value: '45' });
  f.requests[0].options.onFailure({ status: 503 });
  assert.deepEqual(card._rxPendingQuantityUpdate, { sequence: 1, value: '45' }, '503 must retain pending quantity for retry or parseInstructions');

  instr.value = 'Take 1 tab daily x 14 days';
  f.context.parseIntr(instr);
  const params = new URLSearchParams(f.requests[1].options.parameters);
  assert.equal(params.get('pendingQuantity'), '45');
  f.reply(f.requests[1], { calQuantity: '0', priceQuantity: '45', quantityNotice: 'Check the quantity: the directions come to 14.' });
  assert.equal(card._rxPendingQuantityUpdate, undefined);
  assert.equal(card.attributes.has('data-calculation-blocked'), false, 'applied pendingQuantity clears prior updateQty error');
  assert.deepEqual(f.quotes, [{ card: '11', quantity: '45' }], 'price panel refreshes even when calQuantity stays 0');

  // Cleared "" typed quantity is carried via typeof === string and cleared on 409 STALE_RX_STASH.
  qty.value = '';
  f.context.markRxQuantityInput(qty);
  f.context.updateQty(qty);
  assert.deepEqual(card._rxPendingQuantityUpdate, { sequence: 3, value: '' });
  f.context.parseIntr(instr);
  const emptyParams = new URLSearchParams(f.requests[3].options.parameters);
  assert.equal(emptyParams.get('pendingQuantity'), '');
  f.requests[3].options.onFailure({ status: 409, responseJSON: { error: 'STALE_RX_STASH' } });
  assert.equal(card._rxPendingQuantityUpdate, undefined);
});

test('sync parseIntr returns false on failure and updateProperty applies returned policyViolations', () => {
  const f = fixture();
  const card = f.field('set');
  const duration = f.field('duration');
  const status = f.elements.get('rxCalculationStatus_11');
  f.context.CarlosAjax.request = (url, options) => {
    f.requests.push({ url, options });
    if (options.synchronous) {
      options.onFailure({ status: 503 });
    }
  };
  assert.equal(f.context.parseIntr(f.field('instructions'), true), false);

  // updateProperty updates _rxPolicy and blocks saving even when only policyViolations is present.
  const f2 = fixture();
  const card2 = f2.field('set');
  const duration2 = f2.field('duration');
  const status2 = f2.elements.get('rxCalculationStatus_11');
  duration2.value = '14';
  card2.closest = () => card2;
  duration2.closest = () => card2;
  f2.context.RxInputValidation = { isDoseAmount: () => true, format: (m, v) => `${m}:${v}`, showDoseNotation() {} };
  vm.runInNewContext(jsp.slice(jsp.indexOf('function updateProperty('),
    jsp.indexOf('function checkPickupField(')), f2.context);
  f2.context.updateProperty('duration_11');
  f2.requests[0].options.onSuccess({
    responseText: JSON.stringify({
      calculationSequence: 1,
      policyViolations: ['Clarify eye site before saving.'],
    }),
  });
  assert.deepEqual(Array.from(card2._rxPolicy), ['Clarify eye site before saving.']);
  assert.equal(card2.attributes.get('data-calculation-blocked'), 'true');
  assert.equal(status2.textContent, 'Clarify eye site before saving.');
});

test('a queued catalogue conversion waits for the focused dose and uses its acknowledgement in both editors', () => {
  for (const editor of [searchDrugJs, modernSearchDrugJs]) {
    for (const accepted of [true, false]) {
      const submitted = [];
      const f = fixtureWithInlineEdits((_, options) => {
        const params = new URLSearchParams(options.parameters);
        submitted.push([params.get('elementId'), params.get('propertyValue'), params.get('calculationAck')]);
        if (accepted) options.onSuccess({responseJSON: {calculationSequence: 2}});
        else options.onFailure({status: 503});
      });
      const convert = (_, options) => submitted.push(['convert', new URLSearchParams(options.parameters).get('calculationAck')]);
      f.context.stageCards = convert;
      f.context.CarlosAjax.updater = (_, url, options) => convert(url, options);
      f.context.confirm = () => true;
      f.context.URLSearchParams = URLSearchParams;
      f.context.window = f.context;
      vm.runInNewContext(editor.slice(editor.indexOf('    function changeDrugName('), editor.indexOf('    function clearStashDisplay(')), f.context);
      const product = {id: 'drugName_11', value: 'Custom', defaultValue: 'Original', isConnected: true, hasAttribute: () => false};
      f.elements.set(product.id, product);
      const dose = f.field('minimum');
      const card = f.field('set');
      card.contains = el => el === dose;
      let onBlur;
      dose.matches = () => true;
      dose.addEventListener = (name, callback, options) => {
        assert.equal(name, 'blur');
        assert.equal(options.once, true);
        onBlur = callback;
      };
      f.context.updateQty(f.field('quantity'));
      f.context.changeDrugName('11', 'Original');
      f.context.document.activeElement = dose;
      dose.value = '2';
      f.context.markRxDoseInput(dose);
      f.reply(f.requests[0], {takeMin: 1, takeMax: 3});
      assert.deepEqual(submitted, []);
      assert.equal(dose.value, '2');
      // The input's own blur handler runs before the listener added by the quantity reply.
      f.context.updateProperty(dose.id);
      onBlur();
      assert.deepEqual(submitted, accepted ? [['minimum_11', '2', '1'], ['convert', '2']] : [['minimum_11', '2', '1']]);
      if (!accepted) assert.equal(product.value, 'Original');
    }
  }
});

test('restoring the original name before leaving the field cancels a queued conversion', () => {
  for (const editor of [searchDrugJs, modernSearchDrugJs]) {
    const f = fixture();
    const product = {id: 'drugName_11', value: 'Custom', defaultValue: 'Original', isConnected: true,
      hasAttribute: () => false, matches: () => true};
    let onBlur;
    product.addEventListener = (_, callback) => { onBlur = callback; };
    f.elements.set(product.id, product);
    f.field('set').contains = el => el === product;
    f.context.confirm = () => assert.fail('unchanged product must retain its catalogue details');
    f.context.window = f.context;
    vm.runInNewContext(editor.slice(editor.indexOf('    function changeDrugName('), editor.indexOf('    function clearStashDisplay(')), f.context);
    f.context.updateQty(f.field('quantity'));
    f.context.changeDrugName('11', 'Original');
    f.context.document.activeElement = product;
    product.value = 'Original';
    f.reply(f.requests[0]);
    f.context.changeDrugName('11', 'Original');
    onBlur();
  }
});
