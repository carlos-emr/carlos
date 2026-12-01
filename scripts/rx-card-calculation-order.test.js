/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');

const jsp = fs.readFileSync('src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp', 'utf8');
const source = jsp.slice(jsp.indexOf('function updateQty(element)'), jsp.indexOf('    function addLuCode('));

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
        id, value: '', textContent: '', attributes, dataset: {},
        setAttribute(name, value) { attributes.set(name, String(value)); },
        removeAttribute(name) { attributes.delete(name); },
      });
    }
  }
  const requests = [];
  const quotes = [];
  const failures = [];
  const context = {
    ctx: '/carlos', encodeURIComponent, alert() {},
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
  vm.runInNewContext(source, context);
  const reply = (request, values) => request.options.onSuccess({ responseText: JSON.stringify({
    method: 'tab', route: 'PO', takeMin: 1, takeMax: 1, frequency: 'BID', duration: '14',
    durationUnit: 'D', calQuantity: '28', priceQuantity: '28', unitName: null, prn: false, ...values,
  }) });
  return { context, elements, requests, quotes, failures, reply,
    field: (prefix, card = '11') => elements.get(`${prefix}_${card}`) };
}

for (const action of ['parseIntr', 'updateQty']) {
  test(action + ' updates the accepted dose for a subsequent unchanged blur', () => {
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
  f.field('minimum').setAttribute('aria-invalid', 'true');
  f.context.updateQty(f.field('quantity'));
  f.field('instructions').value = '1 tab PO BID x 14 days';
  f.context.parseIntr(f.field('instructions'));
  f.reply(f.requests[1]);
  f.reply(f.requests[0], { frequency: '', duration: '', calQuantity: '' });
  assert.equal(f.field('frequency').textContent, 'BID');
  assert.equal(f.field('duration').textContent, '14');
  assert.equal(f.field('quantityStr').textContent, '28');
  assert.equal(f.field('quantity').value, '28');
  assert.equal(f.field('minimum').attributes.has('aria-invalid'), false);
  assert.deepEqual(f.quotes, [{ card: '11', quantity: '28' }]);
});

test('the latest quantity calculation updates its card and does not invalidate another card', () => {
  const f = fixture();
  f.context.updateQty(f.field('quantity'));
  f.context.updateQty(f.field('quantity', '22'));
  f.context.updateQty(f.field('quantity'));
  f.reply(f.requests[2], { duration: '7', calQuantity: '14', priceQuantity: '14' });
  f.reply(f.requests[1], { frequency: 'OD', duration: '30', calQuantity: '30', priceQuantity: '30' });
  f.reply(f.requests[0]);
  assert.equal(f.field('duration').textContent, '7');
  assert.equal(f.field('quantityStr').textContent, '14');
  assert.equal(f.field('frequency', '22').textContent, 'OD');
  assert.equal(f.field('duration', '22').textContent, '30');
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
  f.field('minimum').setAttribute('aria-invalid', 'true');
  f.context.updateQty(f.field('quantity'));
  f.elements.set('set_11', {});
  f.reply(f.requests[0]);
  assert.equal(f.field('frequency').textContent, '');
  assert.equal(f.field('minimum').attributes.get('aria-invalid'), 'true');
});
