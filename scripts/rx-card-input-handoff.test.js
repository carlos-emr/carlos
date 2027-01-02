/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// The prescribing card's page code around #4996, #5000, #5002, #5003 and #5004, run from the
// JSP sources with stand-ins for the DOM and CarlosAjax:
//  - choosing a favourite does not re-parse its directions (which cleared a saved PRN flag);
//  - multiline directions render in a textarea, not a single-line input that drops line breaks;
//  - a cleared pick-up field raises nothing; an invalid one names the entry;
//  - a non-numeric inline Min/Max is refused on the card, and a server refusal is reported;
//  - a Patient Dx Registry link puts the code, not its description, in the box Save reads;
//  - the timeline form tells an empty submitted selection from a first visit.
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const RxInputValidation = require('../src/main/webapp/share/javascript/rx-input-validation');
const RxSigCard = require('../src/main/webapp/share/javascript/rx-sig-card');

const searchDrug = require('./lib/read-rx-card-page')('src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp', 'utf8');
const searchDrugJs = fs.readFileSync('src/main/webapp/js/rx/searchDrug.js', 'utf8');
const prescribe = fs.readFileSync('src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp', 'utf8');
const prescribeCardsJs = fs.readFileSync('src/main/webapp/js/rx/prescribeCards.js', 'utf8');
const prescribeAssembler = fs.readFileSync('src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxPrescribeViewModelAssembler.java', 'utf8');

test('the five inline prescription fields have keyboard-accessible labels and preserve multiline text', () => {
  const template = prescribe.replaceAll('${carlos:forHtmlAttribute(rand)}', '11');
  const cardFieldsMap = {
    method: 'method', route: 'route', frequency: 'frequency', duration: 'duration', durationUnit: 'durationUnit',
  };
  for (const field of ['method', 'route', 'frequency', 'duration', 'durationUnit']) {
    const id = field + '_11';
    assert.ok(template.includes('<label for="' + id + '">'));
    const control = template.match(new RegExp('<textarea id="' + id + '"[\\s\\S]*?</textarea>'))?.[0];
    assert.ok(control, field);
    assert.ok(control.includes('data-on-input="rx-card.text-input"'));
    assert.ok(control.includes('data-on-keydown="rx-card.dose-keydown"'));
    assert.ok(control.includes('data-on-blur="rx-card.editable-blur-update"'));
    assert.ok(control.includes('\n<carlos:encode value="${card.' + cardFieldsMap[field] + '}" context="html"/></textarea>'));
  }
  assert.match(prescribeCardsJs, /'rx-card\.text-input':[\s\S]*?window\.markRxTextInput\(control\);/);
  assert.match(prescribeCardsJs, /'rx-card\.dose-keydown':[\s\S]*?window\.finishDoseOnEnter\(event,\s*control\);/);
  assert.match(prescribeCardsJs, /'rx-card\.editable-blur-update':[\s\S]*?window\.updateProperty\(control\.id\);/);
});

function slice(source, from, to) {
  const start = source.indexOf(from);
  const end = source.indexOf(to, start + from.length);
  assert.ok(start >= 0 && end > start, `slice ${JSON.stringify(from)} .. ${JSON.stringify(to)} is available`);
  return source.slice(start, end).replaceAll('${carlos:forJavaScript(ctx)}', '/carlos');
}

const jsMsg = {
  doseInvalid: 'dose "{0}"', repeatsInvalid: 'repeats "{0}"', requestRefused: 'refused',
  doseRangeInvalid: 'The maximum dose must be at least the minimum dose.',
  pickupDateInvalid: 'pick-up date "{0}"', pickupTimeInvalid: 'pick-up time "{0}"',
};

test('choosing a favourite skips the directions re-parse while its card scripts run', () => {
  const source = slice(searchDrugJs, '    function useFav2', '    function delete2(');
  const parsed = [];
  const priced = [];
  let cardScript = null;
  const context = {
    Math, ctx: '/carlos', parsed, renderRxStage() {}, reportRefusedRequest() {}, updateQty() {},
    beginInsertedCards() { if (cardScript) cardScript(); },
    refreshDrugPrice(card, quantity) { priced.push({ card, quantity }); },
    parseIntr(element) { parsed.push(element.id); return true; },
    document: { getElementById: id => ({ id }) },
    CarlosAjax: {
      updater(target, url, options) {
        options.onComplete({ status: 200 });
      },
    },
  };
  context.window = context;
  vm.runInNewContext(source, context);
  cardScript = () => { context.calculateRxData('777', '42', true); };
  context.useFav2('9');
  assert.deepEqual(parsed, [], 'the favourite card re-parsed its directions and could clear its PRN flag');
  assert.deepEqual(priced, [{ card: '777', quantity: '42' }], 'the favourite quotes its stored count');
  assert.match(prescribeCardsJs, /window\.calculateRxData\(rowId,\s*info\.priceQuantity \|\| '',\s*Boolean\(info\.carriedDirections\)\);/);
  assert.match(prescribeAssembler, /init\.put\("carriedDirections",\s*rx\.hasCarriedDirections\(\)\);/);
  context.calculateRxData('778');
  assert.deepEqual(parsed, ['instructions_778'], 'an ordinary card still parses its directions');
});

test('a refused favourite request does not leave parsing switched off', () => {
  const source = slice(searchDrugJs, '    function useFav2', '    function delete2(');
  const parsed = [];
  const context = {
    Math, ctx: '/carlos', renderRxStage() {}, reportRefusedRequest() {}, beginInsertedCards() {},
    parseIntr(element) { parsed.push(element.id); return false; },
    document: { getElementById: id => ({ id }) },
    CarlosAjax: { updater(target, url, options) { options.onComplete({ status: 403 }); } },
  };
  context.window = context;
  vm.runInNewContext(source, context);
  context.useFav2('9');
  context.calculateRxData('779', null, false);
  assert.deepEqual(parsed, ['instructions_779']);
});

test('the card renders directions in a textarea that keeps line breaks', () => {
  assert.match(prescribe, /<textarea id="instructions_\$\{carlos:forHtmlAttribute\(rand\)\}"/);
  assert.doesNotMatch(prescribe, /<input type="text" id="instructions_/, 'a text input drops the saved line break');
  // The newline after the opening tag is the one the HTML parser discards.
  assert.match(prescribe, /data-on-change="rx-card\.instructions-change"/);
  assert.match(prescribe, />\n<carlos:encode value="\$\{card\.instructions\}" context="html"\/><\/textarea>/);
  assert.match(prescribeCardsJs, /\$\("\[id\^='instructions_'\]"\)\.autocomplete/, 'the autocomplete still binds to the directions box');
});

test('each native dose input has an associated label and accepts decimal keyboard input', () => {
  for (const bound of ['minimum', 'maximum']) {
    assert.ok(prescribe.includes(`<label for="${bound}_\${carlos:forHtmlAttribute(rand)}">`));
    assert.ok(prescribe.includes(`<input type="text" size="6" inputmode="decimal" id="${bound}_\${carlos:forHtmlAttribute(rand)}"`));
  }
});

test('Enter in the directions box opens Special Instructions; Shift+Enter adds a line', () => {
  const source = slice(prescribeCardsJs, '    function handleEnter(inField, ev) {', '    function showHideSpecInst(');
  const toggled = [];
  const context = { window: { showHideSpecInst: id => toggled.push(id) } };
  vm.runInNewContext(source, context);
  let prevented = 0;
  context.handleEnter({ id: 'instructions_5' }, { which: 13, shiftKey: false, preventDefault() { prevented++; } });
  assert.deepEqual(toggled, ['siAutoComplete_5']);
  assert.equal(prevented, 1, 'plain Enter must not add a line');
  context.handleEnter({ id: 'instructions_5' }, { which: 13, shiftKey: true, preventDefault() { prevented++; } });
  assert.deepEqual(toggled, ['siAutoComplete_5']);
  assert.equal(prevented, 1, 'Shift+Enter must add the line');
});

function cardFields() {
  const source = slice(searchDrug, '    function updateProperty(elementId){', '    function lookNonEdittable(elementId){');
  const requests = [];
  const alerts = [];
  const refused = [];
  const elements = {};
  const context = {
    ctx: '/carlos', Math, encodeURIComponent, jsMsg, RxInputValidation,
    alert: message => alerts.push(message),
    reportRefusedRequest: transport => refused.push(transport),
    showRxCalculationState(card) { card.blocked = card._rxCalculationConflict; },
    document: { getElementById: id => elements[id], querySelectorAll: () => [] },
    CarlosAjax: { request(url, options) { requests.push({ url, options }); } },
  };
  const sigCard = RxSigCard.create(context);
  Object.assign(context, {
    isStaleRxCalculationConflict: RxSigCard.isStaleRxCalculationConflict,
    markRxDoseInput: sigCard.markRxDoseInput,
    markRxQuantityInput: sigCard.markRxQuantityInput,
    markRxTextInput: sigCard.markRxTextInput,
  });
  vm.runInNewContext(source, context);
  const element = (id, props) => (elements[id] = {
    id, className: '', ownerDocument: context.document, dataset: {}, attributes: {},
    setAttribute(k, v) { this.attributes[k] = v; },
    hasAttribute(k) { return Object.hasOwn(this.attributes, k); },
    getAttribute(k) { return this.attributes[k] ?? null; },
    removeAttribute(k) { delete this.attributes[k]; },
    ...props,
  });
  return { context, requests, alerts, refused, element };
}

test('saving the focused pharmacy instruction posts the clinical text once with its card revision', () => {
  const s = cardFields();
  const card = s.element('set_5');
  const input = s.element('siInput_5', {value: 'Old\nnote', defaultValue: 'Old\nnote'});
  s.element('draftRevision_5', {value: 'revision-five'});
  s.element('calculationAck_5', {value: '2'});
  s.context.document.querySelector = () => null;
  s.context.document.querySelectorAll = selector => selector.includes('siInput_') ? [input] : [card];
  const requests = [];
  s.context.CarlosAjax.request = (url, options) => {
    requests.push({url, options});
    options.onSuccess({responseJSON: {calculationSequence: 3}});
  };
  assert.equal(s.context.validateCardProperties(), true);
  assert.equal(requests.length, 0);
  input.value = 'Keep refrigerated.\nDispense weekly & supply a spoon.';
  assert.equal(s.context.validateCardProperties(), true);
  assert.equal(s.context.validateCardProperties(), true);
  assert.equal(requests.length, 1);
  const {url, options} = requests[0];
  assert.equal(url, '/carlos/rx/writeScriptUpdateSpecialInstruction');
  assert.equal(options.method, 'post');
  assert.equal(options.synchronous, true);
  const body = new URLSearchParams(options.parameters);
  assert.equal(body.has('parameterValue'), false);
  assert.equal(body.get('randomId'), '5');
  assert.equal(body.get('specialInstruction'), input.value);
  assert.equal(body.get('draftRevision'), 'revision-five');
  assert.equal(body.get('calculationAck'), '2');
  assert.equal(input.defaultValue, input.value);
  assert.doesNotMatch(prescribe, /name="specialInstruction_</);
});

test('Enter finishes a dose edit without submitting the drug search form', () => {
  const { context } = cardFields();
  let prevented = 0;
  let blurred = 0;
  const field = { blur() { blurred++; } };
  for (const key of ['Tab', '1', 'Enter']) {
    context.finishDoseOnEnter({ key, preventDefault() { prevented++; } }, field);
    assert.equal(prevented, key === 'Enter' ? 1 : 0);
    assert.equal(blurred, prevented);
  }
  context.finishDoseOnEnter({ key: 'Enter', isComposing: true, preventDefault() { prevented++; } }, field);
  assert.equal(prevented, 1);
  assert.equal(blurred, 1);
});

test('a non-numeric inline Min or Max is refused on the card without a request', () => {
  for (const field of ['minimum_5', 'maximum_5']) {
    const s = cardFields();
    const el = s.element(field, { value: ' one ' });
    s.context.updateProperty(field);
    assert.deepEqual(s.requests, [], `${field}: a refused dose was still sent`);
    assert.deepEqual(s.alerts, ['dose "one"']);
    assert.equal(el.className, 'highlight');
    assert.equal(el.attributes['aria-invalid'], 'true');
  }
});

test('a rejected dose range blocks Save and Print until the maximum is corrected', () => {
  const s = cardFields();
  const card = s.element('set_5', {});
  const max = s.element('maximum_5', {value: '1', removeAttribute(name) { delete this.attributes[name]; }});
  s.context.document.querySelector = selector =>
    selector.endsWith('[aria-invalid="true"]') && max.attributes['aria-invalid'] === 'true' ? max : null;
  s.context.document.querySelectorAll = () => [card];

  s.context.updateProperty(max.id);
  s.requests[0].options.onFailure({status: 400, responseJSON: {error: 'INVALID_RX_DOSE_RANGE'}});
  assert.equal(s.alerts.at(-1), jsMsg.doseRangeInvalid);
  assert.equal(s.context.validateCardProperties(), false);

  max.value = '2';
  s.context.updateProperty(max.id);
  s.requests[1].options.onSuccess({status: 200, responseJSON: {calculationSequence: 1}});
  assert.equal(s.context.validateCardProperties(), true);
});

test('a numeric inline dose is sent, and a server refusal is explained', () => {
  const s = cardFields();
  s.element('minimum_5', { value: '0.5' });
  s.context.updateProperty('minimum_5');
  assert.equal(s.requests.length, 1);
  assert.equal(new URLSearchParams(s.requests[0].options.parameters).get('propertyValue'), '0.5');
  s.requests[0].options.onFailure({ status: 400, responseJSON: { error: 'INVALID_RX_DOSE' } });
  assert.deepEqual(s.alerts, ['dose "0.5"']);
  s.requests[0].options.onFailure({ status: 409, responseJSON: null });
  assert.equal(s.refused.length, 1, 'other refusals keep the generic message');
});

test('an unchanged stored dose with ten fractional digits can be revisited', () => {
  const s = cardFields();
  const saved = '0.0000000001';
  s.element('minimum_5', { value: saved, dataset: { storedDose: saved } });
  s.context.updateProperty('minimum_5');
  assert.equal(s.requests.length, 1);
  assert.equal(new URLSearchParams(s.requests[0].options.parameters).get('propertyValue'), saved);
});

test('a late answer for an older inline edit does not decide the field\'s invalid state', () => {
  const s = cardFields();
  const el = s.element('minimum_5', { value: '0.5' });
  s.context.updateProperty('minimum_5');
  el.value = '0.25';
  s.context.updateProperty('minimum_5');
  const [older, newer] = s.requests;
  newer.options.onFailure({ status: 400, responseJSON: { error: 'INVALID_RX_DOSE' } });
  assert.equal(el.attributes['aria-invalid'], 'true');
  el.removeAttribute = name => { delete el.attributes[name]; };
  older.options.onSuccess({ status: 200 });
  assert.equal(el.attributes['aria-invalid'], 'true', 'the older success cleared the newer refusal');
  older.options.onFailure({ status: 400, responseJSON: { error: 'INVALID_RX_DOSE' } });
  assert.equal(s.alerts.length, 1, 'a stale refusal raised a second alert');
});

test('a value refused on the card supersedes an older edit still in flight', () => {
  const s = cardFields();
  const el = s.element('maximum_5', { value: '2' });
  el.removeAttribute = name => { delete el.attributes[name]; };
  s.context.updateProperty('maximum_5');
  el.value = 'two';
  s.context.updateProperty('maximum_5');
  assert.equal(s.requests.length, 1, 'the refused value was sent');
  s.requests[0].options.onSuccess({ status: 200 });
  assert.equal(el.attributes['aria-invalid'], 'true', 'the older success cleared the card-side refusal');
});

test('a cleared pick-up field raises nothing; an invalid one names the entry and is cleared', () => {
  const s = cardFields();
  for (const kind of ['date', 'time']) {
    const blank = { value: '  ' };
    s.context.checkPickupField(blank, kind);
    assert.equal(blank.value, '');
  }
  assert.deepEqual(s.alerts, []);
  const date = { value: '2026-02-30' };
  s.context.checkPickupField(date, 'date');
  const time = { value: '25:00' };
  s.context.checkPickupField(time, 'time');
  assert.deepEqual(s.alerts, ['pick-up date "2026-02-30"', 'pick-up time "25:00"']);
  assert.equal(date.value, '');
  assert.equal(time.value, '');
  const valid = { value: ' 2026-10-18 ' };
  s.context.checkPickupField(valid, 'date');
  assert.equal(valid.value, '2026-10-18');
  assert.equal(s.alerts.length, 2);
});

test('the card wires the pick-up fields to checkPickupField, not the alerting checkDate.js', () => {
  assert.match(prescribe, /id="pickupDate_\$\{carlos:forHtmlAttribute\(rand\)\}"[\s\S]{0,160}data-pickup-kind="date" data-on-change="rx-card\.pickup-change"/);
  assert.match(prescribe, /id="pickupTime_\$\{carlos:forHtmlAttribute\(rand\)\}"[\s\S]{0,160}data-pickup-kind="time" data-on-change="rx-card\.pickup-change"/);
  assert.match(prescribeCardsJs, /'rx-card\.pickup-change':[\s\S]*?window\.checkPickupField\(control,\s*control\.dataset\.pickupKind \|\| 'date'\);/);
  assert.doesNotMatch(prescribe, /isValidDate\(this\.value\)|isValidTime\(this\.value\)/);
});

test('the written-date check refuses a day the calendar does not have', () => {
  const source = slice(searchDrug, '    function validateWrittenDate() {', '        return x;\n    }') + 'return x; }';
  const alerts = [];
  const run = value => {
    let focused = 0;
    const field = { val: () => value, focus() { focused++; } };
    const jQuery = arg => (typeof arg === 'string'
      ? { each(fn) { fn.call(field); } }
      : { val: () => value, focus() { focused++; } });
    const context = { jQuery, jsMsg: { ...jsMsg, dateNotOnCalendar: 'not a day "{0}"', writtenDateFuture: 'future' },
      RxInputValidation, alert: m => alerts.push(m), Date };
    vm.runInNewContext(source, context);
    return { ok: context.validateWrittenDate(), focused };
  };
  assert.deepEqual(run('2026-02-31'), { ok: false, focused: 1 });
  assert.deepEqual(alerts, ['not a day "2026-02-31"']);
  assert.equal(run('2026-02-28').ok, true);
  assert.equal(run('2026-02').ok, true, 'partial dates keep their meaning');
});

test('a Patient Dx Registry link fills the code box Save reads, and shows the description beside it', () => {
  const jsp = fs.readFileSync('src/main/webapp/WEB-INF/jsp/rx/SelectReason.jsp', 'utf8');
  const script = fs.readFileSync('src/main/webapp/js/rx/selectReason.js', 'utf8');
  const fields = {
    codeTxt: { value: '' },
    jsonDxSearch: { id: 'jsonDxSearch', value: '', title: '', style: {} },
    jsonDxSearchDescription: { textContent: '' },
  };
  const handlers = {};
  const listeners = {};
  const carlosPage = {
    start() {},
    on(type, map) { handlers[type] = map; },
  };
  const document = {
    getElementById: id => fields[id] || null,
    addEventListener: (type, fn) => { listeners[type] = fn; },
  };
  const context = vm.createContext({ carlosPage, document, window: {} });
  vm.runInContext(script, context);
  handlers.click['rx.assignPatientDx']({ dataset: { code: '401', name: 'ESSENTIAL HYPERTENSION' } });
  assert.equal(fields.jsonDxSearch.value, '401', 'Save validates this box as the ICD9 code');
  assert.equal(fields.codeTxt.value, '401');
  assert.equal(fields.jsonDxSearchDescription.textContent, 'ESSENTIAL HYPERTENSION');
  assert.equal(fields.jsonDxSearch.title, '401 - ESSENTIAL HYPERTENSION');
  listeners.input({ target: fields.jsonDxSearch });
  assert.equal(fields.jsonDxSearchDescription.textContent, '', 'typing another code clears the stale description');
  assert.equal(fields.codeTxt.value, '');
  assert.match(jsp, /<span id="jsonDxSearchDescription" aria-live="polite"><\/span>/);
});

test('the timeline form marks a submitted selection so an empty one is not a first visit', () => {
  const jsp = fs.readFileSync('src/main/webapp/WEB-INF/jsp/rx/chartDrugProfile.jsp', 'utf8');
  const assembler = fs.readFileSync('src/main/java/io/github/carlos_emr/carlos/prescript/web/ChartDrugProfileViewModelAssembler.java', 'utf8');
  assert.match(jsp, /<input type="hidden" name="selectionSubmitted" value="true"\/>/);
  assert.match(assembler, /boolean selectionSubmitted = "true"\.equals\(request\.getParameter\("selectionSubmitted"\)\);/);
  assert.match(assembler, /if \(selectionSubmitted \|\| request\.getParameterValues\("drug"\) != null\) \{/);
});

test('a refused inline field blocks Save until the server accepts its correction', () => {
  const s = cardFields();
  const el = s.element('minimum_5', { value: 'two', focus() { this.focused = true; } });
  s.context.document.querySelector = selector =>
    selector.includes('aria-invalid') && el.attributes['aria-invalid'] === 'true' ? el : null;
  el.removeAttribute = name => { delete el.attributes[name]; };
  s.context.updateProperty(el.id);
  assert.equal(s.context.validateCardProperties(), false);
  assert.equal(el.focused, true);
  assert.deepEqual(s.alerts, ['dose "two"', 'dose "two"']);
  el.value = '0.5';
  s.context.updateProperty(el.id);
  assert.equal(s.requests[0].options.synchronous, true, 'the correction must finish before Save reads the staged value');
  s.requests[0].options.onSuccess({status: 200});
  assert.equal(s.context.validateCardProperties(), true);
});

test('an accepted inline dose edit supersedes a pending quantity calculation', () => {
  const s = cardFields();
  const card = s.element('set_5', { _rxCalculationPending: true });
  const qty = s.element('quantity_5', { value: '30' });
  const max = s.element('maximum_5', { value: '2', removeAttribute() {} });
  const recalculated = [];
  s.context.updateQty = el => recalculated.push(el);
  s.context.updateProperty(max.id);
  assert.equal(card._rxPropertyVersions.maximum, 1);
  assert.equal(card._rxNeedsReconciliation, true);
  assert.equal(s.requests.length, 0, 'inline edits wait for the pending calculation');
  card._rxCalculationPending = false;
  card._rxPendingPropertyEdits[max.id]();
  s.requests[0].options.onSuccess({ status: 200 });
  assert.equal(card._rxNeedsReconciliation, false);
  assert.deepEqual(recalculated, [qty]);
});

test('a repeat edit waits for its pending calculation without requesting dose reconciliation and adopts its new sequence', () => {
  const s = cardFields();
  const card = s.element('set_5', { _rxCalculationPending: true, dataset: { calculationSequence: '1' } });
  const ack = s.element('calculationAck_5', { value: '1' });
  const repeats = s.element('repeats_5', { value: '2', removeAttribute() {} });
  s.context.updateProperty(repeats.id);
  assert.equal(s.requests.length, 0);
  assert.equal(Boolean(card._rxNeedsReconciliation), false);
  card._rxCalculationPending = false;
  ack.value = '2';
  card._rxPendingPropertyEdits[repeats.id]();
  assert.equal(new URLSearchParams(s.requests[0].options.parameters).get('calculationAck'), '2');
  s.requests[0].options.onSuccess({ status: 200, responseText: '{"calculationSequence":3}' });
  assert.equal(ack.value, '3');
  assert.equal(card._rxSequence, 3);
  assert.equal(card._rxObservedSequence, 3);
  assert.equal(card.dataset.calculationSequence, '3');
  assert.equal(Boolean(card._rxNeedsReconciliation), false);
});

test('a failed inline route edit blocks Save and Print until retried or confirmed', () => {
  const s = cardFields();
  const card = s.element('set_5', { _rxCalculationPending: false, _rxCalculationErrors: {} });
  const ack = s.element('calculationAck_5', { value: '1' });
  const route = s.element('route_5', {
    value: 'SL',
    focus() { this.focused = true; },
    removeAttribute(name) { delete this.attributes[name]; },
  });
  s.context.document.querySelector = selector =>
    selector.includes('aria-invalid') && route.attributes['aria-invalid'] === 'true' ? route : null;
  s.context.document.querySelectorAll = selector =>
    selector.includes('[id^="set_"]') ? [card] : [];

  s.context.updateProperty(route.id);
  s.requests[0].options.onFailure({ status: 503 });
  assert.equal(card._rxFailedPropertyEdits.route, true);
  assert.equal(route.attributes['aria-invalid'], 'true');
  assert.equal(s.context.validateCardProperties(), false, 'failed route edit must block Save and Print');
  assert.equal(route.focused, true);
  assert.deepEqual(s.alerts, ['refused']);

  // Even without DOM aria-invalid match, _rxFailedPropertyEdits still blocks Save/Print.
  delete route.attributes['aria-invalid'];
  assert.equal(s.context.validateCardProperties(), false);
  assert.deepEqual(s.alerts, ['refused', 'refused']);

  // Retrying route edit and getting 200 clears both aria-invalid and _rxFailedPropertyEdits.
  s.context.updateProperty(route.id);
  s.requests[1].options.onSuccess({ status: 200, responseText: '{"calculationSequence":2}' });
  assert.equal(route.attributes['aria-invalid'], undefined);
  assert.equal(Object.prototype.hasOwnProperty.call(card._rxFailedPropertyEdits, 'route'), false);
  assert.equal(ack.value, '2');
  assert.equal(s.context.validateCardProperties(), true);
});

test('an inline dose edit still reconciles when the prior calculation finishes before updateProperty succeeds', () => {
  const s = cardFields();
  const card = s.element('set_5', { _rxCalculationPending: true, dataset: { calculationSequence: '1' } });
  const ack = s.element('calculationAck_5', { value: '1' });
  const qty = s.element('quantity_5', { value: '30' });
  const max = s.element('maximum_5', { value: '2', removeAttribute() {} });
  const recalculated = [];
  s.context.updateQty = el => recalculated.push({ el, seq: card._rxSequence });
  s.context.updateProperty(max.id);
  // Prior calculation finishes before updateProperty completes
  assert.equal(s.requests.length, 0);
  card._rxCalculationPending = false;
  ack.value = '3';
  card._rxPendingPropertyEdits[max.id]();
  assert.equal(new URLSearchParams(s.requests[0].options.parameters).get('calculationAck'), '3');
  s.requests[0].options.onSuccess({ status: 200, responseJSON: { calculationSequence: 4 } });
  assert.equal(card._rxNeedsReconciliation, false);
  assert.equal(card._rxSequence, 4);
  assert.equal(card.dataset.calculationSequence, '4');
  assert.equal(ack.value, '3', 'acknowledgement waits for the reconciling updateQty response');
  assert.deepEqual(recalculated, [{ el: qty, seq: 4 }]);
});

test('an idle inline clinical edit advances card._rxSequence and calculationAck from the server sequence', () => {
  const s = cardFields();
  const card = s.element('set_5', { _rxSequence: 2, _rxCalculationPending: false, dataset: { calculationSequence: '2' } });
  const ack = s.element('calculationAck_5', { value: '2' });
  const freq = s.element('frequency_5', { value: 'BID', removeAttribute() {} });
  s.context.updateProperty(freq.id);
  s.requests[0].options.onSuccess({ status: 200, responseText: '{"calculationSequence":3}' });
  assert.equal(card._rxSequence, 3);
  assert.equal(card.dataset.calculationSequence, '3');
  assert.equal(ack.value, '3');
});


test('a stale inline edit sends its observed revision and acknowledgement and requires reopening', () => {
  const s = cardFields();
  const card = s.element('set_5', { _rxSequence: 7, _rxCalculationPending: false });
  const ack = s.element('calculationAck_5', { value: '2' });
  s.element('draftRevision_5', { value: 'window-b-draft' });
  const route = s.element('route_5', { value: 'SL', removeAttribute() {} });
  s.context.updateProperty(route.id);
  const parameters = new URLSearchParams(s.requests[0].options.parameters);
  assert.equal(parameters.get('draftRevision'), 'window-b-draft');
  assert.equal(parameters.get('calculationAck'), '2', 'an unacknowledged local sequence is not observed server state');
  s.requests[0].options.onFailure({status: 409, responseText: '{"error":"STALE_RX_STASH"}'});
  assert.equal(card._rxCalculationConflict, true);
  assert.equal(card.blocked, true);
  assert.equal(ack.value, '2');
  assert.equal(route.value, 'SL', 'the typed edit remains available');
  s.context.updateProperty(route.id);
  assert.equal(s.requests.length, 1, 'further edits cannot acknowledge a conflicted card');
});

test('a resumed inline dose validation refusal clears reconciliation without overwriting aria-invalid', () => {
  const s = cardFields();
  const card = s.element('set_5', { _rxCalculationPending: true, _rxCalculationErrors: {} });
  const qty = s.element('quantity_5', { value: '30' });
  const max = s.element('maximum_5', { value: '2', removeAttribute() {} });
  const recalculated = [];
  s.context.updateQty = el => recalculated.push(el);
  s.context.updateProperty(max.id);
  assert.equal(card._rxNeedsReconciliation, true);
  card._rxCalculationPending = false;
  const resume = card._rxPendingPropertyEdits[max.id];
  card._rxPendingPropertyEdits = {};
  resume();
  s.requests[0].options.onFailure({ status: 400, responseJSON: { error: 'INVALID_RX_DOSE' } });
  assert.equal(card._rxNeedsReconciliation, false);
  assert.equal(max.attributes['aria-invalid'], 'true');
  assert.deepEqual(recalculated, []);
  assert.equal(qty.value, '30');
});

test('a failed inline dose submission marks _rxFailedPropertyEdits and aria-invalid until an accepted retry', () => {
  const s = cardFields();
  const card = s.element('set_5', { _rxCalculationPending: false, _rxCalculationErrors: {} });
  const min = s.element('minimum_5', { value: '0.5', removeAttribute(name) { delete this.attributes[name]; } });
  s.context.updateProperty(min.id);
  s.requests[0].options.onFailure({ status: 500 });
  assert.equal(min.attributes['aria-invalid'], 'true');
  assert.equal(card._rxFailedPropertyEdits.minimum, true);

  s.context.updateProperty(min.id);
  s.requests[1].options.onSuccess({ status: 200 });
  assert.equal(min.attributes['aria-invalid'], undefined);
  assert.equal(Object.prototype.hasOwnProperty.call(card._rxFailedPropertyEdits, 'minimum'), false);
});

test('a follow-up inline edit uses observed server sequence even when reconciling updateQty failed', () => {
  const s = cardFields();
  const card = s.element('set_5', { _rxCalculationPending: true, dataset: { calculationSequence: '1' } });
  const ack = s.element('calculationAck_5', { value: '1' });
  s.element('quantity_5', { value: '30' });
  const max = s.element('maximum_5', { value: '2', removeAttribute() {} });
  s.context.updateQty = () => { /* simulate reconciling updateQty failing with HTTP 500 */ };

  s.context.updateProperty(max.id);
  card._rxCalculationPending = false;
  card._rxPendingPropertyEdits[max.id]();
  s.requests[0].options.onSuccess({ status: 200, responseJSON: { calculationSequence: 2 } });
  assert.equal(ack.value, '1', 'Save ack stays withheld until reconciling updateQty succeeds');
  assert.equal(card._rxObservedSequence, 2);

  // Next inline edit must send calculationAck=2 (not stale 1) to avoid false 409 self-conflict.
  const freq = s.element('frequency_5', { value: 'TID', removeAttribute() {} });
  s.context.updateProperty(freq.id);
  assert.equal(new URLSearchParams(s.requests[1].options.parameters).get('calculationAck'), '2');
});

for (const [typed, reply, expected] of [['', { restoredValue: '3' }, '3'], ['0', {}, '0']]) {
  test(`leaving Repeats with ${typed || 'a blank'} submits ${expected} on Save`, () => {
    const s = cardFields();
    s.element('set_5', { _rxCalculationPending: false, _rxCalculationErrors: {} });
    const repeats = s.element('repeats_5', { value: '3', textContent: '', removeAttribute() {} });
    repeats.value = typed;
    s.context.updateProperty(repeats.id);
    s.requests[0].options.onSuccess({ status: 200, responseJSON: reply });
    assert.equal(repeats.value, expected);
    assert.equal(repeats.textContent, '');
    const form = s.element('drugForm', { inputs: [repeats] });
    repeats.name = repeats.id;
    Object.assign(s.context, {
      URLSearchParams, FormData: class extends URLSearchParams {
        constructor(submitted) {
          assert.equal(submitted, form);
          super(submitted.inputs.map(input => [input.name, input.value]));
        }
      }, validateCardProperties: () => true, validateWrittenDate: () => true, validateRxDate: () => true,
      checkMedTerm: () => true, setPharmacyId() {}, reportRefusedSave() {},
    });
    const save = slice(searchDrug, 'function updateSaveAllDrugsContinue()', 'function showRxRecoveryNotice(');
    vm.runInNewContext(save.replace(/<%[\s\S]*?%>/g, ''), s.context);
    s.context.updateSaveAllDrugsContinue();
    assert.equal(new URLSearchParams(s.requests.at(-1).options.postBody).get('repeats_5'), expected);
  });
}

test('blank inline dose restores server staged dose and invalid duration sets aria-invalid', () => {
  const s = cardFields();
  const card = s.element('set_5', { _rxCalculationPending: false, _rxCalculationErrors: {} });
  const min = s.element('minimum_5', { value: '', removeAttribute(name) { delete this.attributes[name]; } });
  s.context.updateProperty(min.id);
  s.requests[0].options.onSuccess({ status: 200, responseJSON: { restoredValue: '1.5' } });
  assert.equal(min.value, '1.5');
  assert.equal(min.attributes['aria-invalid'], undefined);

  const dur = s.element('duration_5', { value: '2 weeks', removeAttribute(name) { delete this.attributes[name]; } });
  s.context.updateProperty(dur.id);
  s.requests[1].options.onFailure({ status: 400, responseText: '{"error":"INVALID_RX_DURATION"}' });
  assert.equal(dur.attributes['aria-invalid'], 'true');
  assert.equal(card._rxFailedPropertyEdits.duration, true);
});

test('inline Min edit clamping Max updates both dose fields before accepting calculationAck and leaves unclamped Max unchanged', () => {
  const s = cardFields();
  const events = [];
  const card = s.element('set_5', {
    _rxCalculationPending: false,
    _rxFailedPropertyEdits: { maximum: true },
    dataset: { calculationSequence: '1' },
  });
  let ackVal = '1';
  const ack = s.element('calculationAck_5', {});
  Object.defineProperty(ack, 'value', {
    get() { return ackVal; },
    set(v) { events.push(['ack', v]); ackVal = v; },
  });
  let minText = '2';
  const min = s.element('minimum_5', {
    removeAttribute(name) { delete this.attributes[name]; },
  });
  Object.defineProperty(min, 'value', {
    get() { return minText; },
    set(v) { events.push(['min', v]); minText = v; },
  });
  let maxText = '1';
  const max = s.element('maximum_5', {
    attributes: { 'aria-invalid': 'true' },
    _rxInvalidMessage: 'stale',
    removeAttribute(name) { delete this.attributes[name]; },
  });
  Object.defineProperty(max, 'value', {
    get() { return maxText; },
    set(v) { events.push(['max', v]); maxText = v; },
  });

  s.context.updateProperty(min.id);
  s.requests[0].options.onSuccess({ status: 200, responseText: '{"calculationSequence":2,"takeMin":"2","takeMax":"2"}' });
  assert.equal(min.value, '2');
  assert.equal(max.value, '2');
  assert.equal(min.dataset.storedDose, '2');
  assert.equal(max.dataset.storedDose, '2');
  assert.equal(max.attributes['aria-invalid'], undefined);
  assert.equal(max._rxInvalidMessage, undefined);
  assert.equal(Object.prototype.hasOwnProperty.call(card._rxFailedPropertyEdits, 'maximum'), false);
  assert.equal(ack.value, '2');
  assert.deepEqual(events, [['min', '2'], ['max', '2'], ['ack', '2']],
    'both dose fields must reflect the clamped server state before calculationAck is accepted');

  // When a follow-up Min edit does not exceed Max, displayed Max stays unchanged.
  maxText = '4';
  minText = '3';
  s.context.updateProperty(min.id);
  s.requests[1].options.onSuccess({ status: 200, responseText: '{"calculationSequence":3}' });
  assert.equal(min.value, '3');
  assert.equal(max.value, '4');
  assert.equal(ack.value, '3');

  // If a newer queued maximum_5 edit is still pending during drain, do not clobber its text.
  maxText = '5';
  minText = '2';
  card._rxPendingPropertyEdits = { maximum_5: () => {} };
  s.context.updateProperty(min.id);
  s.requests[2].options.onSuccess({ status: 200, responseText: '{"calculationSequence":4,"takeMin":"2","takeMax":"2"}' });
  assert.equal(max.value, '5', 'a queued maximum_5 edit must not be overwritten by an earlier clamped Min response');
});

test('programmatic instruction insertion and autocomplete refresh the dose notation advisory', () => {
  const source = slice(searchDrugJs, '    function addInstruction(content, randomId) {', '    function addSpecialInstruction(');
  const parsed = [];
  const elements = {};
  const document = { getElementById: id => elements[id] };
  elements.instructions_9 = { id: 'instructions_9', value: '', ownerDocument: document };
  elements.rxDoseNotation_9 = { id: 'rxDoseNotation_9', textContent: '', dataset: { message: 'Check decimal dose notation' } };
  const context = {
    document,
    RxInputValidation,
    parseIntr: el => parsed.push(el.value),
  };
  context.window = context;
  vm.runInNewContext(source, context);
  context.addInstruction('Take .5 tablet daily', '9');
  assert.equal(elements.rxDoseNotation_9.textContent, 'Check decimal dose notation');
  assert.deepEqual(parsed, ['Take .5 tablet daily']);
  context.addInstruction('Take 0.5 tablet daily', '9');
  assert.equal(elements.rxDoseNotation_9.textContent, '');
  assert.match(prescribeCardsJs, /window\.RxInputValidation\.showDoseNotation\(this,\s*'rxDoseNotation_'\s*\+\s*this\.id\.split\('_'\)\[1\]\)/);
});

test('calculateRxData skips updateQty and clears drug price when parseIntr leaves quantity blank', () => {
  const source = slice(searchDrugJs, '    function useFav2', '    function delete2(');
  const updated = [];
  const cleared = [];
  const elements = {
    instructions_88: { id: 'instructions_88', value: 'Use as discussed' },
    quantity_88: { id: 'quantity_88', value: '' },
  };
  const context = {
    Math, ctx: '/carlos', renderRxStage() {}, reportRefusedRequest() {}, beginInsertedCards() {},
    parseIntr() { return true; },
    updateQty(el) { updated.push(el.id); },
    clearDrugPrice(id) { cleared.push(id); },
    document: { getElementById: id => elements[id] },
    CarlosAjax: { updater() {} },
  };
  context.window = context;
  vm.runInNewContext(source, context);
  context.calculateRxData('88', null, false);
  assert.deepEqual(updated, [], 'blank quantity after parseIntr must not send a second updateQty');
  assert.deepEqual(cleared, ['cost_88']);

  elements.quantity_88.value = '20';
  context.calculateRxData('88', null, false);
  assert.deepEqual(updated, ['quantity_88']);
});
