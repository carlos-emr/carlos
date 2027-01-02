/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const vm = require('node:vm');
const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/rx/WriteScript.jsp'), 'utf8');
const js = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/rx/writeScript.js'), 'utf8');
const assembler = fs.readFileSync(path.join(__dirname, '../src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScriptViewModelAssembler.java'), 'utf8');
const linkedFileTag = fs.readFileSync(path.join(__dirname, '../src/main/java/io/github/carlos_emr/carlos/utility/tld/LinkedFileTag.java'), 'utf8');
const legacySigPath = path.join(__dirname, '../src/main/webapp/share/javascript/rx-legacy-sig.js');
const legacySigSource = fs.readFileSync(legacySigPath, 'utf8');
const RxLegacySig = require(legacySigPath);

function functionSource(name, next) {
  const start = js.indexOf(`function ${name}(`);
  const end = js.indexOf(next, start);
  assert.ok(start >= 0 && end > start, `missing function ${name}..${next}`);
  return js.slice(start, end);
}

// Mirrors StagedSigCalculator.previewLegacyQuantity for unit-testing WriteScript.jsp's POST preview client.
function stubPreviewServer(options = {}) {
  const requests = [];
  const PERIODIC = {Q1WEEK: 7n, Q2WEEK: 14n, Q1MONTH: 30n, Q3MONTH: 90n, 'TWICE WEEKLY': 7n};
  const UNIT_DAYS = {D: 1n, W: 7n, M: 30n};
  const HOURLY = /^Q(?:1|2|1-2|3-4|4|4-6|6|8|12)H$/;
  const DEFAULT_RATES = {OD: [1n, 1n], BID: [2n, 1n], TID: [3n, 1n], QID: [4n, 1n], Q8H: [3n, 1n], Q6H: [4n, 1n], Q4H: [6n, 1n], Q12H: [2n, 1n]};
  const parseDecimal = raw => {
    const t = String(raw || '').trim();
    if (!/^(?:\d+(?:\.\d+)?|\.\d+)$/.test(t)) return null;
    const dot = t.indexOf('.');
    const whole = dot >= 0 ? t.slice(0, dot) : t;
    const frac = dot >= 0 ? t.slice(dot + 1) : '';
    return [BigInt((whole || '0') + frac), 10n ** BigInt(frac.length)];
  };
  const parseRatio = (raw, exact) => {
    if (exact && /^\s*\d+(?:\.\d+)?\s*\/\s*\d+(?:\.\d+)?\s*$/.test(exact)) {
      const [num, den] = exact.split('/').map(parseDecimal);
      if (num && den && den[0] > 0n) return [num[0] * den[1], num[1] * den[0]];
    }
    return parseDecimal(raw);
  };
  const ceilDiv = (n, d) => (n + d - 1n) / d;
  const computeOne = (dose, exact, rate, duration, code, unit, sites) => {
    const scale = UNIT_DAYS[String(unit || '').trim().toUpperCase()];
    if (!scale || (sites !== 1 && sites !== 2)) return null;
    const f = String(code || '').trim().toUpperCase();
    const periodic = PERIODIC[f];
    const d = parseRatio(dose, exact);
    const c = parseDecimal(duration);
    let v = periodic ? [f === 'TWICE WEEKLY' ? 2n : 1n, 1n] : (parseDecimal(rate) || DEFAULT_RATES[f] || null);
    if (!d || !c || !v || d[0] <= 0n || c[0] <= 0n || v[0] <= 0n) return null;
    let admins = scale * v[0] * c[0];
    let denom = (periodic || 1n) * v[1] * c[1];
    if (periodic || HOURLY.test(f)) {
      admins = ceilDiv(admins, denom);
      denom = 1n;
    }
    const total = ceilDiv(BigInt(sites) * d[0] * admins, d[1] * denom);
    return total > 0n && total <= 9007199254740991n ? Number(total) : null;
  };
  const pending = [];
  return {
    requests,
    pending,
    request(url, opts) {
      const entry = {url, options: opts, synchronous: opts.synchronous};
      requests.push(entry);
      assert.equal(opts.method, 'POST');
      const p = new URLSearchParams(opts.parameters);
      assert.equal(p.has('parameterValue'), false);
      const finish = override => {
        if (override && override.failStatus) {
          if (typeof opts.onFailure === 'function') opts.onFailure({status: override.failStatus});
          return;
        }
        if (options.failStatus) {
          if (typeof opts.onFailure === 'function') opts.onFailure({status: options.failStatus});
          return;
        }
        const sites = Number(p.get('sites') || '1');
        const calDep = p.get('calendarDependent') === 'true';
        const exactMin = p.get('useExactMin') === 'true' ? options.frm?.takeMin?.dataset?.exactDose : null;
        const exactMax = p.get('useExactMax') === 'true' ? options.frm?.takeMax?.dataset?.exactDose : null;
        const min = calDep ? null : computeOne(p.get('takeMin'), exactMin, p.get('dailyMin'), p.get('duration'), p.get('frequencyCode'), p.get('durationUnit'), sites);
        const max = calDep ? null : computeOne(p.get('takeMax'), exactMax, p.get('dailyMax'), p.get('duration'), p.get('frequencyCode'), p.get('durationUnit'), sites);
        const available = min !== null && max !== null && max >= min;
        const base = {
          available,
          suggestedMin: available ? min : null,
          suggestedMax: available ? max : null,
          administrationUnit: options.administrationUnit || '',
          canRedrawFromFields: !calDep && sites !== 0,
        };
        const notice = typeof options.quantityNotice === 'function'
          ? options.quantityNotice(p, base)
          : (options.quantityNotice || '');
        const payload = {...base, quantityNotice: notice, ...(override && override.payload ? override.payload : {})};
        if (typeof opts.onSuccess === 'function') {
          opts.onSuccess({status: 200, responseJSON: payload, responseText: JSON.stringify(payload)});
        }
      };
      if (options.async && opts.synchronous !== true) {
        pending.push({url, opts, params: p, deliver: payload => finish({payload}), fail: status => finish({failStatus: status})});
        return;
      }
      finish();
    },
  };
}

// Browsers discard a nested <form> start tag, assigning its action/patient controls to the
// editor instead. RadioNodeList.value cannot select hidden action controls, so Print then
// refreshes with HTTP200 without saving anything. Check the actual JSP form boundaries.
test('legacy editor and stash forms are balanced siblings with distinct action/patient fields', () => {
  const tags = [...jsp.matchAll(/<\/?form\b[^>]*>/gi)];
  let current = null;
  const forms = new Map();
  for (const tag of tags) {
    if (/^<\/form/i.test(tag[0])) {
      assert.ok(current, 'orphan form closing tag');
      forms.set(current.name, jsp.slice(current.start, tag.index));
      current = null;
    } else {
      assert.equal(current, null, 'nested form: browser will merge unrelated action fields');
      const name = tag[0].match(/\bid="([^"]+)"/);
      assert.ok(name, 'form has no stable id');
      current = {name: name[1], start: tag.index};
    }
  }
  assert.equal(current, null, 'unclosed editor form');
  assert.deepEqual([...forms.keys()], ['addFavoriteWriteScriptForm', 'RxStashForm', 'frm']);
  for (const name of ['RxStashForm', 'frm']) {
    assert.equal((forms.get(name).match(/name="demographicNo"/g) || []).length, 1);
  }
  assert.equal((forms.get('frm').match(/name="action"/g) || []).length, 1);
  assert.doesNotMatch(forms.get('RxStashForm'), /name="action"/);
  assert.match(forms.get('frm'), /name="randomId"/);
  assert.match(forms.get('frm'), /name="draftRevision"/);
  assert.match(forms.get('frm'), /name="draftRevision_\$\{carlos:forHtmlAttribute\(draftCard\.randomId\)\}"/);
  assert.match(forms.get('frm'), /name="quantity"/);
  assert.match(forms.get('frm'), /name="special"/);
  assert.match(forms.get('RxStashForm'), /name="RxStashForm"/);
  assert.match(forms.get('RxStashForm'), /name="randomId"/);
  assert.match(forms.get('RxStashForm'), /name="draftRevision"/);
  assert.doesNotMatch(forms.get('RxStashForm'), /name="stashId"/);
  const links = jsp.match(/data-on-click="rx-write\.submit-pending"/g);
  assert.equal(links.length, 3);
  for (const tag of jsp.match(/<a\b[^>]*data-on-click="rx-write\.submit-pending"[^>]*>/g)) {
    assert.match(tag, /data-row-id="\$\{carlos:forHtmlAttribute\(rx\.randomId\)\}"/);
    assert.match(tag, /data-draft-revision="\$\{carlos:forHtmlAttribute\(rx\.draftRevision\)\}"/);
    assert.doesNotMatch(tag, /loopStatus\.index/);
  }
});

test('legacy favourite posts the selected card key, revision and calculation acknowledgement', () => {
  const form = {action: '/carlos/rx/addFavorite'};
  const fields = {draftRevision_83: 'selected revision', calculationAck_83: '3',
    draftRevision_12: 'other revision', calculationAck_12: '7'};
  const requests = [];
  const context = {
    msgs: {},
    frm: {elements: {namedItem(name) { return {value: fields[name]}; }}},
    prompt: () => 'Favourite & dose',
    alert() {},
    document: {getElementById(id) {
      assert.equal(id, 'addFavoriteWriteScriptForm');
      return form;
    }},
    FormData: function (submitted) {
      assert.equal(submitted, form);
      return [['demographicNo', '1001'], ['randomId', ''], ['favoriteName', '']];
    },
    URLSearchParams,
    CarlosAjax: {request(url, options) { requests.push({url, options}); }},
  };
  context.window = context;
  vm.runInNewContext(functionSource('addFavorite', 'function getRenalDosingInformation('), context);
  context.addFavorite('83', 'Synthetic drug');
  assert.equal(requests.length, 1);
  const {url, options} = requests[0];
  assert.equal(url, form.action);
  assert.equal(options.method, 'post');
  assert.deepEqual(Object.fromEntries(new URLSearchParams(options.parameters)), {
    demographicNo: '1001', randomId: '83', favoriteName: 'Favourite & dose',
    draftRevision: 'selected revision', calculationAck: '3',
  });
});

function editorControl(value) {
  return {value, defaultValue: value, setAttribute(name, state) { this[name] = state; }, focus() { this.focused = true; }};
}

function editorSubmission(quantity, duration = '7.0', unit = 'D', originalQuantity = '30') {
  const errors = {durationError: {hidden: true}, quantityError: {hidden: true}};
  const frm = {
    elements: {action: {value: ''}}, action: '/carlos/rx/writeScript',
    repeat: {value: ''}, quantity: {...editorControl(quantity), defaultValue: originalQuantity},
    duration: {value: duration}, txtDuration: editorControl(duration), cmbDuration: editorControl('Other'),
    durationUnit: {value: unit}, rxDate: {value: '2026-09-28'},
    submit() { this.submission = {action: this.elements.action.value, repeat: this.repeat.value, quantity: this.quantity.value}; },
  };
  const context = {frm, msgs: {}, RxLegacySig, oscarLog() {}, alert() {}, document: {getElementById: id => errors[id]}};
  context.window = context;
  vm.runInNewContext(functionSource('submitForm', 'function changeDuration('), context);
  return {submit: context.submitForm, frm, errors};
}

for (const action of ['update', 'updateAddAnother', 'updateAndPrint']) {
  test(`legacy ${action} sets its own action control before native form submission`, () => {
    for (const qty of ['2', '2.5', '.25', '30', '7.50', '0.5', '.5', '1/2', '3/04', '0.001']) {
      const {submit, frm, errors} = editorSubmission(qty);
      submit(action);
      assert.deepEqual(frm.submission, {action, repeat: '', quantity: qty});
      frm.repeat.value = '0';
      submit(action);
      assert.deepEqual(frm.submission, {action, repeat: '0', quantity: qty});
      assert.equal(errors.quantityError.hidden, true);
    }
  });
}

test('legacy Save and Print identifies invalid dispense amounts inline and accepts corrections', () => {
  assert.doesNotMatch(jsp.match(/<input type="text" name="quantity"[^>]*>/)[0], /onkeypress/);
  assert.match(jsp, /id="quantityError" role="alert" hidden(?:="hidden")?/);
  for (const qty of ['', '   ', '.', 'abc', '-5', '1.2.3', '1/0', '1/00', '2.5.7', '1/2/3', 'two', '-2']) {
    const {submit, frm, errors} = editorSubmission(qty);
    submit('updateAndPrint');
    assert.equal(frm.submission, undefined);
    assert.equal(frm.quantity.focused, true);
    assert.equal(frm.quantity['aria-invalid'], 'true');
    assert.equal(errors.quantityError.hidden, false);
    frm.quantity.value = '1/2';
    submit('updateAndPrint');
    assert.equal(errors.quantityError.hidden, true);
    assert.equal(frm.quantity['aria-invalid'], 'false');
    assert.equal(frm.submission.quantity, '1/2');
  }
  const halfMonth = editorSubmission('2.5', '0.50', 'M');
  halfMonth.submit('updateAndPrint');
  assert.equal(halfMonth.frm.submission.action, 'updateAndPrint');
  const {submit, frm} = editorSubmission('2 to 3', '', 'D', '2 to 3');
  submit('updateAndPrint');
  assert.equal(frm.submission.quantity, '2 to 3');
});

test('legacy Save and Print reports unrepresentable courses before submitting the form', () => {
  assert.match(jsp, /id="durationError" role="alert" hidden(?:="hidden")?/);
  for (const [course, unit] of [['7.5', 'D'], ['seven', 'D'], ['-7', 'D'], ['2147483648', 'D'], ['100000', 'M']]) {
    const {submit, frm, errors} = editorSubmission('30', course, unit);
    submit('updateAndPrint');
    assert.equal(frm.submission, undefined);
    assert.equal(frm.txtDuration.focused, true);
    assert.equal(errors.durationError.hidden, false);
    frm.duration.value = '7.00';
    submit('updateAndPrint');
    assert.equal(errors.durationError.hidden, true);
    assert.equal(frm.submission.action, 'updateAndPrint');
  }
});

test('legacy favorite keeps its recorded course and asks for an end date when its length is unknown', () => {
  for (const [duration, unit, needsEnd] of [['1.5', 'W', false], ['until reviewed', '', true]]) {
    const {submit, frm, errors} = editorSubmission('30', duration, unit);
    frm.duration.dataset = {favoriteDuration: duration, favoriteUnit: unit};
    if (needsEnd) {
      frm.endDate = {value: '', reportValidity() { return !!this.value && this.value >= this.min; }};
      submit('updateAndPrint');
      assert.equal(frm.submission, undefined);
      frm.endDate.value = '2026-09-27';
      submit('updateAndPrint');
      assert.equal(frm.submission, undefined);
      frm.endDate.value = '2026-10-10';
    }
    submit('updateAndPrint');
    assert.equal(frm.submission?.action, 'updateAndPrint');
    assert.equal(errors.durationError.hidden, true);
    frm.txtDuration.value = frm.duration.value = 'new text';
    delete frm.submission;
    submit('updateAndPrint');
    assert.equal(frm.submission, undefined);
    assert.equal(errors.durationError.hidden, false);
  }
  // Clearing the text falls back to the time-based supply, including repeats. An explicit
  // seven-day correction still calculates its own end, even on a card with the date control.
  const {submit, frm} = editorSubmission('30 days', '', 'D', '30 days');
  frm.duration.dataset = {favoriteDuration: 'until reviewed', favoriteUnit: ''};
  frm.unitName = {value: 'Days'};
  frm.repeat.value = '1';
  frm.rxDate.value = '9999-11-30';
  frm.endDate = {value: '', dataset: {stagedQuantity: '30'},
    reportValidity() { return !!this.value && this.value >= this.min; }};
  submit('updateAndPrint');
  assert.equal(frm.submission, undefined);
  frm.endDate.value = '9999-12-15';
  submit('updateAndPrint');
  assert.equal(frm.submission?.action, 'updateAndPrint');
  delete frm.submission;
  frm.endDate.value = '';
  frm.duration.value = '7';
  submit('updateAndPrint');
  assert.equal(frm.submission?.action, 'updateAndPrint');
  delete frm.submission;
  frm.duration.value = '';
  frm.unitName.value = 'weeks';
  frm.repeat.value = '9';
  frm.rxDate.value = '9999-12-24';
  frm.quantity.value = '0.1';
  submit('updateAndPrint');
  assert.equal(frm.submission?.action, 'updateAndPrint', 'one tenth of a week for ten fills is exactly seven days');
  for (const amount of ['0.10000000000000000001', '4294967296', '2/19']) {
    delete frm.submission;
    frm.quantity.value = amount;
    submit('updateAndPrint');
    assert.equal(frm.submission, undefined, amount);
  }
  const endDateBranch = jsp.match(/<c:if test="\$\{writeScriptView\.endDateRequired\}">([\s\S]*?)<\/c:if>/);
  assert.ok(endDateBranch, 'missing conditional for a favorite requiring an end date');
  assert.match(endDateBranch[1], /<input type="date" id="endDate" name="endDate" required(?:="required")?\b/);
  assert.match(endDateBranch[1], /data-staged-quantity="\$\{carlos:forHtmlAttribute\(writeScriptView\.stagedQuantity\)\}"/);
  assert.match(assembler, /DoseText\.ofNumericText\(stagedDose\.getQuantity\(\)\)/);
});

test('stash edit/delete posts its separate named form to the address of the operation', () => {
  const editorAction = {value: 'updateAndPrint'};
  const submitted = [];
  const form = {elements: {randomId: {value: ''}, draftRevision: {value: ''}},
    submit() { submitted.push({url: this.action, randomId: this.elements.randomId.value, revision: this.elements.draftRevision.value}); }};
  const context = {ctx: '/carlos', document: {forms: {RxStashForm: form, frm: {elements: {action: editorAction}}}}, oscarLog() {}};
  vm.runInNewContext(functionSource('submitPending', 'function showDrugInfo('), context);
  context.submitPending('2345', 'draft-b', 'editStashCard');
  context.submitPending('7890', 'draft-c', 'deleteStashCard');
  assert.deepEqual(submitted, [{url: '/carlos/rx/editStashCard', randomId: '2345', revision: 'draft-b'},
    {url: '/carlos/rx/deleteStashCard', randomId: '7890', revision: 'draft-c'}]);
  assert.equal(editorAction.value, 'updateAndPrint');
});

// The encoder's quote/attribute behavior is covered by CarlosEncodeTagUnitTest; guard the
// actual legacy link against reverting to raw EL or using a JavaScript-only context here.
// A javascript: href is percent-decoded before it runs, which undoes any encoding inside it, so
// the link carries the drug-info URL and its onclick opens the popup.
test('drug-info link encodes stored generic names and DINs for its URL and its JavaScript attribute', () => {
  const link = jsp.split('\n').find(line => line.includes('data-on-click="rx-write.drug-info"'));
  assert.ok(link, 'drug-info link');
  assert.ok(link.includes('href="${carlos:forHtmlAttribute(rx.drugInfoUrl)}"'));
  assert.ok(link.includes('data-gn="${carlos:forHtmlAttribute(rx.genericName)}"'));
  assert.ok(link.includes('data-din="${carlos:forHtmlAttribute(rx.regionalIdentifier)}"'));
  assert.match(assembler, /\/rx\/drugInfo\?GN=" \+ SafeEncode\.forUriComponent/);
  assert.match(assembler, /"&DIN=" \+ SafeEncode\.forUriComponent\(din\)/);
  assert.match(js, /'rx-write\.drug-info':[\s\S]*?event\.preventDefault\(\);[\s\S]*?showDrugInfo\(control\.dataset\.gn \|\| '', control\.dataset\.din \|\| ''\);/);
  assert.match(js, /function showDrugInfo\(gn, din\)[\s\S]*?encodeURIComponent\(gn \|\| ''\)[\s\S]*?encodeURIComponent\(din\)/);
  assert.ok(!jsp.includes('href="javascript:ShowDrugInfo('));
  assert.ok(!jsp.includes(`ShowDrugInfo('\${rx2.genericName}'`));
});

test('every persisted editor input is initialized from its model with an encoded value', () => {
  const propFor = {
    GCN_SEQNO: 'gcnSeqNo',
    repeat: 'recordedRepeat',
  };
  for (const field of ['GCN_SEQNO', 'atcCode', 'regionalIdentifier', 'dosage', 'genericName',
    'brandName', 'rxDate', 'takeMin', 'takeMax', 'duration', 'quantity', 'unitName', 'repeat',
    'lastRefillDate', 'outsideProviderName', 'outsideProviderOhip', 'writtenDate']) {
    const start = jsp.indexOf(`name="${field}"`);
    const value = jsp.indexOf('value="${carlos:forHtmlAttribute(writeScriptView.', start);
    assert.ok(start > 0 && value > start, `missing encoded value for ${field}`);
    const binding = jsp.slice(start, jsp.indexOf('/>', value));
    const prop = propFor[field] || field;
    assert.ok(binding.includes(`writeScriptView.${prop}`), `expected writeScriptView.${prop} for ${field}`);
    assert.ok(!binding.includes('<input', 1), `value belongs to another field: ${field}`);
  }
  assert.match(assembler, /recordedRepeat = rx\.getRecordedRepeat\(\);/);
  assert.match(assembler, /Objects\.toString\(recordedRepeat, ""\)/);
  assert.match(jsp, /<c:if test="\$\{empty writeScriptView\.recordedRepeat\}"><option value=""><\/option><\/c:if>/);
  for (const field of ['customName', 'special']) {
    assert.match(jsp, new RegExp('name="' + field + '"[^>]*><carlos:encode value="\\$\\{writeScriptView\\.'
      + field + '\\}" context="html"/>'));
  }
  for (const field of ['prn', 'nosubs', 'customInstr']) {
    assert.ok(jsp.includes(`name="${field}" value="true" <c:if test="\${writeScriptView.${field}}">checked="checked"</c:if>`));
  }
  assert.match(assembler, /thisForm\.setShortTerm\(rx\.getShortTerm\(\)\)/);
  assert.match(jsp, /name="shortTerm" value="\$\{carlos:forHtmlAttribute\(writeScriptView\.shortTerm\)\}"/);
  assert.match(jsp, /name="dispenseInternal" value="\$\{carlos:forHtmlAttribute\(writeScriptView\.dispenseInternal\)\}"/);
  assert.ok(!jsp.includes('customQty(<%=quan%>)'), 'quantity was emitted as executable JavaScript');
});

test('the legacy prescription directions textarea has a visible label and records manual corrections', () => {
  assert.match(jsp, /<label for="special"><fmt:message key="WriteScript.special"\/>:<\/label>/);
  assert.match(jsp, /<textarea id="special" name="special"[^>]*data-on-input="rx-write\.special-input"/);
  assert.match(js, /'rx-write\.special-input': function \(control\) \{\s*recordManualPrescriptionText\(control\);\s*\}/);
});

test('initialization retains known and historical select values without adding HTML', () => {
  const durationUnits = jsp.match(/<select\s+name="durationUnit"[^>]*>([\s\S]*?)<\/select>/)[1];
  const missingUnitBranch = durationUnits.match(/<c:if test="\$\{writeScriptView\.showBlankDurationUnit\}">([\s\S]*?)<\/c:if>/);
  assert.ok(missingUnitBranch, 'missing duration unit on a favorite');
  assert.match(missingUnitBranch[1], /<option value="" selected(?:="selected")?>/);
  assert.match(assembler, /stagedDose != null && stagedDose\.isFavoriteCourse\(\) && StringUtils\.isEmpty\(stagedDose\.getDurationUnit\(\)\)/);
  assert.match(durationUnits, /<option value="D">/);
  const context = {Option: function(text, value) { return {text, value}; }};
  vm.runInNewContext(functionSource('restoreEditorSelect', 'function refreshSuggestedQuantity('), context);
  for (const expected of ['BID', '', `historic <dose> '&`]) {
    const options = [{value: 'BID'}];
    let selected = 'BID';
    const select = {add(option) { options.push(option); },
      get value() { return selected; },
      set value(value) { selected = options.some(option => option.value === value) ? value : ''; }};
    context.restoreEditorSelect(select, expected);
    assert.equal(select.value, expected);
    assert.equal(options.length, expected === 'BID' || expected === '' ? 1 : 2);
    if (options.length === 2) assert.equal(options[1].text, expected);
  }
});

test('the full rubbing method reopens without duplication and a historical Rub remains selectable', () => {
  const canonical = jsp.match(/<option value="([^"]+)">Rub well in<\/option>/)[1];
  assert.equal(canonical, 'Rub well in');
  const context = {Option: function(text, value) { return {text, value}; }};
  vm.runInNewContext(functionSource('restoreEditorSelect', 'function refreshSuggestedQuantity('), context);
  const options = [canonical];
  let selected = canonical;
  const select = {add: option => options.push(option.value), get value() { return selected; },
    set value(value) { selected = options.includes(value) ? value : ''; }};
  context.restoreEditorSelect(select, canonical);
  assert.deepEqual(options, [canonical]);
  context.restoreEditorSelect(select, 'Rub');
  assert.deepEqual(options, [canonical, 'Rub']);
  assert.equal(select.value, 'Rub');
});

test('page load never recalculates or rewrites clinical fields and preserves an OHIP-only provider', () => {
  const frm = {quantity: {value: '018'}, special: {value: 'Keep exact instructions <&>'},
    outsideProviderName: {value: ''}, outsideProviderOhip: {value: '123456'}};
  const controls = {ocheck: {checked: false}, otext: {style: {}}};
  const context = {config: {}, freqMin: [], freqMax: [], document: {forms: {frm}, getElementById: id => controls[id]}, frm: null,
    refreshSuggestedQuantity() {},
    calcQty() { throw new Error('render recalculated quantity'); },
    writeScriptDisplay() { throw new Error('render rewrote instructions'); }};
  vm.runInNewContext(functionSource('prepareOutsideProvider', 'function showHideOutsideProvider('), context);
  vm.runInNewContext(functionSource('pageLoad', 'window.showAddText ='), context);
  context.pageLoad();
  assert.equal(frm.quantity.value, '018');
  assert.equal(frm.special.value, 'Keep exact instructions <&>');
  assert.equal(frm.outsideProviderOhip.value, '123456');
  assert.equal(controls.ocheck.checked, true);
  assert.equal(controls.otext.style.display, '');
  const initialization = functionSource('initFields', 'window.showAddText =');
  assert.ok(!initialization.includes('writeScriptDisplay()'));
  assert.ok(!initialization.includes('calcQty()'));
});

test('compliance controls submit true, false and unknown distinctly', () => {
  const field = {value: ''};
  const frm = {patientComplianceY: {checked: true}, patientComplianceN: {checked: true},
    elements: {patientCompliance: field}};
  const context = {frm, writeScriptDisplay() {}};
  vm.runInNewContext(functionSource('checkPatientCompliance', 'function writeScriptDisplay('), context);
  context.checkPatientCompliance('Y');
  assert.equal(field.value, 'true');
  assert.equal(frm.patientComplianceN.checked, false);
  frm.patientComplianceN.checked = true;
  context.checkPatientCompliance('N');
  assert.equal(field.value, 'false');
  assert.equal(frm.patientComplianceY.checked, false);
  frm.patientComplianceN.checked = false;
  context.checkPatientCompliance('N');
  assert.equal(field.value, '');
});

test('initial suggestions are calculated via server preview without changing stored quantities or instructions', () => {
  const frm = {
    getAttribute: name => name === 'data-preview-url' ? '/carlos/rx/writeScriptPreviewQuantity' : null,
    demographicNo: {value: '1001'}, randomId: {value: '83'}, draftRevision: {value: 'rev-1'},
    frequencyCode: {selectedIndex: 0, value: 'OD'}, durationUnit: {value: 'W'}, duration: {value: '2'},
    takeMin: {value: '1'}, takeMax: {value: '2'}, sugQtyMin: {value: ''}, sugQtyMax: {value: ''},
    quantity: {value: '018', dataset: {dispensingSites: '1'}}, special: {value: 'Keep the written directions'},
    autoQty: {checked: true}, unitName: {value: ''}, unit: {selectedIndex: 0, options: [{text: 'Tabs'}], dataset: {}},
  };
  let labels = 0;
  const ajax = stubPreviewServer({frm});
  const context = {frm, msgs: {}, RxLegacySig, CarlosAjax: ajax, URLSearchParams,
    document: {getElementById: () => null}, freqMin: [1], freqMax: [2],
    calculateDuration: () => 14, setQuantity() { labels += 1; }};
  context.window = context;
  vm.runInNewContext(functionSource('quantitySuggestionUnavailable', 'function setQuantity('), context);
  vm.runInNewContext(functionSource('clearUnconfirmedQuantitySuggestion', 'function isBothEyes('), context);
  vm.runInNewContext(functionSource('refreshSuggestedQuantity', 'function customQty('), context);
  context.refreshSuggestedQuantity();
  assert.equal(frm.sugQtyMin.value, 14);
  assert.equal(frm.sugQtyMax.value, 56);
  assert.equal(frm.quantity.value, '018');
  assert.equal(frm.special.value, 'Keep the written directions');
  assert.equal(labels, 1);
  assert.equal(ajax.requests.length, 1);
  assert.equal(ajax.requests[0].url, '/carlos/rx/writeScriptPreviewQuantity');
  frm.frequencyCode.selectedIndex = 9;
  frm.frequencyCode.value = 'UNKNOWN_HISTORICAL';
  context.refreshSuggestedQuantity();
  assert.equal(labels, 2, 'unknown historical frequency must clear the earlier suggestion');
  assert.equal(frm.sugQtyMax.value, '');
  assert.equal(frm.autoQty.checked, false);
  assert.equal(frm.quantity.value, '018');
});

test('WriteScript.jsp delegates legacy quantity preview to SRI-pinned rx-legacy-sig.js without inline arithmetic or innerHTML', () => {
  assert.match(jsp, /<carlos:script src="\/share\/javascript\/rx-legacy-sig\.js" defer="defer"\/>/);
  assert.match(linkedFileTag, /StaticFiles\.integrity\(page, file\)/);
  assert.doesNotMatch(jsp, /function\s+ceilDispenseQuantity\s*\(/);
  assert.doesNotMatch(jsp, /function\s+suggestedQuantityFor\s*\(/);
  assert.doesNotMatch(js, /function\s+ceilDispenseQuantity\s*\(/);
  assert.doesNotMatch(js, /function\s+suggestedQuantityFor\s*\(/);
  const codeWithoutComments = legacySigSource.replace(/\/\*[\s\S]*?\*\//g, '').replace(/\/\/.*$/gm, '');
  assert.doesNotMatch(codeWithoutComments, /\b(?:innerHTML|outerHTML|insertAdjacentHTML|document\.write)\b/);
  assert.match(assembler, /LegacySigPreviewService\.legacyEditorView\(rx,\s*stagedDirections,\s*request\)/);
  assert.match(jsp, /data-administration-unit=/);
  assert.match(jsp, /data-can-redraw=/);
  assert.match(jsp, /id="legacyQuantityNotice"/);
});

test('RxLegacySig posts the preview parameters and handles unavailable or failed responses cleanly', () => {
  const ajax = stubPreviewServer({administrationUnit: 'Tabs'});
  const frm = {
    getAttribute: name => name === 'data-preview-url' ? '/carlos/rx/writeScriptPreviewQuantity' : null,
    demographicNo: {value: '42'}, randomId: {value: '99'}, draftRevision: {value: 'r7'},
    takeMin: {value: '0.33', dataset: {recordedDose: '0.33', exactDose: '1/3'}},
    takeMax: {value: '0.33', dataset: {recordedDose: '0.33', exactDose: '1/3'}},
    frequencyCode: {selectedIndex: 0, value: 'TID'}, duration: {value: '10'}, durationUnit: {value: 'D'},
    unit: {selectedIndex: 0, value: 'MG', options: [{text: 'MG', value: 'MG'}], dataset: {drugForm: 'TABLET', strengthUnit: 'MG'}},
    unitName: {value: ''}, quantity: {value: '', dataset: {dispensingSites: '1', calendarDependent: 'false'}},
    sugQtyMin: {value: ''}, sugQtyMax: {value: ''},
  };
  let applied = null;
  let cleared = 0;
  const max = RxLegacySig.requestQuantityPreview({
    frm, CarlosAjax: ajax, freqMin: [3], freqMax: [3],
    applySuggestion: res => { applied = res; },
    clearSuggestion: () => { cleared += 1; },
  });
  assert.equal(max, 10);
  assert.equal(frm.sugQtyMin.value, 10);
  assert.equal(frm.sugQtyMax.value, 10);
  assert.equal(frm.unit.dataset.administrationUnit, 'Tabs');
  assert.equal(applied.available, true);
  assert.equal(cleared, 0);
  const posted = Object.fromEntries(new URLSearchParams(ajax.requests[0].options.parameters));
  assert.equal(posted.demographicNo, '42');
  assert.equal(posted.randomId, '99');
  assert.equal(posted.draftRevision, 'r7');
  assert.equal(posted.useExactMin, 'true');
  assert.equal(posted.useExactMax, 'true');

  // A 409 stale draft refusal clears suggestions cleanly without throwing.
  const staleAjax = stubPreviewServer({failStatus: 409});
  const staleMax = RxLegacySig.requestQuantityPreview({
    frm, CarlosAjax: staleAjax, freqMin: [3], freqMax: [3],
    applySuggestion: () => assert.fail('must not apply stale preview'),
    clearSuggestion: () => { cleared += 1; },
  });
  assert.equal(staleMax, undefined);
  assert.equal(cleared, 1);
});

test('legacy redraw keeps the package description and reads repeats from its own line or single-line trailer', () => {
  const frm = {quantity: {value: '1'}, unitName: {value: 'bottle (120 mL)'}, txtRepeat: {value: '2'},
    dataset: {qtyLabel: 'Qté/Mitte', repeatsLabel: 'Répétitions'}};
  const context = {frm, RxLegacySig, getNoSubs: () => ''};
  context.window = context;
  vm.runInNewContext(functionSource('withUnit', 'function replaceScriptDisplay('), context);
  const multiLine = ' Days\nQté/Mitte:1 bottle (120 mL)\nRépétitions:0\nSupplementary text';
  assert.equal(context.replaceQuantityAndRepeats(multiLine),
    ' Days\nQté/Mitte:1 bottle (120 mL)\nRépétitions:2\nSupplementary text');

  frm.quantity.value = '2';
  frm.txtRepeat.value = '3';
  const singleLine = ' Days\nQty:1 bottle (120 mL) Repeats:0';
  assert.equal(context.replaceQuantityAndRepeats(singleLine),
    ' Days\nQty:2 bottle (120 mL) Repeats:3');

  const localizedSingleLine = ' Days\nQté/Mitte:1 bottle (120 mL) Répétitions:0\nSupplementary text';
  assert.equal(context.replaceQuantityAndRepeats(localizedSingleLine),
    ' Days\nQté/Mitte:2 bottle (120 mL) Répétitions:3\nSupplementary text');

  frm.quantity.value = '14';
  frm.unitName = {value: 'tabs', defaultValue: 'tabs'};
  frm.txtRepeat.value = '2';
  assert.equal(context.replaceQuantityAndRepeats(' Days\nQty:7 tabs; dispense weekly\nRepeats:0'),
    ' Days\nQty:14 tabs; dispense weekly\nRepeats:2');
  assert.equal(context.replaceQuantityAndRepeats(' Days\nQty:7 tabs; dispense weekly Repeats:0'),
    ' Days\nQty:14 tabs; dispense weekly Repeats:2');
  assert.equal(context.replaceQuantityAndRepeats(' Days\nQty:7 tabs dispense weekly\nRepeats:0'), null);
});

test('legacy redraw preserves unrecognized dispensing prose with an empty or changed unit', () => {
  const frm = {quantity: {value: '14'}, unitName: {value: '', defaultValue: ''}, txtRepeat: {value: '0'}};
  const context = {frm, RxLegacySig, getNoSubs: () => ''};
  context.window = context;
  vm.runInNewContext(functionSource('withUnit', 'function replaceScriptDisplay('), context);
  for (const text of ['dispense weekly', 'hold', 'then stop', 'tabs daily']) {
    for (const separator of ['\n', ' ']) {
      assert.equal(context.replaceQuantityAndRepeats(` Days\nQty:7 ${text}${separator}Repeats:0`), null);
    }
  }
  frm.unitName = {value: 'capsules', defaultValue: 'tabs'};
  assert.equal(context.replaceQuantityAndRepeats(' Days\nQty:7 tabs daily\nRepeats:0'), null);
  // Unitless parenthetical like "30 (120 mL)" must NOT delete "(120 mL)".
  frm.unitName = {value: '', defaultValue: ''};
  assert.equal(context.replaceQuantityAndRepeats(' Days\nQty:30 (120 mL)\nRepeats:0'), null);

  // Changing to a custom unitName and then editing quantity a second time must still match.
  frm.quantity = {value: '30'};
  frm.unitName = {value: 'sachets', defaultValue: 'tabs'};
  frm.txtRepeat = {value: '1'};
  const firstEdit = context.replaceQuantityAndRepeats(' Days\nQty:30 tabs\nRepeats:0');
  assert.equal(firstEdit, ' Days\nQty:30 sachets\nRepeats:1');
  frm.quantity.value = '60';
  assert.equal(context.replaceQuantityAndRepeats(firstEdit), ' Days\nQty:60 sachets\nRepeats:1');

  // Count-based package qualifier and cross-locale French labels without frm.dataset override.
  frm.quantity.value = '2';
  frm.unitName = {value: 'pack (28 tabs)', defaultValue: 'pack (28 tabs)'};
  frm.txtRepeat.value = '3';
  assert.equal(context.replaceQuantityAndRepeats(' Days\nQté/Mitte:1 pack (28 tabs)\nRépétitions:0'),
    ' Days\nQté/Mitte:2 pack (28 tabs)\nRépétitions:3');
});

test('submitForm preserves an unchanged amount with its unit and identifies invalid quantity edits', () => {
  const {frm, errors, submit} = editorSubmission('1/2 bottle', '7', 'D', '1/2 bottle');
  submit('update');
  assert.equal(frm.submission.quantity, '1/2 bottle');
  for (const amount of ['invalid edit', '   ']) {
    frm.submission = undefined;
    frm.quantity.value = amount;
    if (!amount.trim()) frm.quantity.defaultValue = amount;
    submit('update');
    assert.equal(frm.submission, undefined);
    assert.equal(frm.quantity.focused, true);
    assert.equal(frm.quantity['aria-invalid'], 'true');
    assert.equal(errors.quantityError.hidden, false);
  }
});

test('submitForm requires reconciling prescription text after quantity change on unrecognized prose', () => {
  for (const separator of ['\n', ' ']) {
    const initialSpecial = `Test Drug\nTake 1 Tabs PO OD for 7 Days\nQty:7 dispense weekly${separator}Repeats:0`;
    const actionField = {value: ''};
    let submitted = null;
    const alerts = [];
    const warnings = [];
    const frm = {
      action: '/carlos/rx/writeScript',
      elements: {action: actionField},
      brandName: {value: 'Test Drug'},
      method: {selectedIndex: 0, options: [{text: 'Take'}]},
      unit: {selectedIndex: 0, options: [{text: 'Tabs'}]},
      route: {selectedIndex: 0, options: [{text: 'PO'}]},
      frequencyCode: {value: 'OD'},
      quantity: editorControl('7'),
      duration: editorControl('7'), cmbDuration: editorControl('7'),
      rxDate: editorControl('2026-09-28'), durationUnit: editorControl('D'),
      unitName: {value: '', defaultValue: ''},
      repeat: {value: '0', defaultValue: '0'},
      txtRepeat: {value: '0'},
      special: {value: initialSpecial, defaultValue: initialSpecial},
      submit() { submitted = actionField.value; },
    };
    const context = {
      frm, msgs: {msgManual: 'manual-msg', msgQuantityRepeats: 'quantity-repeats-msg'}, RxLegacySig, document: {getElementById: () => ({hidden: true})},
      oscarLog() {},
      alert(msg) { alerts.push(msg); },
      clearWarning() { warnings.length = 0; },
      addWarning(msg) { warnings.push(msg); },
      fillWarnings() {},
      removePRNifNeeded: s => s,
      removeNoSubsifNeeded: s => s,
      getTakeValue: () => '1',
      getPRN: () => '',
      getDurationValue: () => '7',
      getDurationUnit: () => 'Days',
      getNoSubs: () => '',
    };
    context.window = context;
    vm.runInNewContext(functionSource('submitForm', 'function changeDuration('), context);
    vm.runInNewContext(functionSource('withUnit', 'function removePRNifNeeded('), context);
    frm._rxWrittenPrescription = context.writtenPrescription();

    // Changing quantity from 7 to 14 preserves prose with warning, and blocks submitForm until reconciled.
    frm.quantity.value = '14';
    context.replaceScriptDisplay();
    assert.equal(frm.special.value, initialSpecial);
    assert.equal(warnings.length > 0, true);
    context.submitForm('update');
    assert.equal(submitted, null, 'divergent quantity and special must not submit');
    assert.equal(alerts.length, 1);

    // Reverting quantity back to its initial value allows submitting untouched special text.
    frm.quantity.value = '7';
    context.replaceScriptDisplay();
    context.submitForm('update');
    assert.equal(submitted, 'update');

    // Editing quantity to 14 again blocks submit until special is reconciled by the prescriber.
    submitted = null;
    frm.quantity.value = '14';
    context.replaceScriptDisplay();
    context.submitForm('update');
    assert.equal(submitted, null);
    assert.equal(alerts.length, 2);

    frm.special.value = initialSpecial.replace('Qty:7', 'Qty:14');
    context.recordManualPrescriptionText(frm.special);
    context.submitForm('update');
    assert.equal(submitted, 'update');

    // Reverting quantity to 7 while special still says Qty:14 must still block until special is updated again.
    submitted = null;
    frm.quantity.value = '7';
    context.replaceScriptDisplay();
    context.submitForm('update');
    assert.equal(submitted, null);
    assert.equal(alerts.length, 3);
  }
});

test('legacy quantity redraw distinguishes grouped and comma-decimal amounts from dispensing notes', () => {
  const frm = {quantity: {value: '2'}, unitName: {value: 'mL'}, txtRepeat: {value: '0'}};
  const context = {frm, RxLegacySig, getNoSubs: () => ''};
  context.window = context;
  vm.runInNewContext(functionSource('withUnit', 'function replaceScriptDisplay('), context);
  for (const separator of ['\n', ' ']) {
    for (const quantity of ['1,000', '0,5', '1, 000']) {
      assert.equal(context.replaceQuantityAndRepeats(` Days\nQty:${quantity} mL${separator}Repeats:0`), null);
    }
    assert.equal(context.replaceQuantityAndRepeats(` Days\nQty:1 mL, dispense weekly${separator}Repeats:0`),
      ` Days\nQty:2 mL, dispense weekly${separator}Repeats:0`);
  }
});

function legacyEditorForRedraw(original) {
  const select = value => ({...editorControl(value), selectedIndex: 0, options: [{text: value, value}], dataset: {}});
  const input = value => ({...editorControl(value), style: {}, dataset: {}});
  const submissions = [];
  const frm = {
    getAttribute: name => name === 'data-preview-url' ? '/carlos/rx/writeScriptPreviewQuantity' : null,
    demographicNo: input('1001'), randomId: input('83'), draftRevision: input('rev-1'),
    elements: {action: input('')}, special: input(original), brandName: input('Test Drug'),
    method: select('Take'), unit: select('Tabs'), route: select('PO'), frequencyCode: select('OD'),
    take: input('1'), takeMin: input('1'), takeMax: input('1'), durationUnit: select('D'),
    rxDate: input('2026-09-28'), duration: input('7'), cmbDuration: select('7'), txtDuration: input('7'),
    quantity: input('7'), unitName: input(''), sugQtyMin: input('7'), sugQtyMax: input('7'),
    cmbRepeat: select('0'), txtRepeat: input('0'), repeat: input('0'),
    prn: {checked: false}, nosubs: {checked: false}, autoQty: {checked: false}, customInstr: {checked: false},
    submit() { submissions.push(this.special.value); },
  };
  const alerts = [];
  const context = {frm, first: true, msgs: {msgManual: 'manual-msg', msgRedrawSelectUnit: 'redraw-select-unit', msgQuantityRepeats: 'quantity-repeats-msg', msgPreviewError: 'preview-error'},
    RxLegacySig, CarlosAjax: stubPreviewServer({frm}), URLSearchParams,
    document: {forms: {frm}, getElementById: () => ({hidden: true, setAttribute() {}, removeAttribute() {}})}, freqMin: [1], freqMax: [1],
    setQuantity() {}, oscarLog() {}, clearWarning() {}, addWarning() {}, fillWarnings() {},
    alert(message) { alerts.push(message); }};
  context.window = context;
  vm.runInNewContext(functionSource('submitForm', 'function changeDuration('), context);
  vm.runInNewContext(functionSource('quantitySuggestionUnavailable', 'function setQuantity('), context);
  vm.runInNewContext(functionSource('clearUnconfirmedQuantitySuggestion', 'function replaceScriptDisplay('), context);
  vm.runInNewContext(functionSource('refreshSuggestedQuantity', 'function prepareOutsideProvider('), context);
  vm.runInNewContext(functionSource('replaceScriptDisplay', 'function addLuCode('), context);
  return {frm, context, select, alerts, submissions};
}

test('legacy Save and Print requires route reconciliation even with manual quantity', () => {
  const original = 'Test Drug\nTake 1 Tabs PO OD for 7 Days\nQty:7 dispense weekly Repeats:0';
  const {frm, context, select, alerts, submissions} = legacyEditorForRedraw(original);
  frm._rxWrittenPrescription = context.writtenPrescription();

  frm.route = select('SL');
  context.calcQty();
  context.submitForm('updateAndPrint');
  assert.deepEqual(submissions, []);
  assert.equal(alerts.length, 1);
  assert.equal(frm.special.value, original);
  assert.equal(frm.quantity.value, '7');

  frm.special.value += '\nLU Code: 123';
  context.submitForm('updateAndPrint');
  assert.deepEqual(submissions, []);
  assert.equal(alerts.length, 2);

  frm.special.value = original.replace('Tabs PO', 'Tabs SL');
  context.recordManualPrescriptionText(frm.special);
  context.submitForm('updateAndPrint');
  assert.deepEqual(submissions, [frm.special.value]);
});

test('legacy redraw leaves a clock time in place when no numeric dose clause is identifiable', () => {
  const original = 'Test Drug\nAt 8 AM take one tablet PO OD for 7 Days\nQty:7 Repeats:0';
  const {frm, context, submissions} = legacyEditorForRedraw(original);
  frm._rxWrittenPrescription = context.writtenPrescription();
  frm.take.value = frm.takeMin.value = frm.takeMax.value = '2';
  context.writeScriptDisplay();
  assert.equal(frm.special.value, original);
  context.submitForm('updateAndPrint');
  assert.deepEqual(submissions, []);
});

const unrecognizedDirections = [
  {field: 'route', value: 'SL', original: 'Take 1 Tabs by mouth OD for 7 Days', corrected: 'Take 1 Tabs SL OD for 7 Days'},
  {field: 'route', value: 'IM', original: 'Take 1 Tabs PO or SL OD for 7 Days', corrected: 'Take 1 Tabs IM OD for 7 Days'},
  {field: 'frequencyCode', value: 'BID', original: 'Take 1 Tabs PO daily for 7 Days', corrected: 'Take 1 Tabs PO BID for 7 Days'},
  {field: 'unit', value: 'mL', original: 'Take 1 capsules PO OD for 7 Days', corrected: 'Take 1 mL PO OD for 7 Days'},
  {field: 'method', value: 'Apply', original: 'Administer 1 Tabs PO OD for 7 Days', corrected: 'Apply 1 Tabs PO OD for 7 Days'},
  {field: 'durationUnit', value: 'W', original: 'Take 1 Tabs PO OD for 7 nights', corrected: 'Take 1 Tabs PO OD for 7 Weeks'},
];

for (const {field, value, original, corrected} of unrecognizedDirections) {
  test(`legacy Save and Print refuses an unreconciled ${field} change to ${value} with a standard dispense trailer`, () => {
    const directions = `Test Drug\n${original}\nQty:7\nRepeats:0`;
    const {frm, context, select, alerts, submissions} = legacyEditorForRedraw(directions);
    frm._rxWrittenPrescription = context.writtenPrescription();
    frm[field] = select(value);

    context.calcQty();
    context.submitForm('updateAndPrint');
    assert.deepEqual(submissions, []);
    assert.equal(alerts.length, 1);
    assert.equal(frm.special.value, directions);

    frm.special.value = directions.replace(original, corrected);
    context.recordManualPrescriptionText(frm.special);
    context.submitForm('updateAndPrint');
    assert.deepEqual(submissions, [`Test Drug\n${corrected}\nQty:7\nRepeats:0`]);
  });
}

test('legacy redraw replaces a recognized patch route and preserves the written fraction and interval', () => {
  const directions = 'Test Drug\nTake 1/3 Tabs PATCH Q1-2H for 7 Days\nQty:7\nRepeats:0';
  const {frm, context, select, alerts, submissions} = legacyEditorForRedraw(directions);
  frm.take = select('Other');
  frm.takeOther = {value: '0.33333334'};
  frm.takeMin.value = '0.33333334';
  frm.takeMax.value = '0.33333334';
  frm.route = select('PATCH');
  frm.frequencyCode = select('Q1-2H');
  frm._rxWrittenPrescription = context.writtenPrescription();

  frm.route = select('TOP.');
  context.calcQty();
  context.submitForm('updateAndPrint');
  assert.deepEqual(alerts, []);
  assert.deepEqual(submissions, [directions.replace('PATCH', 'TOP.')]);
});

test('legacy redraw changes known directions together and preserves the dispensing note', () => {
  const original = 'Test Drug\nTake 1 Tabs PO Q12H for 7–10Days\nQty:7 Tabs, dispense weekly\nRepeats:0';
  const {frm, context, select, alerts, submissions} = legacyEditorForRedraw(original);
  frm.frequencyCode = select('Q12H');
  frm.unitName.value = 'Tabs';
  frm._rxWrittenPrescription = context.writtenPrescription();

  frm.method = select('Apply');
  frm.unit = select('mL');
  frm.route = select('TOP.');
  frm.frequencyCode = select('Q1Week');
  frm.cmbDuration = select('14');
  frm.durationUnit = select('W');
  context.calcQty();
  context.submitForm('updateAndPrint');
  assert.deepEqual(alerts, []);
  assert.deepEqual(submissions, ['Test Drug\nApply 1 mL TOP. Q1Week for 14Weeks\nQty:7 Tabs, dispense weekly\nRepeats:0']);
});

test('legacy quantity-only redraw leaves a historical route verbatim', () => {
  const original = 'Test Drug\nTake 1 Tabs by mouth OD for 7 Days\nQty:7\nRepeats:0';
  const {frm, context, alerts, submissions} = legacyEditorForRedraw(original);
  frm._rxWrittenPrescription = context.writtenPrescription();
  frm.quantity.value = '14';

  context.calcQty();
  context.submitForm('updateAndPrint');
  assert.deepEqual(alerts, []);
  assert.deepEqual(submissions, [original.replace('Qty:7', 'Qty:14')]);
});

test('a route change keeps manually edited dispensing fields visible until Save and Print agrees', () => {
  for (const separator of [' ', '\n']) {
    const original = 'Test Drug\nTake 1 Tabs PO OD for 7 Days\nQty:7' + separator + 'Repeats:0';
    const {frm, context, select, alerts, submissions} = legacyEditorForRedraw(original);
    frm._rxWrittenPrescription = context.writtenPrescription();
    const authored = original.replace('Qty:7', 'Qty:30').replace('Repeats:0', 'Repeats:3');
    frm.special.value = authored;
    context.recordManualPrescriptionText(frm.special);
    frm.route = select('SL');
    context.writeScriptDisplay();
    context.submitForm('updateAndPrint');
    assert.equal(frm.special.value, authored);
    assert.deepEqual(submissions, []);
    assert.equal(alerts.length, 1);
    frm.quantity.value = '30';
    frm.repeat.value = frm.txtRepeat.value = '3';
    context.writeScriptDisplay();
    context.submitForm('updateAndPrint');
    assert.deepEqual(submissions, [authored.replace('Tabs PO', 'Tabs SL')]);
  }
});

test('a note-only edit accepts a matching bare count or package alias and refuses conflicting quantities', () => {
  for (const [written, count, unit, accepted] of [
    ['7', '7', 'tabs', true], ['7 tablets', '7', 'tabs', true], ['7 tabs', '7', 'tabs', true],
    ['7', '7 1/2 tablets', '', false], ['7', '7 1/2', 'tabs', false],
    ['7 1/2', '7 1/2', 'tabs', true], ['7.5', '7 1/2 tablets', '', true],
    ['15/2 tablets', '7.5', 'tabs', true], ['1/2', '.5', 'tabs', true],
    ['2/0', '2', 'tabs', false], ['9007199254740992', '9007199254740993', 'tabs', false],
    ['7 1/3 tabs', '7 1/2', 'tablets', false], ['7 1/2 capsules', '7 1/2', 'tablets', false],
    ['2 boxes (6 inhalers)', '2', 'boxes', true], ['2 inhalers (3 boxes)', '2', 'inhalers', true],
    ['2 boxes (8 inhalers)', '2', 'boxes (6 inhalers)', false],
    ['7', '7 tabs', '', true], ['7 tablets', '7 tabs', '', true], ['7', '7 to 10 tabs', '', false],
    ['30tabs', '30', 'tablets', true], ['2.5ml', '2.5', 'mL', true], ['20tabs', '30', 'tablets', false],
    ['2 inhalers', '2', 'inhaler', true], ['30 tabs', '7', 'tabs', false], ['7 capsules', '7', 'tabs', false],
  ]) {
    const original = 'Test Drug\nTake 1 Tabs PO OD for 7 Days\nQty:' + written + ' Repeats:0';
    for (const action of ['update', 'updateAndPrint']) {
      const {frm, context, submissions, alerts} = legacyEditorForRedraw(original);
      frm.quantity.value = frm.quantity.defaultValue = count;
      frm.unitName.value = unit;
      frm._rxWrittenPrescription = context.writtenPrescription();
      frm.special.value = original.replace('Take 1', 'With food. Take 1');
      context.recordManualPrescriptionText(frm.special);
      context.submitForm(action);
      assert.deepEqual(submissions, accepted ? [frm.special.value] : [], [action, written, count, unit].join(' / '));
      assert.deepEqual(alerts, accepted ? [] : ['manual-msg'], [action, written, count, unit].join(' / '));
      assert.ok(frm.special.value.includes('Qty:' + written + ' Repeats:0'));
    }
  }
});

test('changing a container count keeps the recorded number of inhalers or boxes in each package', () => {
  for (const [unit, size] of [['boxes', '6 inhalers'], ['inhalers', '3 boxes']]) {
    const original = 'Test Drug\nTake 1 Tabs PO OD for 7 Days\nQty:2 ' + unit + ' (' + size + ') Repeats:0';
    const {frm, context, submissions, alerts} = legacyEditorForRedraw(original);
    frm.quantity.value = frm.quantity.defaultValue = '2';
    frm.unitName.value = unit;
    frm._rxWrittenPrescription = context.writtenPrescription();
    frm.quantity.value = '3';
    context.replaceScriptDisplay();
    context.submitForm('updateAndPrint');
    assert.deepEqual(submissions, [original.replace('Qty:2', 'Qty:3')]);
    assert.deepEqual(alerts, []);
  }
});

test('Save alone rejects a conflicting authored pair and preserves equivalent decimal wording after reconciliation', () => {
  const original = 'Test Drug\nTake 1 Tabs PO OD for 7 Days\nQty:7 Repeats:0';
  const {frm, context, select, submissions} = legacyEditorForRedraw(original);
  frm._rxWrittenPrescription = context.writtenPrescription();
  frm.special.value = original.replace('Qty:7', 'Qty:30.00');
  context.recordManualPrescriptionText(frm.special);
  context.submitForm('update');
  assert.deepEqual(submissions, []);
  frm.quantity.value = '30';
  frm.route = select('SL');
  context.writeScriptDisplay();
  context.submitForm('update');
  assert.deepEqual(submissions, [original.replace('Tabs PO', 'Tabs SL').replace('Qty:7', 'Qty:30.00')]);
});

test('editing patient wording or the count retains a size recorded only on the saved dispensing line', () => {
  const original = 'Test Drug\nTake 1 Tabs PO OD for 7 Days\nQty:1 bottle (120 mL) Repeats:0';
  const {frm, context, select, submissions} = legacyEditorForRedraw(original);
  frm.quantity.value = '1';
  frm.unitName.value = 'bottle';
  frm._rxWrittenPrescription = context.writtenPrescription();
  frm.special.value = original + '\nCall the clinic if needed';
  context.recordManualPrescriptionText(frm.special);
  frm.route = select('SL');
  context.writeScriptDisplay();
  context.submitForm('update');
  assert.deepEqual(submissions, [original.replace('Tabs PO', 'Tabs SL') + '\nCall the clinic if needed']);
  frm.quantity.value = '2';
  context.writeScriptDisplay();
  assert.match(frm.special.value, /Qty:2 bottle \(120 mL\) Repeats:0/);
});

for (const wording of ['1 1/2 Tabs PO OD', '1½ Tabs PO OD', '2⅔ Tabs PO OD', '30 min before meals 1 Tabs PO OD', '1 Tabs then 2 Tabs PO OD']) {
  test('manual reconciliation protects ambiguous dose in ' + wording, () => {
    const original = 'Test Drug\nTake ' + wording + ' for 7 Days\nQty:7\nRepeats:0';
    const {frm, context, submissions} = legacyEditorForRedraw(original);
    frm._rxWrittenPrescription = context.writtenPrescription();
    frm.take.value = frm.takeMin.value = frm.takeMax.value = '2';
    context.writeScriptDisplay();
    context.submitForm('updateAndPrint');
    assert.equal(frm.special.value, original);
    assert.equal(submissions.length, 0);
    frm.special.value = 'Test Drug\nTake 2 Tabs PO OD for 7 Days\nQty:7\nRepeats:0';
    context.recordManualPrescriptionText(frm.special);
    context.submitForm('updateAndPrint');
    assert.deepEqual(submissions, [frm.special.value]);
    assert.deepEqual([frm.takeMin.value, frm.takeMax.value], ['2', '2']);
  });
}

test('a Limited Use code preserves an unresolved written quantity through a structured route change', () => {
  const original = 'Test Drug\nTake 1 Tabs PO OD for 7 Days\nQty:1 inhaler Repeats:0\n';
  for (const action of ['update', 'updateAndPrint']) {
    const {frm, context, select, submissions, alerts} = legacyEditorForRedraw(original);
    vm.runInNewContext(functionSource('appendPrescriptionText', 'function clearWarning('), context);
    frm.quantity.value = '1';
    frm.unitName.value = 'inhaler';
    frm._rxWrittenPrescription = context.writtenPrescription();
    frm.special.value = original.replace('1 inhaler', '2 inhalers');
    context.recordManualPrescriptionText(frm.special);
    context.addLuCode('123');
    const written = frm.special.value;
    frm.route = select('SL');
    context.writeScriptDisplay();
    context.submitForm(action);
    assert.deepEqual(submissions, []);
    assert.deepEqual(alerts, ['manual-msg']);
    assert.equal(frm.special.value, written);
    frm.quantity.value = '2';
    frm.special.value = written.replace('Tabs PO', 'Tabs SL');
    context.recordManualPrescriptionText(frm.special);
    context.submitForm(action);
    assert.deepEqual(submissions, [frm.special.value]);
  }
});

test('a custom prescription requires reconciliation and an appended LU code keeps a manual correction', () => {
  const original = 'Test Drug\nUse as directed\nQty:7\nRepeats:0';
  const {frm, context, submissions} = legacyEditorForRedraw(original);
  vm.runInNewContext(functionSource('appendPrescriptionText', 'function clearWarning('), context);
  frm.customInstr.checked = true;
  frm._rxWrittenPrescription = context.writtenPrescription();
  frm.quantity.value = '14';
  context.writeScriptDisplay();
  context.addLuCode('123');
  context.submitForm('updateAndPrint');
  assert.deepEqual(submissions, []);
  frm.special.value = original.replace('Qty:7', 'Qty:14');
  context.recordManualPrescriptionText(frm.special);
  context.addLuCode('123');
  context.submitForm('updateAndPrint');
  assert.deepEqual(submissions, [frm.special.value]);
  frm.quantity.value = '15';
  context.addLuCode('456');
  context.submitForm('updateAndPrint');
  assert.equal(submissions.length, 1);
});

test('fractional trailers and lower-case flags redraw without changing their meaning', () => {
  for (const quantity of ['1/2', '1 1/2']) {
    const original = 'Test Drug\nTake 1 Tabs PO OD for 7 Days\nQty:' + quantity + ' bottle Repeats:0 no subs';
    const {frm, context, submissions} = legacyEditorForRedraw(original);
    frm.quantity.value = '2';
    frm.unitName.value = 'bottle';
    frm.nosubs.checked = true;
    frm._rxWrittenPrescription = context.writtenPrescription();
    frm.nosubs.checked = false;
    frm.prn.checked = true;
    context.writeScriptDisplay();
    context.submitForm('updateAndPrint');
    assert.deepEqual(submissions.map(text => text.trim()), ['Test Drug\nTake 1 Tabs PO OD PRN for 7 Days\nQty:2 bottle Repeats:0']);
  }
});

test('as-needed dosing changes only the dosing line and preserves the pharmacy note on save and print', () => {
  const original = 'Test Drug\nTake 1 Tabs PO OD for 7 Days\nPharmacy: dispense a separate PRN pack.\nQty:7\nRepeats:0';
  for (const checkPrn of [true, false]) {
    const {frm, context, submissions} = legacyEditorForRedraw(original);
    frm._rxWrittenPrescription = context.writtenPrescription();
    frm.prn.checked = checkPrn;
    frm.quantity.value = '14';
    context.writeScriptDisplay();
    context.submitForm('updateAndPrint');
    const expected = original.replace('Qty:7', 'Qty:14').replace('OD for', checkPrn ? 'OD PRN for' : 'OD for');
    assert.deepEqual(submissions, [expected]);
  }
});

test('the legacy dosing selectors have distinct labels and keep their form names', () => {
  const controls = [
    ['legacyDoseMethod', 'method', 'method'], ['legacyDoseAmount', 'take', 'amount'],
    ['legacyDoseUnit', 'unit', 'doseUnit'], ['legacyDoseRoute', 'route', 'route'],
    ['legacyDoseFrequency', 'frequencyCode', 'frequency']
  ];
  const selects = [...jsp.matchAll(/<select\b[^>]+>/gi)].map(match => match[0]);
  for (const [id, name, key] of controls) {
    const label = jsp.match(new RegExp('<label[^>]*for="' + id + '"[^>]*>([\\s\\S]*?)</label>'));
    assert.ok(label, name + ' needs an associated label');
    assert.ok(label[1].includes('key="WriteScript.' + key + '"'), name + ' needs its own translated label');
    assert.equal(jsp.split('id="' + id + '"').length - 1, 1);
    assert.ok(selects.some(select => select.includes('id="' + id + '"') && select.includes('name="' + name + '"')));
  }
  const css = fs.readFileSync(path.join(__dirname, '../src/main/webapp/rx/styles.css'), 'utf8');
  const hidden = /\.rx-visually-hidden\s*\{([^}]+)\}/.exec(css)?.[1];
  assert.ok(hidden);
  assert.match(hidden, /clip-path:\s*inset\(50%\)/);
  assert.doesNotMatch(hidden, /display:\s*none|visibility:\s*hidden/);
  assert.equal((jsp.match(/<label class="rx-visually-hidden" for="legacyDose/g) || []).length, controls.length);
  assert.match(jsp, /<label class="rx-visually-hidden" for="legacyDispensingUnit"><fmt:message key="WriteScript\.dispensingUnit"\/><\/label>/);
  assert.equal(jsp.split('id="legacyDispensingUnit"').length - 1, 1);
  assert.match(jsp, /<input type="text" name="unitName" id="legacyDispensingUnit"/);
  const bundles = path.join(__dirname, '../src/main/resources');
  for (const file of fs.readdirSync(bundles).filter(name => /^oscarResources_.*\.properties$/.test(name))) {
    const translation = fs.readFileSync(path.join(bundles, file), 'utf8');
    assert.match(translation, /^WriteScript\.doseUnit=\S.+$/m, file + ' needs a dispensing-independent dose unit label');
    const dispensingLabel = /^WriteScript\.dispensingUnit=(\S.+)$/m.exec(translation);
    assert.ok(dispensingLabel, file + ' needs a dispensing unit label');
    assert.notEqual(dispensingLabel[1], /^WriteScript\.doseUnit=(.+)$/m.exec(translation)[1]);
  }
});

test('the custom dose label and input appear together for Other and for a restored custom dose', () => {
  assert.match(jsp, /<label for="legacyCustomDose" hidden(?:="hidden")?><fmt:message key="WriteScript\.customDose"\/>\s*<input[^>]*id="legacyCustomDose" name="takeOther"[^>]*>\s*<\/label>/);
  assert.match(js, /frm\.take\.value = 'Other';\s*frm\.takeOther\.parentElement\.hidden = false;/);
  const label = {hidden: true};
  const frm = {take: {value: 'Other'}, takeOther: {value: '1.25', parentElement: label, setCustomValidity() {}},
    takeMin: {}, takeMax: {}};
  const context = {frm, msgs: {}, calcQty() {}};
  vm.runInNewContext(functionSource('takeChg', 'function brandChg'), context);
  context.takeChg();
  assert.equal(label.hidden, false);
  assert.equal(frm.takeOther.value, '1.25');
  frm.take.value = '2';
  context.takeChg();
  assert.equal(label.hidden, true);
  assert.equal(frm.takeOther.value, '2');
});

test('custom dose editor submits only complete positive numbers and ordered ranges', () => {
  for (const [value, expected] of [
    ['0', null], ['0.0', null], ['0-1', null], ['5.', null], ['1-0', null], ['2-1', null],
    ['999999999.000000002-999999999.000000001', null],
    ['999999999.000000002-999999999.000000002', ['999999999.000000002', '999999999.000000002']],
    ['.5-1', ['.5', '1']], ['.5', ['.5', '.5']], ['0.123456789-2', ['0.123456789', '2']], ['0.1234567890', null],
  ]) {
    let error = '', calculated = false, cleared = false;
    const frm = {take: {value: 'Other'}, takeOther: {value, parentElement: {hidden: true}, setCustomValidity(message) { error = message; },
      reportValidity() {}}, takeMin: {value: ''}, takeMax: {value: ''}};
    const context = {frm, msgs: {msgInvalidDose: 'Invalid dose'}, calcQty() { calculated = true; }, clearUnconfirmedQuantitySuggestion() { cleared = true; }};
    vm.runInNewContext(functionSource('takeChg', 'function brandChg'), context);
    context.takeChg();
    assert.equal(calculated, expected !== null, value);
    assert.equal(cleared, expected === null, value);
    assert.equal(Boolean(error), expected === null, value);
    if (expected) assert.deepEqual([frm.takeMin.value, frm.takeMax.value], expected, value);
  }
});

test('a verified one-field dispensing line can be edited without losing the other prescription text', () => {
  const frm = {quantity: {value: '45', defaultValue: '30'}, unitName: {value: 'tabs', defaultValue: 'tabs'},
    repeat: {value: '', defaultValue: ''}, txtRepeat: {value: ''}, nosubs: {checked: true},
    dataset: {qtyLabel: 'Qté/Mitte', repeatsLabel: 'Répétitions'},
    _rxWrittenPrescription: {quantity: '30', unitName: 'tabs', repeat: ''}};
  const context = {frm, RxLegacySig, getNoSubs: () => frm.nosubs.checked ? ' No Subs' : ''};
  context.window = context;
  vm.runInNewContext(functionSource('withUnit', 'function replaceScriptDisplay('), context);
  assert.equal(context.replaceQuantityAndRepeats(' Days\nQté/Mitte:30 tabs No Subs\nLU Code: 123'),
    ' Days\nQté/Mitte:45 tabs No Subs\nLU Code: 123');
  assert.equal(context.replaceQuantityAndRepeats(' Days\nQté/Mitte:70 tabs No Subs'), null);
  assert.equal(context.replaceQuantityAndRepeats(' Days\nQté/Mitte:30 tabs as needed'), null);
  frm._rxWrittenPrescription = {quantity: '', unitName: '', repeat: '2'};
  frm.quantity.value = '';
  frm.txtRepeat.value = '0';
  assert.equal(context.replaceQuantityAndRepeats(' Days\nRépétitions:2 No Subs\nLU Code: 123'),
    ' Days\nRépétitions:0 No Subs\nLU Code: 123');
});

test('the legacy editor accepts an unchanged unrecorded quantity and rejects a newly blank amount', () => {
  const frm = {quantity: {defaultValue: ''}};
  const context = {frm, RxLegacySig};
  context.window = context;
  vm.runInNewContext(functionSource('chkQty', 'function changeDuration('), context);
  assert.equal(context.chkQty(''), true);
  frm.quantity.defaultValue = '30';
  assert.equal(context.chkQty(''), false);
});

test('the legacy editor rejects newly typed exponent quantities and keeps a recorded exponent', () => {
  for (const value of ['1e5', '2E-1', '2E+1']) {
    const {submit, frm, errors} = editorSubmission(value);
    submit('updateAndPrint');
    assert.equal(frm.submission, undefined);
    assert.equal(errors.quantityError.hidden, false);
  }
  const {submit, frm} = editorSubmission('1e5', '7', 'D', '1e5');
  submit('updateAndPrint');
  assert.equal(frm.submission.quantity, '1e5');
});

test('legacy Save and Print edits a verified quantity or count without dropping limits and directions', () => {
  for (const [line, quantity, count, newQty, newCount, expected] of [
    ['Qty:7', '7', '', '14', '', 'Qty:14'],
    ['Repeats:2', '', '2', '', '0', 'Repeats:0'],
    ['Qté/Mitte:7.00', '7', '', '7', '0', 'Qté/Mitte:7.00 Répétitions:0'],
    ['Repetições:0', '', '0', '7', '0', 'Qtd/Mitte:7 Repetições:0'],
  ]) {
    const original = 'Test Drug\nTake 1 Tabs PO OD for 7 Days\n' + line + ' No Subs\nLU Code: 123\nCall if the pain returns.';
    const {frm, context, submissions} = legacyEditorForRedraw(original);
    frm.quantity.value = frm.quantity.defaultValue = quantity;
    frm.txtRepeat.value = frm.repeat.value = frm.repeat.defaultValue = count;
    frm.nosubs.checked = true;
    frm._rxWrittenPrescription = context.writtenPrescription();
    frm.quantity.value = newQty;
    frm.txtRepeat.value = frm.repeat.value = newCount;
    context.writeScriptDisplay();
    context.submitForm('updateAndPrint');
    assert.deepEqual(submissions, [original.replace(line, expected)]);
  }
});

test('a duplicated or unverified standalone dispensing line keeps the original document for review', () => {
  const frm = {quantity: {value: '14'}, unitName: {value: 'mL'}, txtRepeat: {value: ''}, nosubs: {checked: false},
    _rxWrittenPrescription: {quantity: '7', unitName: 'mL', repeat: ''}};
  const context = {frm, RxLegacySig, getNoSubs: () => ''};
  context.window = context;
  vm.runInNewContext(functionSource('withUnit', 'function replaceScriptDisplay('), context);
  for (const tail of [' Days\nQty:7 mL\nQty:7 mL', ' Days\nQty:7 mL as needed', ' Days\nRepeats:2',
    ' Days\nQty:7 mL LU Code: call first', ' Days\nQty:7 mL LU Code: 123\nQty:2 mL']) {
    assert.equal(context.replaceQuantityAndRepeats(tail), null);
  }
  assert.equal(context.replaceQuantityAndRepeats(' Days\nQty: 7 mL LU Code: 123\nNext visit in two weeks'),
    ' Days\nQty: 14 mL LU Code: 123\nNext visit in two weeks');
});

test('an unrelated edit flags a written No Subs restriction when the saved checkbox is unchecked', () => {
  for (const [line, count] of [['Qty:7 No Subs', ''], ['Qty:7 Repeats:0 no subs', '0']]) {
    const original = 'Test Drug\nTake 1 Tabs PO OD for 7 Days\n' + line;
    const {frm, context, submissions} = legacyEditorForRedraw(original);
    frm.txtRepeat.value = frm.repeat.value = count;
    frm._rxWrittenPrescription = context.writtenPrescription();
    frm.quantity.value = '14';
    context.writeScriptDisplay();
    context.submitForm('updateAndPrint');
    assert.deepEqual(submissions, []);
    assert.equal(frm.special.value, original);
    frm.nosubs.checked = true;
    context.writeScriptDisplay();
    context.submitForm('updateAndPrint');
    assert.deepEqual(submissions, [original.replace('Qty:7', 'Qty:14')]);
  }
});

test('generic-only redraw uses the generic name and preserves one-sided doses for manual review', () => {
  for (const [min, max] of [['2', '-1'], ['2', '0'], ['-1', '2']]) {
    const {frm, context, submissions, alerts} = legacyEditorForRedraw('');
    frm.brandName.value = ' ';
    frm.genericName = {value: 'Synthetic generic'};
    frm.takeMin.value = min;
    frm.takeMax.value = max;
    frm.takeOther = {placeholder: 'Recorded dose needs review', focus() {}};
    context.first = false;
    context.writeScriptDisplay();
    assert.equal(frm.special.value, '');
    context.submitForm('updateAndPrint');
    assert.deepEqual(submissions, []);
    assert.deepEqual(alerts, ['Recorded dose needs review']);
    frm.special.value = 'Historical directions exactly as recorded';
    context.writeScriptDisplay();
    assert.equal(frm.special.value, 'Historical directions exactly as recorded');
    assert.deepEqual([frm.takeMin.value, frm.takeMax.value], [min, max]);
    frm.takeMin.value = frm.takeMax.value = frm.take.value = '2';
    context.writeScriptDisplay();
    assert.match(frm.special.value, /^Synthetic generic\nTake 2 Tabs PO OD/);
  }
});

test('an English dispensing label keeps its English companion in a translated editor', () => {
  const frm = {quantity: {value: '7'}, unitName: {value: ''}, txtRepeat: {value: '0'}, nosubs: {checked: true},
    dataset: {qtyLabel: 'Qté/Mitte', repeatsLabel: 'Répétitions'},
    _rxWrittenPrescription: {quantity: '7', unitName: '', repeat: ''}};
  const context = {frm, RxLegacySig, getNoSubs: () => ' No Subs'};
  context.window = context;
  vm.runInNewContext(functionSource('withUnit', 'function replaceScriptDisplay('), context);
  for (const label of ['Qty/Mitte', 'Mitte']) {
    const line = ' Days\n' + label + ':7 No Subs\nLU Code: 123';
    assert.equal(context.replaceQuantityAndRepeats(line), line.replace('7 No Subs', '7 Repeats:0 No Subs'));
    frm.txtRepeat.value = frm.quantity.value = '';
    assert.equal(context.replaceQuantityAndRepeats(line), null);
    frm.txtRepeat.value = '0';
    frm.quantity.value = '7';
  }
});

test('the legacy quantity button uses each unchanged staged ratio and respects a decimal edit', () => {
  const {frm, context} = legacyEditorForRedraw('Test Drug\nTake 1/3 Tabs PO OD for 90 Days');
  frm.duration.value = '90';
  for (const field of [frm.takeMin, frm.takeMax]) {
    field.value = '0.33333334';
    field.dataset = {recordedDose: field.value, exactDose: '1/3'};
  }
  context.refreshSuggestedQuantity();
  assert.deepEqual([frm.sugQtyMin.value, frm.sugQtyMax.value], [30, 30]);
  context.useQtyMax();
  assert.equal(String(frm.quantity.value), '30');
  frm.takeMax.value = '0.5';
  context.refreshSuggestedQuantity();
  assert.deepEqual([frm.sugQtyMin.value, frm.sugQtyMax.value], [30, 45]);
  context.useQtyMax();
  assert.equal(String(frm.quantity.value), '45');
  frm.takeMax.value = '0.33333334';
  delete frm.takeMax.dataset.exactDose;
  context.useQtyMax();
  assert.equal(String(frm.quantity.value), '31');
});

test('an unconfirmed dose cannot replace a recorded quantity with the maximum suggestion', () => {
  for (const action of ['update', 'updateAndPrint']) {
    const original = 'Test Drug\nTake as directed\nQty:14 Repeats:0';
    const {context, frm, submissions, alerts} = legacyEditorForRedraw(original);
    frm.takeMin.value = '2';
    frm.takeMax.value = '0';
    frm.takeOther = {value: '', placeholder: 'Recorded minimum 2. Maximum unconfirmed.'};
    frm.quantity.value = '14';
    frm._rxWrittenPrescription = context.writtenPrescription();
    context.refreshSuggestedQuantity();
    assert.equal(frm.sugQtyMin.value, '');
    assert.equal(frm.sugQtyMax.value, '');
    context.useQtyMax();
    assert.equal(frm.quantity.value, '14');
    context.submitForm(action);
    assert.deepEqual(alerts, []);
    assert.equal(submissions.length, 1);
    assert.match(submissions[0], /Qty:14(?:\s|$)/);

    frm.quantity.value = '18';
    context.useQtyMax();
    assert.equal(frm.quantity.value, '18');
    frm.takeOther.value = '2-3';
    frm.takeMax.value = '3';
    context.refreshSuggestedQuantity();
    context.useQtyMax();
    assert.equal(String(frm.quantity.value), '21');
  }
});

test('an unconfirmed one-sided dose preserves an empty quantity on unrelated changes', () => {
  for (const [min, max] of [['2', '0'], ['2', '-1'], ['-1', '2']]) {
    const {context, frm} = legacyEditorForRedraw('Take as directed');
    frm.takeMin.value = min;
    frm.takeMax.value = max;
    frm.takeOther = {value: '', placeholder: 'Recorded bound'};
    frm.quantity.value = '';
    frm.autoQty.checked = true;
    context.alert = () => assert.fail('An unchanged historical bound must not generate a dose alert');
    context.calcQty();
    assert.equal(frm.quantity.value, '');
    assert.equal(frm.autoQty.checked, false);
  }
});

test('clearing a repeat removes its label from both footer layouts while retaining the restrictions', () => {
  const frm = {quantity: {value: '30 tablets'}, unitName: {value: 'tablets'}, txtRepeat: {value: ''},
    nosubs: {checked: true}, _rxWrittenPrescription: {quantity: '30 tablets', unitName: 'tablets', repeat: '1'}};
  const context = {frm, RxLegacySig, getNoSubs: () => ' No Subs'};
  context.window = context;
  vm.runInNewContext(functionSource('withUnit', 'function replaceScriptDisplay('), context);
  assert.equal(context.withUnit('30 tablets', 'tablets'), '30 tablets');
  for (const separator of ['\n', ' ']) {
    const updated = context.replaceQuantityAndRepeats(' Days\nQty:30 tablets' + separator + 'Repeats:1 No Subs\nLU Code: 123');
    assert.ok(updated.includes('Qty:30 tablets'));
    assert.ok(updated.includes('No Subs\nLU Code: 123'));
    assert.ok(!updated.includes('Repeats:'));
  }
});

test('restored twice weekly directions keep two administrations per week via server preview without a menu entry', () => {
  const {frm, context, select} = legacyEditorForRedraw('Test Drug\nTake 1 Tabs PO twice weekly for 4 Weeks\nQty:8 Repeats:0');
  frm.frequencyCode = select('twice weekly');
  frm.durationUnit = select('W');
  frm.duration.value = frm.txtDuration.value = '4';
  frm.cmbDuration = select('4');
  context.freqMin = context.freqMax = [];
  context.refreshSuggestedQuantity();
  assert.deepEqual([frm.sugQtyMin.value, frm.sugQtyMax.value], [8, 8]);
  frm.frequencyCode = select('Q2Week');
  context.refreshSuggestedQuantity();
  assert.deepEqual([frm.sugQtyMin.value, frm.sugQtyMax.value], [2, 2]);
  frm.frequencyCode = select('unknown');
  context.refreshSuggestedQuantity();
  assert.deepEqual([frm.sugQtyMin.value, frm.sugQtyMax.value], ['', '']);
});

function legacyDrops(directions, dose, sites, quantity, place = sites === 2 ? 'eye' : '') {
  const editor = legacyEditorForRedraw('Test Drug\n' + directions + '\nQty:' + quantity + ' Repeats:0');
  const {frm, context, select} = editor;
  frm.quantity.dataset = {dispensingSites: String(sites), dispensingPlace: place};
  frm.method = select('Instill');
  frm.unit = select('drops');
  frm.route = select('OU');
  frm.frequencyCode = select('twice weekly');
  context.freqMin = context.freqMax = [];
  frm.durationUnit = select('W');
  frm.cmbDuration = select('4');
  frm.duration.value = frm.txtDuration.value = '4';
  frm.quantity.value = quantity;
  frm.take.value = String(dose);
  for (const field of [frm.takeMin, frm.takeMax]) {
    field.value = String(dose);
    field.dataset = {recordedDose: field.value, exactDose: dose + '/1'};
  }
  frm._rxWrittenPrescription = context.writtenPrescription();
  context.refreshSuggestedQuantity();
  return editor;
}

test('legacy Save and Print counts both eyes in a per-eye dose and preserves the written directions', () => {
  assert.match(assembler, /stagedDirections = RxUtil\.readStoredDirections\(rx\);/);
  assert.match(jsp, /data-dispensing-sites="[^>]*writeScriptView\.dispensingSites/);
  assert.match(assembler, /stagedDirections\.suggestionSites\(\)/);
  const directions = 'Instill 1 drop in each eye twice weekly x 4 weeks';
  const {frm, context, alerts, submissions} = legacyDrops(directions, 1, 2, '16');
  assert.deepEqual([frm.sugQtyMin.value, frm.sugQtyMax.value], [16, 16]);
  context.useQtyMax();
  context.submitForm('updateAndPrint');
  assert.deepEqual(alerts, []);
  assert.deepEqual(submissions, ['Test Drug\n' + directions + '\nQty:16 Repeats:0']);
});

test('legacy automatic quantities count a dose for each eye twice, also when its total is written', () => {
  for (const [text, dose, sites] of [['1 drop per eye', 1, 2], ['2 drops total (1 in each eye)', 1, 2]]) {
    const {frm, context} = legacyDrops('Instill ' + text + ' twice weekly x 4 weeks', dose, sites, '16');
    assert.equal(frm.sugQtyMax.value, 16);
    frm.autoQty.checked = true;
    frm.cmbDuration.value = '6';
    context.calcQty();
    assert.equal(String(frm.quantity.value), '24');
  }
});

test('a dose edit and redraw keep the per-eye unit until the route changes', () => {
  const {frm, context, select} = legacyDrops('Instill 1 drop per eye twice weekly x 4 weeks', 1, 2, '16');
  frm.autoQty.checked = true;
  frm.take.value = frm.takeMin.value = frm.takeMax.value = '2';
  context.calcQty();
  assert.equal(frm.quantity.value, '32');
  context.first = false;
  context.writeScriptDisplay();
  assert.match(frm.special.value, /Instill 2 drops in each eye twice weekly/);
  frm.route = select('O.S.');
  context.calcQty();
  assert.equal(frm.autoQty.checked, false);
  assert.deepEqual([frm.sugQtyMin.value, frm.sugQtyMax.value], ['', '']);
  assert.equal(frm.quantity.value, '32');
});

test('a taper or a manual change of site cannot reuse a single schedule suggestion', () => {
  for (const sites of [0, 2]) {
    const {frm, context} = legacyDrops('Instill 1 drop in each eye twice weekly x 4 weeks'
      + (sites ? '' : ' then 1 drop daily for 2 days'), 1, sites, sites ? '16' : '20');
    const quantity = frm.quantity.value;
    if (sites) {
      frm.special.value = frm.special.value.replace('each eye', 'the left eye');
      context.recordManualPrescriptionText(frm.special);
    }
    assert.deepEqual([frm.sugQtyMin.value, frm.sugQtyMax.value], ['', '']);
    context.useQtyMax();
    assert.equal(frm.quantity.value, quantity);
    frm.autoQty.checked = true;
    context.calcQty();
    assert.equal(frm.autoQty.checked, false);
    assert.equal(frm.quantity.value, quantity);
  }
});

test('the full-page editor keeps named days when the frequency field holds only a weekly count', () => {
  const text = 'Instill 1 drop OU BID on Mondays and Tuesdays for 10 days starting Monday';
  const {frm, context, select} = legacyDrops(text, 1, 2, '16');
  frm.quantity.dataset.calendarDependent = 'true';
  frm.frequencyCode = select('BID 2 days weekly');
  frm.durationUnit = select('D');
  frm.cmbDuration = select('10');
  frm.duration.value = frm.txtDuration.value = '10';
  frm._rxWrittenPrescription = context.writtenPrescription();
  const original = frm.special.value;
  frm.autoQty.checked = true;
  context.refreshSuggestedQuantity();
  context.first = false;
  context.writeScriptDisplay();
  assert.equal(frm.special.value, original);
  assert.equal(frm.quantity.value, '16');
  assert.equal(frm.autoQty.checked, false);
  assert.equal(frm.sugQtyMax.value, '');
  assert.match(jsp, /data-calendar-dependent="[^>]*writeScriptView\.calendarDependent/);
  assert.match(assembler, /stagedDirections\.calendarDependent\(\)/);
});

test('changing a custom strength invalidates automatic quantities and shows a review notice', () => {
  const {frm, context} = legacyEditorForRedraw('Metformin 500 mg\nTake 1000 mg BID for 7 days\nQty:28 Repeats:0');
  delete frm.brandName;
  frm.customName = {value: 'Metformin 500 mg'};
  frm.quantity.value = '28';
  frm.quantity.dataset = {dispensingSites: '1'};
  frm.autoQty.checked = true;
  frm._rxWrittenPrescription = context.writtenPrescription();
  frm.customName.value = 'Metformin 1000 mg';
  const notice = {hidden: true};
  context.document.getElementById = id => id === 'productChangedNotice' ? notice : null;
  context.writeScriptDisplay();
  assert.equal(frm.autoQty.checked, false);
  assert.equal(frm.sugQtyMax.value, '');
  assert.equal(notice.hidden, false);
  assert.equal(frm.quantity.dataset.dispensingSites, '0');
});

test('legacy eye-drop counts cannot replace a bottle, volume or time-based supply', () => {
  for (const unit of ['bottle', 'bottles', 'bottle (5 mL)', 'mL', 'weeks']) {
    const {frm, context, submissions} = legacyDrops('Instill 1 drop in each eye twice weekly for 4 weeks', 1, 2, '1');
    frm.unitName.value = unit;
    const original = frm.special.value.replace('Qty:1 ', 'Qty:1 ' + unit + ' ');
    frm.special.value = original;
    frm._rxWrittenPrescription = context.writtenPrescription();
    context.refreshSuggestedQuantity();
    assert.deepEqual([frm.sugQtyMin.value, frm.sugQtyMax.value], ['', ''], unit);
    context.useQtyMax();
    assert.equal(frm.quantity.value, '1');
    context.submitForm('updateAndPrint');
    assert.deepEqual(submissions, [original], unit);

    frm.autoQty.checked = true;
    frm.cmbDuration.value = '6';
    context.calcQty();
    assert.equal(frm.autoQty.checked, false);
    assert.equal(frm.quantity.value, '1');
    assert.equal(frm.unitName.value, unit);
    assert.equal(frm.special.value, original.replace('4 weeks', '6 weeks'));
  }
});

test('a dispensing unit written inside a historical quantity cannot become a bare count', () => {
  const {context, frm} = legacyDrops('Instill 1 drop in each eye twice weekly for 4 weeks', 1, 2, '1 bottle');
  frm.autoQty.checked = true;
  context.calcQty();
  context.useQtyMax();
  assert.equal(frm.quantity.value, '1 bottle');
  assert.equal(frm.sugQtyMax.value, '');
  assert.equal(frm.autoQty.checked, false);
});

test('editing the dispensing unit clears incompatible suggestions and keeps compatible counts', () => {
  assert.match(jsp, /name="unitName"[^>]*data-on-input="rx-write\.dispensing-unit-input"/);
  assert.match(js, /'rx-write\.dispensing-unit-input': function \(\) \{\s*refreshSuggestedQuantity\(\{debounceMs: 180\}\);\s*\}/);
  for (const [dose, dispense] of [['Drops', 'drop'], ['Tabs', 'tablets'], ['mL', 'ml'], ['Puffs', 'puff']]) {
    const {context, frm, select} = legacyEditorForRedraw('Test Drug\nTake 1 ' + dose + ' OD for 7 days\nQty:7 Repeats:0');
    frm.unit = select(dose);
    frm.applySuggestedQuantity = {disabled: false};
    context.document.getElementById = () => ({hasChildNodes: () => false, appendChild() {}, setAttribute() {}, removeAttribute() {}});
    context.document.createTextNode = value => value;
    vm.runInNewContext(functionSource('quantitySuggestionUnavailable', 'function clearUnconfirmedQuantitySuggestion('), context);
    vm.runInNewContext(functionSource('customQty', 'function prepareOutsideProvider('), context);
    frm.unitName.value = 'bottle';
    context.customQty('7');
    assert.equal(frm.sugQtyMax.value, '');
    assert.equal(frm.autoQty.checked, false);
    assert.equal(frm.autoQty.disabled, true);
    assert.equal(frm.applySuggestedQuantity.disabled, true);
    frm.quantity.value = '2';
    frm.unitName.value = dispense;
    context.refreshSuggestedQuantity();
    assert.equal(frm.sugQtyMax.value, 7, dispense);
    assert.equal(frm.autoQty.checked, false);
    assert.equal(frm.autoQty.disabled, false);
    assert.equal(frm.applySuggestedQuantity.disabled, false);
    assert.equal(frm.quantity.value, '2');
  }
});

test('an incomplete or unsupported schedule clears a previous suggestion without changing the quantity', () => {
  for (const [field, value] of [
    ['durationUnit', ''], ['durationUnit', 'hours'], ['duration', ''], ['duration', '0'],
    ['takeMin', '0'], ['takeMax', ''], ['frequencyCode', 'unknown'],
  ]) {
    const {context, frm} = legacyDrops('Instill 1 drop in each eye twice weekly for 4 weeks', 1, 2, '16');
    frm[field].value = value;
    if (field === 'duration') frm.cmbDuration.value = value;
    frm.autoQty.checked = true;
    context.refreshSuggestedQuantity();
    assert.deepEqual([frm.sugQtyMin.value, frm.sugQtyMax.value], ['', ''], field);
    assert.equal(frm.autoQty.checked, false);
    context.useQtyMax();
    assert.equal(frm.quantity.value, '16');
    frm.autoQty.checked = true;
    context.calcQty();
    assert.equal(frm.autoQty.checked, false);
    assert.equal(frm.quantity.value, '16');
  }
});

test('redrawing a shared drop dose keeps the total explicit for a subsequent parse', () => {
  for (const route of ['OU', 'O.U.']) {
    const {frm, context, select} = legacyDrops('Instill 2 drops (split between both eyes) twice weekly for 4 weeks', 2, 1, '16');
    frm.route = select(route);
    frm._rxWrittenPrescription = context.writtenPrescription();
    context.first = false;
    context.writeScriptDisplay();
    assert.match(frm.special.value, /Instill 2 drops total for both eyes twice weekly for 4\s*Weeks/);
    assert.equal(frm.sugQtyMax.value, 16);
  }
});

test('a dose edit and redraw name the ears or nostrils that the directions treat, not the eyes', () => {
  assert.match(jsp, /data-dispensing-place="[^>]*writeScriptView\.dispensingPlace/);
  assert.match(assembler, /stagedDirections\.pairedPlace\(\)/);
  for (const place of ['ear', 'nostril']) {
    const {frm, context} = legacyDrops(`Instill 1 drop in each ${place} twice weekly x 4 weeks`, 1, 2, '16', place);
    frm.take.value = frm.takeMin.value = frm.takeMax.value = '2';
    context.first = false;
    context.writeScriptDisplay();
    assert.match(frm.special.value, new RegExp(`Instill 2 drops in each ${place} twice weekly`));
  }
});

test('switching between one and both eyes clears a previous single-site or shared-total suggestion', () => {
  for (const [from, to] of [['O.S.', 'O.U.'], ['OU', 'O.D.']]) {
    const dose = from === 'OU' ? '2 drops total OU' : '2 drops O.S.';
    const {frm, context, select} = legacyDrops('Instill ' + dose + ' twice weekly for 4 weeks', 2, 1, '16');
    frm.route = select(from);
    frm._rxWrittenPrescription = context.writtenPrescription();
    frm.route = select(to);
    frm.autoQty.checked = true;
    context.calcQty();
    assert.deepEqual([frm.sugQtyMin.value, frm.sugQtyMax.value], ['', '']);
    assert.equal(frm.autoQty.checked, false);
    assert.equal(frm.quantity.value, '16');
  }
});

test('legacy RD redraw maps a DrugRef strength or concentration unit to the form administration unit (#7327)', () => {
  const unitSelect = jsp.slice(jsp.indexOf('id="legacyDoseUnit"'), jsp.indexOf('</select>', jsp.indexOf('id="legacyDoseUnit"')));
  assert.match(unitSelect, /data-drug-form=/);
  assert.match(unitSelect, /data-strength-unit=/);
  assert.match(unitSelect, /data-administration-unit=/);
  assert.match(jsp, /key="WriteScript\.redrawSelectUnit"\s+var="rxMsgRedrawSelectUnit"/);
  assert.match(jsp, /data-msg-redraw-select-unit="\$\{carlos:forHtmlAttribute\(rxMsgRedrawSelectUnit\)\}"/);
  assert.match(jsp, /key="WriteScript\.reconcile\.manual"\s+var="rxMsgManual"/);
  assert.match(jsp, /data-msg-manual="\$\{carlos:forHtmlAttribute\(rxMsgManual\)\}"/);
  for (const locale of ['en', 'fr', 'es', 'pt_BR', 'pl']) {
    const props = fs.readFileSync(path.join(__dirname, `../src/main/resources/oscarResources_${locale}.properties`), 'utf8');
    assert.match(props, /^WriteScript\.redrawSelectUnit=.+/m, `missing WriteScript.redrawSelectUnit in ${locale}`);
  }
  for (const [drugForm, strengthUnit, optionValue, optionText, serverUnit, take, expectedUnit] of [
    ['TABLET', 'MG', 'MG', 'MG', 'Tabs', '2', 'Tabs'],
    ['ORAL SUSPENSION', 'mg/5mL', 'mg/5mL', 'mg/5mL', 'mL', '5', 'mL'],
    ['ORAL SOLUTION', 'MG/ML', 'MG/ML', 'MG/ML', 'mL', '5', 'mL'],
    ['CAPSULE', 'MG', 'MG', 'MG', 'Caps', '1', 'Caps'],
    ['OPHTHALMIC SOLUTION', '%', '%', '%', 'Drops', '1', 'Drops'],
    ['NASAL SPRAY', 'MCG/ACT', 'MCG/ACT', 'MCG/ACT', 'Sprays', '2', 'Sprays'],
    ['TABLET', 'MCG', 'micg', '\u00B5g', 'Tabs', '1', 'Tabs'],
    ['TABLET', '\u00B5g', 'micg', '\u00B5g', 'Tabs', '1', 'Tabs'],
    ['TABLET', '\u03BCg', 'micg', '\u03BCg', 'Tabs', '1', 'Tabs'],
    ['TRANSDERMAL PATCH', 'MCG', 'micg', '\u00B5g', 'Patch', '1', 'Patch'],
  ]) {
    const {frm, context} = legacyEditorForRedraw('');
    frm.unit = {
      selectedIndex: 0,
      value: optionValue,
      dataset: {drugForm, strengthUnit, administrationUnit: serverUnit},
      options: [{text: optionText, value: optionValue}],
    };
    frm.take.value = frm.takeMin.value = frm.takeMax.value = take;
    frm.frequencyCode.value = 'BID';
    frm.cmbDuration.value = '10';
    frm.duration.value = '10';
    context.first = false;
    context.writeScriptDisplay();
    assert.match(frm.special.value, new RegExp(`Take ${take} ${expectedUnit} PO BID for 10\\s*Days`),
      `${drugForm} / ${strengthUnit} (${optionValue})`);
    assert.ok(!frm.special.value.includes(`Take ${take} ${optionText}`),
      `must not print converted dose count with strength unit ${optionText}`);
  }

  // Server fail-closed refusal (empty data-administration-unit) must NEVER fall back to client regex guessing.
  for (const [drugForm, strengthUnit, optionValue, optionText] of [
    ['CUSTOM COMPOUND', 'MG', 'MG', 'MG'],
    ['SOLUTION', 'UNIT/ML', 'UNIT/ML', 'UNIT/ML'],
    ['OPHTHALMIC GEL', '%', '%', '%'],
    ['SOLUTION FOR INJECTION', 'MG/ML', 'MG/ML', 'MG/ML'],
    ['POWDER', 'MG', 'MG', 'MG'],
  ]) {
    const warnings = [];
    const original = 'Test Drug\nTake 20 mg PO BID for 10 Days\nQty:40 Repeats:0';
    const {frm, context} = legacyEditorForRedraw(original);
    context.addWarning = msg => warnings.push(msg);
    frm.unit = {
      selectedIndex: 0,
      value: optionValue,
      dataset: {drugForm, strengthUnit, administrationUnit: ''},
      options: [{text: optionText, value: optionValue}],
    };
    frm.take.value = frm.takeMin.value = frm.takeMax.value = '2';
    context.first = false;
    context.writeScriptDisplay();
    assert.equal(frm.special.value, original, `${drugForm} must fail closed`);
    assert.equal(frm._rxUnreconciledSpecial, original);
    assert.equal(warnings.length, 1);
    assert.equal(warnings[0], 'redraw-select-unit');
  }

  // Unicode microgram normalization and squirt <-> spray equivalence.
  assert.equal(RxLegacySig.normalizeStrengthUnitToken('\u00B5g'), 'MCG');
  assert.equal(RxLegacySig.normalizeStrengthUnitToken('\u03BCg'), 'MCG');
  assert.equal(RxLegacySig.normalizeStrengthUnitToken('\u039CG'), 'MCG');
  assert.equal(RxLegacySig.comparableDispensingUnit('Squirts'), RxLegacySig.comparableDispensingUnit('Sprays'));
  assert.equal(RxLegacySig.comparableDispensingUnit('squirt'), RxLegacySig.comparableDispensingUnit('spray'));
  assert.equal(RxLegacySig.comparableDispensingUnit('gm'), RxLegacySig.comparableDispensingUnit('g'));
  assert.equal(RxLegacySig.comparableDispensingUnit('Supp'), RxLegacySig.comparableDispensingUnit('suppositories'));
  assert.equal(RxLegacySig.comparableDispensingUnit('Inhalations'), RxLegacySig.comparableDispensingUnit('puffs'));
  for (const [input, expected] of [
    ['lozenges', 'lozenge'],
    ['troches', 'lozenge'],
    ['pastilles', 'lozenge'],
    ['pumps', 'pump'],
    ['scoops', 'scoop'],
    ['scoopfuls', 'scoop'],
    ['capfuls', 'scoop'],
    ['applicators', 'applicator'],
    ['applicatorful', 'applicator'],
    ['applications', 'application'],
    ['sachets', 'sachet'],
    ['packets', 'sachet'],
    ['nebules', 'nebule'],
    ['nebs', 'neb'],
    ['cprs', 'tablet'],
    ['cc', 'ml'],
    ['\u00b5g', 'mcg'],
    ['\u03bcg', 'mcg'],
    ['ug', 'mcg'],
    ['iu', 'unit'],
    ['units', 'unit'],
    ['2   capsules', '2 capsule'],
  ]) {
    assert.equal(RxLegacySig.comparableDispensingUnit(input), expected, `${input} -> ${expected}`);
  }
  for (const [doseUnit, supplyUnit] of [
    ['lozenge', 'lozenges'],
    ['pump', 'pumps'],
    ['scoop', 'scoops'],
    ['applicator', 'applicators'],
    ['application', 'applications'],
    ['sachet', 'packets'],
    ['nebule', 'nebules'],
  ]) {
    const unitFrm = {
      quantity: {value: '', dataset: {}},
      takeMin: {value: '1'},
      takeMax: {value: '1'},
      duration: {value: '7'},
      durationUnit: {value: 'D'},
      unitName: {value: supplyUnit},
      unit: {selectedIndex: 0, options: [{text: doseUnit, value: doseUnit}], dataset: {}},
    };
    assert.equal(
      RxLegacySig.quantitySuggestionUnavailable(unitFrm),
      false,
      `${doseUnit} vs ${supplyUnit} must not short-circuit preview XHR`
    );
  }
  assert.equal(
    RxLegacySig.quantitySuggestionUnavailable({
      quantity: {value: '', dataset: {}},
      takeMin: {value: '1'},
      takeMax: {value: '1'},
      duration: {value: '7'},
      durationUnit: {value: 'D'},
      unitName: {value: 'bottles'},
      unit: {selectedIndex: 0, options: [{text: 'lozenge', value: 'lozenge'}], dataset: {}},
    }),
    true,
    'incompatible container unit still short-circuits preview XHR'
  );
  assert.equal(RxLegacySig.administrationUnitForForm, undefined);

  // Server data-can-redraw="false" preserves complex/multi-step directions on redraw.
  const taper = 'Test Drug\nTake 2 Tabs daily x 5 days then 1 Tab daily x 5 days\nQty:15 Repeats:0';
  const taperEditor = legacyEditorForRedraw(taper);
  taperEditor.frm.quantity.dataset.canRedraw = 'false';
  taperEditor.frm.take.value = taperEditor.frm.takeMin.value = taperEditor.frm.takeMax.value = '3';
  taperEditor.context.first = false;
  taperEditor.context.writeScriptDisplay();
  assert.equal(taperEditor.frm.special.value, taper);

  // Explicit user choice of an administration unit still redraws normally when canRedraw is true.
  const explicit = legacyEditorForRedraw('');
  explicit.frm.unit = {
    selectedIndex: 0,
    value: 'mL',
    dataset: {drugForm: 'CUSTOM COMPOUND', strengthUnit: 'MG', administrationUnit: ''},
    options: [{text: 'mL', value: 'mL'}],
  };
  explicit.frm.take.value = explicit.frm.takeMin.value = explicit.frm.takeMax.value = '2';
  explicit.frm.quantity.dataset.canRedraw = 'true';
  explicit.context.first = false;
  explicit.context.writeScriptDisplay();
  assert.match(explicit.frm.special.value, /Take 2 mL PO OD for 7\s*Days/);
});

test('server-seeded WriteScript.jsp pageLoad makes zero XHRs and useQtyMax reuses cached preview', () => {
  assert.match(assembler, /LegacySigPreviewService\.initialLegacyPreview\(/);
  assert.match(jsp, /data-preview-seeded="true"/);
  assert.equal((js.match(/function\s+customQty\s*\(/g) || []).length, 1, 'duplicate inline customQty must be removed');
  assert.doesNotMatch(legacySigSource, /\.abort\s*\(/, 'rx-legacy-sig.js must never call xhr.abort()');

  const {frm, context} = legacyEditorForRedraw('Test Drug\nTake 1 Tabs PO OD for 7 Days\nQty:5 Repeats:0');
  const ajax = stubPreviewServer({frm});
  const noticeEl = {textContent: 'Check the quantity: the directions come to 7.'};
  const controls = {ocheck: {checked: false}, otext: {style: {}}, legacyQuantityNotice: noticeEl};
  frm.outsideProviderName = {value: ''};
  frm.outsideProviderOhip = {value: ''};
  frm.quantity.value = '5';
  frm.quantity.dataset = {dispensingSites: '1', calendarDependent: 'false', previewSeeded: 'true'};
  frm.sugQtyMin.value = '7';
  frm.sugQtyMax.value = '7';
  context.CarlosAjax = ajax;
  context.config = {};
  context.document = {forms: {frm}, getElementById: id => controls[id] || {hidden: true}};
  vm.runInNewContext(functionSource('prepareOutsideProvider', 'function showHideOutsideProvider('), context);
  vm.runInNewContext(functionSource('pageLoad', 'window.showAddText ='), context);

  context.pageLoad();
  assert.equal(ajax.requests.length, 0, 'server-seeded pageLoad must issue zero XHRs');

  // Clicking << immediately uses the cached seeded max with zero XHRs and clears the mismatch notice.
  context.useQtyMax();
  assert.equal(ajax.requests.length, 0, 'useQtyMax must reuse fresh seeded cache without XHR');
  assert.equal(frm.quantity.value, '7');
  assert.equal(noticeEl.textContent, '');
});

test('RxLegacySig defaults to async POST, coalesces debounced keystrokes, and discards out-of-order responses by seq', () => {
  const frm = {
    getAttribute: name => name === 'data-preview-url' ? '/carlos/rx/writeScriptPreviewQuantity' : null,
    demographicNo: {value: '42'}, randomId: {value: '99'}, draftRevision: {value: 'r7'},
    takeMin: {value: '1'}, takeMax: {value: '1'},
    frequencyCode: {selectedIndex: 0, value: 'OD', options: [{value: 'OD', dataset: {dailyMin: '1', dailyMax: '1'}}]},
    duration: {value: '7'}, durationUnit: {value: 'D'},
    unit: {selectedIndex: 0, value: 'tab', options: [{text: 'Tabs', value: 'tab'}], dataset: {}},
    unitName: {value: ''},
    quantity: {value: '5', dataset: {dispensingSites: '1', calendarDependent: 'false'}},
    autoQty: {checked: false},
    sugQtyMin: {value: ''}, sugQtyMax: {value: ''},
  };
  const ajax = stubPreviewServer({
    frm,
    async: true,
    quantityNotice: (p, base) => base.available
      ? (p.get('autoQty') === 'true' || p.get('quantity') === String(base.suggestedMax)
        ? '' : `Check the quantity: the directions come to ${base.suggestedMax}.`)
      : 'Check the quantity, not calculated: no length of treatment.',
  });
  let notice = '';
  const timers = new Map();
  let nextTimerId = 1;
  const fakeSetTimeout = (fn, ms) => {
    const id = nextTimerId++;
    timers.set(id, {fn, ms});
    return id;
  };
  const fakeClearTimeout = id => { timers.delete(id); };

  // Rapid debounced keystrokes coalesce into a single async POST.
  for (const dur of ['1', '10', '14']) {
    frm.duration.value = dur;
    RxLegacySig.requestQuantityPreview({
      frm, CarlosAjax: ajax, freqMin: [1], freqMax: [1], debounceMs: 180,
      setTimeout: fakeSetTimeout, clearTimeout: fakeClearTimeout,
      applySuggestion: res => { notice = res.quantityNotice; },
      clearSuggestion: res => { if (res && typeof res.quantityNotice === 'string') notice = res.quantityNotice; },
    });
  }
  assert.equal(ajax.requests.length, 0, 'debounced calls wait for timer');
  assert.equal(timers.size, 1, 'earlier debounce timers were canceled');
  [...timers.values()][0].fn();
  assert.equal(ajax.requests.length, 1);
  assert.equal(ajax.requests[0].synchronous, false, 'default preview transport must be asynchronous');
  assert.equal(ajax.pending[0].params.get('duration'), '14');
  assert.equal(ajax.pending[0].params.get('autoQty'), 'false');

  // Fire a second immediate async request before the first resolves; deliver them out of order.
  frm.duration.value = '30';
  RxLegacySig.requestQuantityPreview({
    frm, CarlosAjax: ajax, freqMin: [1], freqMax: [1],
    applySuggestion: res => { notice = res.quantityNotice; },
    clearSuggestion: res => { if (res && typeof res.quantityNotice === 'string') notice = res.quantityNotice; },
  });
  assert.equal(ajax.pending.length, 2);
  ajax.pending[1].deliver();
  assert.equal(frm.sugQtyMax.value, 30);
  assert.equal(notice, 'Check the quantity: the directions come to 30.');
  // Late first response (duration=14) must be ignored via monotonic seq.
  ajax.pending[0].deliver();
  assert.equal(frm.sugQtyMax.value, 30);
  assert.equal(notice, 'Check the quantity: the directions come to 30.');

  // Unavailable server response passes result to clearSuggestion so notice updates live.
  frm.duration.value = '';
  RxLegacySig.requestQuantityPreview({
    frm, CarlosAjax: ajax, freqMin: [1], freqMax: [1],
    applySuggestion: () => assert.fail('unavailable preview must not apply'),
    clearSuggestion: res => {
      frm.sugQtyMax.value = '';
      if (res && typeof res.quantityNotice === 'string') notice = res.quantityNotice;
    },
  });
  ajax.pending[2].deliver();
  assert.equal(frm.sugQtyMax.value, '');
  assert.equal(notice, 'Check the quantity, not calculated: no length of treatment.');
});

test('autoQty async callback does not clobber manual quantity typed in flight, and submitForm flushes sync only when pending', () => {
  const {frm, context, submissions} = legacyEditorForRedraw('Test Drug\nTake 1 Tabs PO OD for 7 Days\nQty:7 Repeats:0');
  const ajax = stubPreviewServer({frm, async: true});
  const noticeEl = {textContent: '', setAttribute() {}, removeAttribute() {}};
  context.CarlosAjax = ajax;
  context.document = {forms: {frm}, getElementById: id => id === 'legacyQuantityNotice' ? noticeEl : {hidden: true}};
  frm.autoQty.checked = true;
  frm._rxWrittenPrescription = context.writtenPrescription();

  // Edit duration -> async request #1 starts while autoQty is checked.
  frm.cmbDuration.value = '14';
  context.calcQty();
  assert.equal(ajax.requests.length, 1);
  assert.equal(ajax.requests[0].synchronous, false);
  assert.equal(ajax.pending.length, 1);

  // User manually types 10 in quantity before request #1 resolves.
  frm.quantity.value = '10';
  context.customQty('10', 0);
  assert.equal(frm.autoQty.checked, false);
  // Late response #1 must NOT overwrite manual quantity 10.
  ajax.pending[0].deliver();
  assert.equal(frm.quantity.value, '10');
  ajax.pending[1].deliver();
  assert.equal(frm.quantity.value, '10');
  assert.equal(frm.sugQtyMax.value, 14);

  // Submitting with autoQty unchecked performs zero synchronous XHRs.
  context.writeScriptDisplay();
  const reqCountBeforeManualSubmit = ajax.requests.length;
  context.submitForm('update');
  assert.equal(ajax.requests.length, reqCountBeforeManualSubmit);
  assert.equal(submissions.length, 1);

  // Re-check autoQty and start an in-flight edit; submitForm flushes synchronously so autoQty lands before submit.
  frm.autoQty.checked = true;
  frm.cmbDuration.value = '30';
  context.calcQty();
  assert.equal(ajax.requests.at(-1).synchronous, false);
  assert.equal(RxLegacySig.hasPendingPreview(frm, context.freqMin, context.freqMax), true);

  context.submitForm('updateAndPrint');
  assert.equal(ajax.requests.at(-1).synchronous, true, 'submitForm must sync-flush only when autoQty has a pending preview');
  assert.equal(frm.quantity.value, '30');
  assert.equal(submissions.length, 2);
  assert.match(submissions[1], /for 30\s*Days[\s\S]*Qty:30/);
});

test('M1: explicit user selection of a strength unit is preserved and sent as doseUnitUserSelected=true', () => {
  assert.match(jsp, /id="legacyDoseUnit"[^>]*data-user-selected="false"/);
  assert.match(jsp, /id="legacyDoseUnit"[^>]*data-on-change="rx-write\.unit-change"/);
  assert.match(js, /'rx-write\.unit-change': function \(control\) \{\s*control\.dataset\.userSelected = 'true';\s*calcQty\(\);\s*\}/);

  // Catalog-seeded MG (userSelected='false') still resolves to server administrationUnit 'Tabs'.
  const seededUnit = {
    selectedIndex: 0,
    value: 'mg',
    options: [{text: 'mg', value: 'mg'}],
    dataset: {strengthUnit: 'MG', administrationUnit: 'Tabs', userSelected: 'false'},
  };
  assert.deepEqual(RxLegacySig.resolveAdministrationUnit(seededUnit), {ok: true, unit: 'Tabs'});

  // Once explicitly selected by the prescriber, MG is NOT rewritten to Tabs and marks tablets incompatible.
  seededUnit.dataset.userSelected = 'true';
  assert.deepEqual(RxLegacySig.resolveAdministrationUnit(seededUnit), {ok: true, unit: 'mg'});

  const frm = {
    takeMin: {value: '1'}, takeMax: {value: '1'},
    frequencyCode: {selectedIndex: 0, value: 'OD', options: [{value: 'OD', dataset: {dailyMin: '1', dailyMax: '1'}}]},
    duration: {value: '30'}, durationUnit: {value: 'D'},
    unit: seededUnit,
    unitName: {value: 'tablets'},
    quantity: {value: '', dataset: {dispensingSites: '1', calendarDependent: 'false'}},
    autoQty: {checked: false},
  };
  assert.equal(RxLegacySig.quantitySuggestionUnavailable(frm), true,
    'explicitly selected mg must fail closed against dispensing unit tablets');
  frm.unitName.value = '';
  assert.equal(RxLegacySig.quantitySuggestionUnavailable(frm), true,
    'a mass dose with no dispensing unit cannot become a bare tablet count');
  frm.unitName.value = 'mg';
  assert.equal(RxLegacySig.quantitySuggestionUnavailable(frm), false);
  const params = RxLegacySig.buildPreviewParams(frm, [1], [1]);
  assert.equal(params.get('doseUnitUserSelected'), 'true');

  frm.unitName.value = '';
  frm.unit.options[0] = {text: 'gm', value: 'gm'};
  assert.equal(RxLegacySig.quantitySuggestionUnavailable(frm), true);
  frm.unit.dataset.administrationUnit = 'gm';
  assert.equal(RxLegacySig.quantitySuggestionUnavailable(frm), false);
});

test('reopening a recorded 5 mg dose cannot redraw it as five tablets or preview a tablet count', () => {
  const original = 'Test Drug\nTake 5 mg PO OD for 7 Days\nQty:7 Repeats:0';
  const {frm, context, select} = legacyEditorForRedraw(original);
  frm.take.value = frm.takeMin.value = frm.takeMax.value = '5';
  frm.unit = select('mg');
  // The stored bound (5 mg) differs from the parser's normalized dose (1 tablet).
  frm.unit.dataset = {userSelected: 'false', strengthUnit: 'mg', administrationUnit: ''};
  frm._rxWrittenPrescription = context.writtenPrescription();
  context.first = false;
  context.writeScriptDisplay();
  assert.equal(frm.special.value, original);
  assert.equal(frm._rxUnreconciledSpecial, original);
  context.refreshSuggestedQuantity();
  assert.equal(context.CarlosAjax.requests.length, 0);
  assert.equal(frm.sugQtyMax.value, '');
  assert.equal(frm.quantity.value, '7');

  frm.unit.dataset.userSelected = 'true';
  context.first = false;
  context.writeScriptDisplay();
  assert.match(frm.special.value, /Take 5 mg PO OD/);
  assert.equal(frm._rxUnreconciledSpecial, null);
});

test('M2: preview XHR failure surfaces an accessible alert and aborts submitForm instead of submitting stale quantity', () => {
  const {frm, context, submissions} = legacyEditorForRedraw('Test Drug\nTake 1 Tabs PO OD for 7 Days\nQty:7 Repeats:0');
  const ajax = stubPreviewServer({frm, async: true, failStatus: 500});
  let alertRole = 'status';
  let alertCalls = [];
  const noticeEl = {
    textContent: '',
    dataset: {previewError: 'Suggested quantity could not be calculated right now.'},
    setAttribute(name, value) { if (name === 'role') alertRole = value; },
  };
  context.CarlosAjax = ajax;
  context.alert = msg => { alertCalls.push(msg); };
  context.document = {forms: {frm}, getElementById: id => id === 'legacyQuantityNotice' ? noticeEl : {hidden: true}};
  frm.autoQty.checked = true;
  frm._rxWrittenPrescription = context.writtenPrescription();

  // Edit duration while autoQty is checked; async request starts, then user immediately clicks Save.
  frm.cmbDuration.value = '30';
  context.calcQty();
  assert.equal(RxLegacySig.hasPendingPreview(frm, context.freqMin, context.freqMax), true);

  // Sync flush fails with HTTP 500: must alert, switch notice role to alert, focus quantity, and abort submit.
  context.submitForm('updateAndPrint');
  assert.equal(submissions.length, 0, 'failed autoQty sync flush must abort submitForm instead of submitting stale Qty:7');
  assert.equal(frm.autoQty.checked, false);
  assert.equal(alertRole, 'alert');
  assert.ok(noticeEl.textContent.length > 0, 'preview failure must surface a visible notice');
  assert.equal(alertCalls.length, 1);
  assert.equal(frm.quantity.focused, true);
});

test('M3: invalidatePreview and in-flight unavailability guard discard stale async responses', () => {
  const frm = {
    getAttribute: name => name === 'data-preview-url' ? '/carlos/rx/writeScriptPreviewQuantity' : null,
    demographicNo: {value: '42'}, randomId: {value: '99'}, draftRevision: {value: 'r7'},
    takeMin: {value: '1'}, takeMax: {value: '1'},
    frequencyCode: {selectedIndex: 0, value: 'OD', options: [{value: 'OD', dataset: {dailyMin: '1', dailyMax: '1'}}]},
    duration: {value: '14'}, durationUnit: {value: 'D'},
    unit: {selectedIndex: 0, value: 'tab', options: [{text: 'Tabs', value: 'tab'}], dataset: {userSelected: 'false'}},
    unitName: {value: ''},
    quantity: {value: '', dataset: {dispensingSites: '1', calendarDependent: 'false'}},
    autoQty: {checked: true},
    sugQtyMin: {value: ''}, sugQtyMax: {value: ''},
  };
  const ajax = stubPreviewServer({frm, async: true});
  let applied = 0;
  let cleared = 0;

  // Case 1: invalidatePreview cancels an in-flight preview so late arrival does not apply.
  RxLegacySig.requestQuantityPreview({
    frm, CarlosAjax: ajax, freqMin: [1], freqMax: [1], autoUpdateQuantity: true,
    applySuggestion: () => { applied += 1; },
    clearSuggestion: () => { cleared += 1; },
  });
  assert.equal(ajax.pending.length, 1);
  RxLegacySig.invalidatePreview(frm);
  ajax.pending[0].deliver();
  assert.equal(applied, 0, 'invalidated in-flight preview must be discarded on arrival');
  assert.equal(frm.sugQtyMax.value, '');

  // Case 2: form becomes unavailable (incompatible supply unit) while async preview is in flight.
  RxLegacySig.requestQuantityPreview({
    frm, CarlosAjax: ajax, freqMin: [1], freqMax: [1], autoUpdateQuantity: true,
    applySuggestion: () => { applied += 1; },
    clearSuggestion: () => { cleared += 1; },
  });
  assert.equal(ajax.pending.length, 2);
  frm.unitName.value = 'bottle';
  ajax.pending[1].deliver();
  assert.equal(applied, 0, 'response arriving after form became unavailable must not apply');
  assert.equal(cleared, 1);
  assert.equal(frm.sugQtyMax.value, '');
});

function editAutomaticDuration() {
  const editor = legacyEditorForRedraw('Test Drug\nTake 1 Tabs PO OD for 7 Days\nQty:7 Repeats:0');
  const {frm, context} = editor;
  const server = {frm, async: true, failStatus: 500};
  const ajax = stubPreviewServer(server);
  context.CarlosAjax = ajax;
  frm.autoQty.checked = true;
  frm._rxWrittenPrescription = context.writtenPrescription();
  frm.cmbDuration.value = '30';
  context.calcQty();
  return {...editor, server, ajax};
}

test('clearing and retyping a custom dose refreshes only automatic quantities on Save and Print', () => {
  for (const automatic of [true, false]) {
    for (const saveBeforePreview of [true, false]) {
      const quantity = automatic ? '7' : '10';
      const {frm, context, submissions} = legacyEditorForRedraw(
        `Test Drug\nTake 1 Tabs PO OD for 7 Days\nQty:${quantity} Repeats:0`);
      frm.take.value = 'Other';
      frm.takeOther = {
        value: '1', parentElement: {}, validity: {valid: true},
        setCustomValidity(message) { this.validity.valid = !message; },
        reportValidity() { return this.validity.valid; },
      };
      frm.quantity.value = frm.quantity.defaultValue = quantity;
      frm.autoQty.checked = automatic;
      frm._rxWrittenPrescription = context.writtenPrescription();
      RxLegacySig.seedInitialPreview(frm, context.freqMin, context.freqMax);
      context.CarlosAjax = stubPreviewServer({frm, async: true});
      vm.runInNewContext(functionSource('takeChg', 'function brandChg'), context);

      frm.takeOther.value = '';
      context.takeChg(180);
      frm.takeOther.value = '2';
      context.takeChg(0);
      if (!saveBeforePreview) context.CarlosAjax.pending[0].deliver();
      context.submitForm('updateAndPrint');
      assert.deepEqual(submissions, [
        `Test Drug\nTake 2 Tabs PO OD for 7 Days\nQty:${automatic ? '14' : '10'} Repeats:0`,
      ]);
    }
  }
});

test('a directions edit during an automatic preview requires a confirmed quantity before saving', () => {
  const {frm, context, server, ajax, submissions} = editAutomaticDuration();
  server.failStatus = 0;
  frm.quantity.dataset.dispensingSites = '1';
  const notice = {textContent: '', setAttribute(name, value) { this[name] = value; }, removeAttribute(name) { delete this[name]; }};
  context.document.getElementById = id => id === 'legacyQuantityNotice' ? notice : {hidden: true};
  frm.special.value = frm.special.value.replace('30 Days', '30 Days with food');
  context.recordManualPrescriptionText(frm.special);
  assert.equal(notice.role, 'alert');
  assert.ok(notice.textContent);
  assert.equal(frm.autoQty.checked, false);
  assert.equal(frm.quantity.value, '7');
  context.submitForm('update');
  ajax.pending[0].deliver();
  context.submitForm('updateAndPrint');
  assert.deepEqual(submissions, []);
  assert.equal(ajax.requests.length, 1, 'the invalidated schedule cannot be re-used');

  frm.quantity.value = '30';
  context.customQty('30', 0);
  context.writeScriptDisplay();
  context.submitForm('updateAndPrint');
  assert.deepEqual(submissions, ['Test Drug\nTake 1 Tabs PO OD for 30 Days with food\nQty:30 Repeats:0']);
});

test('canceling a debounced preview only requires reconfirming an automatic count', () => {
  for (const automatic of [true, false]) {
    const {frm, context, submissions} = legacyEditorForRedraw('Test Drug\nTake 1 Tabs PO OD for 7 Days\nQty:7 Repeats:0');
    frm.quantity.dataset.dispensingSites = '1';
    frm.autoQty.checked = automatic;
    frm._rxWrittenPrescription = context.writtenPrescription();
    frm.take.value = frm.takeMin.value = frm.takeMax.value = '2';
    context.calcQty(180);
    frm.special.value = frm.special.value.replace('7 Days', '7 Days with food');
    context.recordManualPrescriptionText(frm.special);
    context.submitForm('updateAndPrint');
    assert.equal(context.CarlosAjax.requests.length, 0);
    assert.equal(submissions.length, automatic ? 0 : 1);
  }
});

test('a directions edit after a completed automatic preview keeps the confirmed quantity', () => {
  const {frm, context, server, ajax, submissions} = editAutomaticDuration();
  server.failStatus = 0;
  frm.quantity.dataset.dispensingSites = '1';
  ajax.pending[0].deliver();
  frm.special.value = frm.special.value.replace('30 Days', '30 Days with food');
  context.recordManualPrescriptionText(frm.special);
  context.submitForm('updateAndPrint');
  assert.deepEqual(submissions, ['Test Drug\nTake 1 Tabs PO OD for 30 Days with food\nQty:30 Repeats:0']);
  assert.equal(ajax.requests.length, 1);
});

test('retrying Save and Print after a failed automatic preview never submits the old quantity', () => {
  const {context, submissions, server, ajax} = editAutomaticDuration();
  context.submitForm('updateAndPrint');
  assert.deepEqual(submissions, []);
  ajax.pending[0].deliver();
  context.submitForm('updateAndPrint');
  assert.deepEqual(submissions, []);

  server.failStatus = 0;
  context.submitForm('updateAndPrint');
  assert.equal(new URLSearchParams(ajax.requests.at(-1).options.parameters).get('autoQty'), 'true');
  assert.deepEqual(submissions, ['Test Drug\nTake 1 Tabs PO OD for 30 Days\nQty:30 Repeats:0']);
});

test('a failed preview arriving before Save requires a fresh count or an explicit quantity edit', () => {
  const {frm, context, submissions, ajax} = editAutomaticDuration();
  ajax.pending[0].deliver();
  context.submitForm('update');
  assert.deepEqual(submissions, []);

  frm.quantity.value = '12';
  context.writeScriptDisplay();
  context.customQty('12', 0);
  ajax.pending[1].deliver();
  context.submitForm('update');
  assert.deepEqual(submissions, ['Test Drug\nTake 1 Tabs PO OD for 30 Days\nQty:12 Repeats:0']);
});

test('an unavailable or invalid automatic count stays unconfirmed until a later preview succeeds', () => {
  for (const payload of [{available: false}, {available: true, suggestedMax: 0}]) {
    const {frm, context, submissions, server, ajax} = editAutomaticDuration();
    server.failStatus = 0;
    ajax.pending[0].deliver(payload);
    server.failStatus = 500;
    context.submitForm('update');
    assert.deepEqual(submissions, []);

    frm.cmbDuration.value = '14';
    context.calcQty();
    server.failStatus = 0;
    ajax.pending[1].deliver();
    assert.equal(frm.autoQty.checked, true);
    assert.equal(frm.quantity.value, '14');
    const beforeSave = ajax.requests.length;
    context.submitForm('update');
    assert.equal(ajax.requests.length, beforeSave);
    assert.deepEqual(submissions, ['Test Drug\nTake 1 Tabs PO OD for 14 Days\nQty:14 Repeats:0']);
  }
});

test('only an actual quantity edit can claim the old count while a preview is pending', () => {
  const {frm, context, submissions, ajax} = editAutomaticDuration();
  const start = jsp.indexOf('id="legacyQuantity"');
  const input = jsp.slice(start, jsp.indexOf('<input', start));
  assert.match(input, /data-on-input="rx-write\.quantity-input"/);
  assert.match(js, /'rx-write\.quantity-input': function \(control\) \{\s*customQty\(control\.value, 180\);\s*\}/);
  assert.doesNotMatch(input, /onkeyup=/);
  context.customQty(frm.quantity.value, 0);
  ajax.pending[0].deliver();
  ajax.pending[1].deliver();
  context.submitForm('update');
  assert.equal(ajax.requests.length, 2);
  assert.equal(submissions.length, 1);
});

test('spelled-out and plural strength units resolve identically to abbreviations for seeded and explicit selection', () => {
  const spelledStrengths = [
    'mgs', 'milligram', 'milligrams',
    'mcgs', 'microgram', 'micrograms',
    'gms', 'gram', 'grams',
    'milliequivalent', 'milliequivalents',
    'millimole', 'millimoles',
  ];
  for (const label of spelledStrengths) {
    const seeded = {
      selectedIndex: 0,
      value: label,
      options: [{text: label, value: label}],
      dataset: {strengthUnit: label, administrationUnit: 'Tabs', userSelected: 'false'},
    };
    assert.deepEqual(RxLegacySig.resolveAdministrationUnit(seeded), {ok: true, unit: 'Tabs'},
      `catalog-seeded ${label} should resolve to administrationUnit Tabs`);

    const concentration = {
      selectedIndex: 0,
      value: `${label}/5mL`,
      options: [{text: `${label}/5mL`, value: `${label}/5mL`}],
      dataset: {strengthUnit: `${label}/5mL`, administrationUnit: 'mL', userSelected: 'false'},
    };
    assert.deepEqual(RxLegacySig.resolveAdministrationUnit(concentration), {ok: true, unit: 'mL'},
      `catalog-seeded ${label}/5mL should resolve to administrationUnit mL`);

    seeded.dataset.userSelected = 'true';
    assert.deepEqual(RxLegacySig.resolveAdministrationUnit(seeded), {ok: true, unit: label},
      `explicitly selected ${label} must stay ${label}`);
    const frm = {
      takeMin: {value: '1'}, takeMax: {value: '1'},
      frequencyCode: {selectedIndex: 0, value: 'OD', options: [{value: 'OD', dataset: {dailyMin: '1', dailyMax: '1'}}]},
      duration: {value: '30'}, durationUnit: {value: 'D'},
      unit: seeded,
      unitName: {value: 'tablets'},
      quantity: {value: '', dataset: {dispensingSites: '1', calendarDependent: 'false'}},
      autoQty: {checked: false},
    };
    assert.equal(RxLegacySig.quantitySuggestionUnavailable(frm), true,
      `explicitly selected ${label} must fail closed against dispensing unit tablets`);
  }
});

test('Decision 7: RxLegacySig and WriteScript.jsp accept exact 6-decimal measured quantities, preserve pendingAutoApply across superseding debounce, clear stale notices, and wire aria-describedby', () => {
  assert.equal(RxLegacySig.isValidSuggestedQuantity('0.0625'), true);
  assert.equal(RxLegacySig.isValidSuggestedQuantity('157.5'), true);
  assert.equal(RxLegacySig.isValidSuggestedQuantity(30), true);
  assert.equal(RxLegacySig.isValidSuggestedQuantity('9007199254740991'), true);
  assert.equal(RxLegacySig.isValidSuggestedQuantity('9007199254740991.000001'), false);
  assert.equal(RxLegacySig.isValidSuggestedQuantity('0.1234567'), false);
  assert.equal(RxLegacySig.isValidSuggestedQuantity('0'), false);
  assert.equal(RxLegacySig.isValidSuggestedQuantity(-1), false);
  assert.equal(RxLegacySig.isValidSuggestedQuantity('1e5'), false);

  // Quantity input exposes both quantityError and legacyQuantityNotice in aria-describedby.
  assert.match(jsp, /id="legacyQuantity"\s+aria-describedby="quantityError legacyQuantityNotice"/);

  // seedInitialPreview accepts decimal measured values 0.0625 - 157.5 and serves them from cache.
  const seededFrm = {
    action: '/carlos/rx/writeScript',
    takeMin: { value: '0.0625', dataset: {} },
    takeMax: { value: '15.75', dataset: {} },
    frequencyCode: { selectedIndex: 0, value: 'OD', options: [{ value: 'OD', dataset: { dailyMin: '1', dailyMax: '1' } }] },
    duration: { value: '10' },
    durationUnit: { value: 'D' },
    unit: { selectedIndex: 0, value: 'mL', options: [{ text: 'mL', value: 'mL' }], dataset: { administrationUnit: 'mL' } },
    unitName: { value: 'mL' },
    quantity: { value: '157.5', dataset: { dispensingSites: '1', calendarDependent: 'false', canRedraw: 'true' } },
    sugQtyMin: { value: '0.0625' },
    sugQtyMax: { value: '157.5' },
    autoQty: { checked: true },
  };
  RxLegacySig.seedInitialPreview(seededFrm, [1], [1]);
  assert.equal(RxLegacySig.hasPendingPreview(seededFrm, [1], [1]), false);
  const cachedMax = RxLegacySig.requestQuantityPreview({
    frm: seededFrm, freqMin: [1], freqMax: [1], synchronous: true, useCached: true,
    CarlosAjax: { request() { assert.fail('must use seeded decimal cache without XHR'); } },
  });
  assert.equal(cachedMax, '157.5');

  // 1) Debounced autoUpdateQuantity superseded by a non-auto debounced preview preserves pendingAutoApply.
  const timers = new Map();
  let nextTimerId = 1;
  const fakeSetTimeout = fn => { const id = nextTimerId++; timers.set(id, fn); return id; };
  const fakeClearTimeout = id => { timers.delete(id); };
  const ajax = stubPreviewServer({ async: true });
  const noticeEl = { textContent: 'Stale notice', dataset: {}, attrs: {}, setAttribute(k, v) { this.attrs[k] = v; }, removeAttribute(k) { delete this.attrs[k]; } };
  const frm = {
    action: '/carlos/rx/writeScript',
    takeMin: { value: '7.5', dataset: {} },
    takeMax: { value: '7.5', dataset: {} },
    frequencyCode: { selectedIndex: 0, value: 'BID', options: [{ value: 'BID', dataset: { dailyMin: '2', dailyMax: '2' } }] },
    cmbDuration: { value: 'Other' },
    txtDuration: { value: '10.5', style: {} },
    duration: { value: '10.5' },
    durationUnit: { value: 'D' },
    cmbRepeat: { value: '0' },
    txtRepeat: { value: '0', style: {} },
    repeat: { value: '0' },
    route: { value: 'PO' },
    unit: { selectedIndex: 0, value: 'mL', options: [{ text: 'mL', value: 'mL' }], dataset: { administrationUnit: 'mL' } },
    unitName: { value: 'mL' },
    quantity: { value: '30', dataset: { dispensingSites: '1', calendarDependent: 'false', canRedraw: 'true' } },
    sugQtyMin: { value: '' },
    sugQtyMax: { value: '' },
    autoQty: { checked: true, disabled: false },
    applySuggestedQuantity: { disabled: false },
  };
  let displays = 0;
  const context = {
    frm, msgs: {}, freqMin: [2], freqMax: [2], RxLegacySig, CarlosAjax: ajax,
    oscarLog() {}, setQuantity() {}, writeScriptDisplay() { displays++; },
    document: { getElementById: id => (id === 'legacyQuantityNotice' ? noticeEl : null) },
  };
  context.window = context;
  vm.runInNewContext(functionSource('quantitySuggestionUnavailable', 'function setQuantity('), context);
  vm.runInNewContext(functionSource('clearUnconfirmedQuantitySuggestion', 'function replaceScriptDisplay('), context);
  vm.runInNewContext(functionSource('refreshSuggestedQuantity', 'function customQty('), context);

  context.refreshSuggestedQuantity({ debounceMs: 180, autoUpdateQuantity: true, setTimeout: fakeSetTimeout, clearTimeout: fakeClearTimeout });
  context.refreshSuggestedQuantity({ debounceMs: 180, setTimeout: fakeSetTimeout, clearTimeout: fakeClearTimeout });
  assert.equal(timers.size, 1, 'superseding debounce must cancel earlier timer');
  [...timers.values()][0]();
  assert.equal(ajax.pending.length, 1);
  ajax.pending[0].deliver({
    available: true, suggestedMin: 157.5, suggestedMax: 157.5,
    suggestedMinText: '157.5', suggestedMaxText: '157.5', quantityUnit: 'mL',
    administrationUnit: 'mL', canRedrawFromFields: true, quantityNotice: '',
  });
  assert.equal(frm.quantity.value, '157.5', 'pendingAutoApply must auto-fill 157.5 even after superseding debounce');
  assert.equal(frm.sugQtyMax.value, '157.5');
  assert.equal(noticeEl.textContent, '');
  assert.ok(displays >= 1);

  // 2) Stale notice is cleared when clearUnconfirmedQuantitySuggestion runs with no payload (e.g. invalid dose).
  noticeEl.textContent = 'Stale check quantity notice';
  context.clearUnconfirmedQuantitySuggestion();
  assert.equal(noticeEl.textContent, '');
});

test('percentage concentrations map to administrationUnit or fail closed even when explicitly selected', () => {
  for (const label of ['%', '% w/v']) {
    const withAdmin = {
      selectedIndex: 0,
      value: label,
      options: [{ text: label, value: label }],
      dataset: { strengthUnit: '', administrationUnit: 'gm', userSelected: 'true' },
    };
    assert.deepEqual(RxLegacySig.resolveAdministrationUnit(withAdmin), { ok: true, unit: 'gm' },
      `${label} must resolve to server administrationUnit even when userSelected=true`);

    const withoutAdmin = {
      selectedIndex: 0,
      value: label,
      options: [{ text: label, value: label }],
      dataset: { strengthUnit: '', administrationUnit: '', userSelected: 'true' },
    };
    assert.deepEqual(RxLegacySig.resolveAdministrationUnit(withoutAdmin), { ok: false, unit: '' },
      `${label} must fail closed when administrationUnit is blank`);
  }
});

test('changing units after an automatic tablet count requires a new quantity before Save and Print', () => {
  for (const change of ['supply', 'dose']) {
    const {frm, context, select, submissions} = legacyEditorForRedraw('Test Drug\nTake 1 Tabs PO OD for 7 Days\nQty:7 Repeats:0');
    frm.autoQty.checked = true;
    frm._rxWrittenPrescription = context.writtenPrescription();
    context.calcQty();
    assert.equal(frm.quantity.value, '7');
    assert.equal(RxLegacySig.hasPendingPreview(frm, context.freqMin, context.freqMax), false);

    if (change === 'supply') {
      frm.unitName.value = 'bottle';
      context.refreshSuggestedQuantity({debounceMs: 180});
      context.writeScriptDisplay();
    } else {
      frm.unit = select('mg');
      frm.unit.dataset.userSelected = 'true';
      frm.take.value = frm.takeMin.value = frm.takeMax.value = '10';
      context.calcQty();
    }

    assert.equal(frm.autoQty.checked, false);
    assert.equal(frm.sugQtyMax.value, '');
    context.submitForm('updateAndPrint');
    context.submitForm('updateAndPrint');
    assert.deepEqual(submissions, [], change);
    assert.equal(frm.quantity.focused, true);
    assert.equal(context.CarlosAjax.requests.length, 1);

    frm.quantity.value = '1';
    context.customQty('1', 0);
    context.writeScriptDisplay();
    context.submitForm('updateAndPrint');
    assert.equal(submissions.length, 1);
    assert.match(submissions[0], change === 'supply' ? /Qty:1 bottle / : /Take 10 mg .*\nQty:1 /);
  }
});

test('partial redraw keeps converted tablet amounts and dose units together', () => {
  for (const edit of ['amount', 'unit', 'ambiguous']) {
    const original = 'Test Drug\nTake 5 mg PO OD for 7 Days\nQty:7 Repeats:0';
    const {frm, context, select, submissions} = legacyEditorForRedraw(original);
    const admin = edit === 'ambiguous' ? '' : 'Tabs';
    frm.unit = select('mg');
    frm.unit.dataset = {userSelected: 'false', strengthUnit: 'mg', administrationUnit: admin};
    context.CarlosAjax = stubPreviewServer({frm, administrationUnit: admin});
    frm.autoQty.checked = true;
    frm._rxWrittenPrescription = context.writtenPrescription();
    if (edit === 'unit') {
      frm.unit = select('Tabs');
      frm.unit.dataset = {userSelected: 'true', strengthUnit: 'mg', administrationUnit: admin};
    } else {
      frm.take.value = frm.takeMin.value = frm.takeMax.value = '2';
    }
    context.calcQty();
    context.submitForm('updateAndPrint');
    if (edit === 'ambiguous') {
      assert.equal(frm.special.value, original);
      assert.deepEqual(submissions, []);
    } else {
      const count = edit === 'amount' ? 2 : 1;
      assert.deepEqual(submissions, [`Test Drug\nTake ${count} Tabs PO OD for 7 Days\nQty:${count * 7} Repeats:0`]);
    }
  }
});

test('editing a converted spoon dose prints the mL used by the quantity preview', () => {
  for (const [written, recorded] of [['tsp', '5'], ['teaspoonful', '5'], ['tbsp', '15'], ['tablespoon', '15']]) {
    const quantity = String(Number(recorded) * 7);
    const {frm, context, select, submissions} = legacyEditorForRedraw(
      `Test Drug\nTake 1 ${written} PO OD for 7 Days with food\nQty:${quantity} Repeats:0`);
    frm.unit = select('mL');
    frm.unit.dataset.administrationUnit = 'mL';
    frm.take.value = frm.takeMin.value = frm.takeMax.value = recorded;
    frm.quantity.value = quantity;
    frm.autoQty.checked = true;
    frm._rxWrittenPrescription = context.writtenPrescription();
    context.CarlosAjax = stubPreviewServer({frm, administrationUnit: 'mL', async: true});

    frm.take.value = frm.takeMin.value = frm.takeMax.value = '2';
    context.calcQty();
    context.CarlosAjax.pending[0].deliver();
    context.submitForm('updateAndPrint');
    assert.deepEqual(submissions, ['Test Drug\nTake 2 mL PO OD for 7 Days with food\nQty:14 Repeats:0'], written);
  }
});

test('amount edits preserve equivalent units and require confirmation for unsupported conversions', () => {
  const {select} = legacyEditorForRedraw('');
  for (const [selected, written, admin, expected] of [
    ['mL', 'cc', 'mL', 'cc'], ['Tabs', 'tablets', 'Tabs', 'tablets'], ['µg', 'mcg', '', 'mcg'],
    ['gm', 'grams', 'gm', 'grams'], ['µg', 'mg', 'Tabs', null], ['mg', 'mg', '', null],
    ['mg/5 mL', 'mg', 'mL', 'mL'], ['mg/5 mL', 'tsp', 'mL', 'mL'],
    ['mL', 'tsp', '', null], ['mL', 'tbsp', 'Tabs', null], ['Tabs', 'tsp', 'Tabs', null],
    ['mL', 'drops', 'mL', null], ['mL', 'spoonful', 'mL', null], ['mL', 'tea spoon', 'mL', null],
  ]) {
    const unit = select(selected);
    unit.dataset = {strengthUnit: selected, administrationUnit: admin, userSelected: String(selected === 'µg')};
    assert.equal(RxLegacySig.redrawDoseDetails(unit, ' ' + written + ' PO OD', false),
      expected === null ? null : ' ' + expected + ' PO OD', `${written} to ${selected} (${admin})`);
  }
});

test('a manually changed dose unit needs reconciliation before an amount edit can be printed', () => {
  const original = 'Test Drug\nTake 1 mL PO OD for 7 Days\nQty:7 Repeats:0';
  const {frm, context, select, submissions} = legacyEditorForRedraw(original);
  frm.unit = select('mL');
  frm.unit.dataset.administrationUnit = 'mL';
  frm.quantity.dataset.dispensingSites = '1';
  frm._rxWrittenPrescription = context.writtenPrescription();
  const authored = original.replace('1 mL', '1 tsp');
  frm.special.value = authored;
  context.recordManualPrescriptionText(frm.special);
  // Updating the duration rewrites the line but cannot confirm its manually edited dose unit.
  frm.cmbDuration.value = '8';
  context.calcQty();
  const revised = authored.replace('7 Days', '8 Days');
  assert.equal(frm.special.value, revised);
  frm.take.value = frm.takeMin.value = frm.takeMax.value = '2';
  context.calcQty();
  context.submitForm('updateAndPrint');
  assert.equal(frm.special.value, revised);
  assert.deepEqual(submissions, []);

  frm.special.value = revised.replace('1 tsp', '2 mL');
  context.recordManualPrescriptionText(frm.special);
  context.submitForm('updateAndPrint');
  assert.deepEqual(submissions, [frm.special.value]);
});


