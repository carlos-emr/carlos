/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {parseFragment} = require('parse5');
const {completeEncounterForm, encounterTarget, refreshEncounterForms} = require('../src/main/webapp/form/form-completion');

function fixture({globalId = '123', query = '?demographicNo=123', hidden = ['123'], legacy = false} = {}) {
  const actions = [];
  const editor = {value: 'Existing draft', scrollHeight: 90, scrollTop: 0,
    dispatchEvent(event) { actions.push(['event', event.type, event.bubbles, this.value]); }};
  const otherEditor = {value: 'Other editor'};
  const opener = {
    demographicNo: globalId, location: new URL(`https://fixture.invalid/carlos/casemgmt/CaseManagementView${query}`),
    ctx: '/carlos', Colour: {forms: '#123abc', measurements: '#def456'}, Event,
    document: {
      querySelectorAll() { return hidden.map(value => ({value})); },
      querySelector(selector) {
        if (selector === 'textarea[name="caseNote_note"]') return legacy ? null : editor;
        if (selector === 'form[name="encForm"] textarea[name="enTextarea"]') return legacy ? editor : otherEditor;
        throw new Error(`Unexpected selector ${selector}`);
      },
      getElementById(id) { return ['forms', 'measurements'].includes(id) ? {} : null; },
    },
    loadDiv(panel, url, limit) { actions.push(['refresh', panel, url, limit]); },
  };
  const recovery = {hidden: true};
  const reference = {value: ''};
  const popup = {
    opener,
    document: {getElementById(id) {
      if (id === 'encounterFormRecovery') return recovery;
      return id === 'encounterFormReference' ? reference : null;
    }},
    close() { actions.push(['close']); },
  };
  return {popup, opener, editor, otherEditor, actions, reference, recovery};
}

test('completion appends literal text to the modern editor and dispatches dirty events before refresh and close', () => {
  const f = fixture();
  const payload = '\n</textarea><script>throw new Error("no execution")</script>\n"\' & <b>literal</b>\u2028\u2029';
  // nosemgrep: javascript.lang.security.audit.unknown-value-with-script-tag.unknown-value-with-script-tag -- isolated Node fixture; the script payload must remain literal textarea.value text, with no DOM execution.
  completeEncounterForm(f.popup, '123', payload);
  // nosemgrep: javascript.lang.security.audit.unknown-value-with-script-tag.unknown-value-with-script-tag -- assertion on a plain mock object, not an HTML/script output sink.
  assert.equal(f.editor.value, `Existing draft\n${payload}`);
  assert.equal(f.otherEditor.value, 'Other editor');
  assert.deepEqual(f.actions.slice(0, 2), ['input', 'change'].map(type => ['event', type, true, f.editor.value]));
  assert.equal(f.editor.scrollTop, 90);
  assert.deepEqual(f.actions.slice(2, 4).map(action => action[1]), ['forms', 'measurements']);
  for (const [, panel, address, limit] of f.actions.slice(2, 4)) {
    const url = new URL(address);
    assert.equal(url.origin, 'https://fixture.invalid');
    assert.equal(url.searchParams.get('demographicNo'), '123');
    assert.equal(url.searchParams.get('cmd'), panel);
    assert.equal(url.searchParams.get('hC'), f.opener.Colour[panel]);
    // Same page size as the chart's popup-close reloads, so the panel is not left expanded.
    assert.equal(url.searchParams.get('numToDisplay'), '6');
    assert.equal(limit, 0);
  }
  assert.deepEqual(f.actions.at(-1), ['close']);
});

test('the legacy editor receives literal text when the URL identifies the patient without modern globals', () => {
  const f = fixture({globalId: undefined, query: '?demographic_no=123', hidden: [], legacy: true});
  delete f.opener.demographicNo;
  delete f.opener.loadDiv;
  completeEncounterForm(f.popup, '123', '<literal>');
  assert.equal(f.editor.value, 'Existing draft\n<literal>');
  assert.deepEqual(f.actions.map(action => action[0]), ['event', 'event', 'close']);
});

for (const [name, options] of [
  ['foreign patient', {globalId: '456', query: '?demographicNo=456', hidden: ['456']}],
  ['stale global after navigation', {query: '?demographicNo=456'}],
  ['stale hidden field', {hidden: ['456']}],
  ['conflicting hidden fields', {hidden: ['123', '456']}],
  ['conflicting URL aliases', {query: '?demographicNo=123&demographic_no=456'}],
  ['conflicting repeated URL IDs', {query: '?demographicNo=123&demographicNo=456'}],
  ['malformed URL identity', {query: '?demographicNo=bad'}],
  ['empty URL identity', {query: '?demographicNo='}],
  ['invalid global identity', {globalId: null}],
]) {
  test(`completion leaves the draft and panels untouched for ${name}`, () => {
    const f = fixture(options);
    completeEncounterForm(f.popup, '123', 'Do not append');
    assert.equal(f.editor.value, 'Existing draft');
    assert.deepEqual(f.actions, []);
    assert.equal(f.recovery.hidden, false);
  });
}

test('an opener without any explicit identity cannot receive completion text', () => {
  const f = fixture({query: '', hidden: []});
  delete f.opener.demographicNo;
  completeEncounterForm(f.popup, '123', 'Do not append');
  assert.equal(f.editor.value, 'Existing draft');
  assert.deepEqual(f.actions, []);
  assert.equal(f.recovery.hidden, false);
  assert.equal(f.reference.value, 'Do not append');
});

test('matching canonical IDs are accepted across aliases, numeric globals and leading zeroes', () => {
  const f = fixture({globalId: 123, query: '?demographicNo=00123&demographic_no=123&demographicNo=123', hidden: ['123']});
  f.opener.demographic_no = '00123';
  completeEncounterForm(f.popup, '00123', 'Saved');
  assert.equal(f.editor.value, 'Existing draft\nSaved');
});

test('invalid completion patient IDs never mutate a chart', () => {
  for (const id of [null, undefined, '', '0', '-1', '1.5', '123x', ' 123', '2147483648', {}, true]) {
    const f = fixture();
    completeEncounterForm(f.popup, id, 'Do not append');
    assert.equal(f.editor.value, 'Existing draft');
    assert.deepEqual(f.actions, []);
    assert.equal(f.recovery.hidden, false);
  }
});

test('missing, closed and cross-origin openers preserve the reference without writing a draft', () => {
  for (const state of ['missing', 'closed', 'inaccessible']) {
    const f = fixture();
    if (state === 'missing') f.popup.opener = null;
    if (state === 'closed') f.opener.closed = true;
    if (state === 'inaccessible') Object.defineProperty(f.opener, 'location', {get() { throw new Error('SecurityError'); }});
    assert.doesNotThrow(() => completeEncounterForm(f.popup, '123', 'Do not append'));
    assert.equal(f.editor.value, 'Existing draft');
    assert.deepEqual(f.actions, []);
    assert.equal(f.recovery.hidden, false);
  }
});

test('missing, readonly and busy editors preserve the saved reference for manual insertion', () => {
  for (const state of ['missing', 'readOnly', 'disabled']) {
    const f = fixture();
    if (state === 'missing') f.opener.document.querySelector = () => null;
    else f.editor[state] = true;
    completeEncounterForm(f.popup, '123', 'Saved');
    assert.equal(f.editor.value, 'Existing draft');
    assert.equal(f.reference.value, 'Saved');
    assert.equal(f.recovery.hidden, false);
    assert.deepEqual(f.actions.map(action => action[0]), ['refresh', 'refresh']);
  }
});

test('absent, failed and cross-origin refresh hooks do not prevent safe completion and closing', () => {
  for (const state of ['absent', 'throws', 'foreign']) {
    const f = fixture();
    if (state === 'absent') delete f.opener.loadDiv;
    if (state === 'throws') f.opener.loadDiv = () => { throw new Error('Panel unavailable'); };
    if (state === 'foreign') f.opener.ctx = 'https://other.invalid/carlos';
    assert.doesNotThrow(() => completeEncounterForm(f.popup, '123', 'Saved'));
    assert.equal(f.editor.value, 'Existing draft\nSaved');
    assert.deepEqual(f.actions.map(action => action[0]), ['event', 'event', 'close']);
  }
});

test('empty or absent completion text does not insert a spurious newline', () => {
  for (const text of ['', null, undefined]) {
    const f = fixture();
    completeEncounterForm(f.popup, '123', text);
    assert.equal(f.editor.value, 'Existing draft');
    assert.deepEqual(f.actions.map(action => action[0]), ['refresh', 'refresh', 'close']);
  }
});

test('the completion JSP encodes each request attribute once in JavaScript context', () => {
  const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/form/formSaveAndExit.jsp'), 'utf8');
  for (const name of ['demographicNo', 'diagnosisVT']) {
    assert.equal(jsp.split(`\u0024{carlos:forJavaScript(requestScope.${name})}`).length - 1, 1);
  }
  function inlineScripts(node) {
    if (node.tagName === 'script') {
      return node.attrs.some(attr => attr.name === 'src') ? [] : [node.childNodes.map(child => child.value).join('')];
    }
    return (node.childNodes || []).flatMap(inlineScripts);
  }
  const scripts = inlineScripts(parseFragment(jsp));
  assert.equal(scripts.length, 1, 'expected one inline completion script');
  const script = scripts[0]
    .replace('${carlos:forJavaScript(requestScope.demographicNo)}', '123')
    .replace('${carlos:forJavaScript(requestScope.diagnosisVT)}', 'Saved');
  for (const change of ['none', 'navigation', 'editor', 'note']) {
    const f = fixture();
    const events = new EventTarget();
    const note = {value: '77'};
    const query = f.opener.document.querySelectorAll;
    f.opener.document.querySelectorAll = selector => selector.includes('noteId') ? [note] : query(selector);
    require('node:vm').runInNewContext(script, {window: f.popup, document: events, completeEncounterForm, encounterTarget});
    assert.deepEqual(f.actions, [], 'completion must await DOMContentLoaded');
    if (change === 'navigation') f.opener.document = {...f.opener.document};
    if (change === 'editor') f.opener.document.querySelector = () => f.otherEditor;
    if (change === 'note') note.value = '78';
    events.dispatchEvent(new Event('DOMContentLoaded'));
    assert.equal(f.otherEditor.value, 'Other editor');
    if (change === 'none') {
      assert.equal(f.editor.value, 'Existing draft\nSaved');
      assert.deepEqual(f.actions.at(-1), ['close']);
    } else {
      assert.equal(f.editor.value, 'Existing draft');
      assert.equal(f.recovery.hidden, false);
      assert.equal(f.reference.value, 'Saved');
      assert.deepEqual(f.actions, []);
    }
  }
  assert.match(jsp, /\/form\/form-completion\.js/);
  assert.doesNotMatch(jsp, /write2Parent|self\.open\.window|onunload|request\.getAttribute\("diagnosisVT"\)/);
});

test('the form popup waits for appended scripts before updating and closing once', () => {
  const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/form/formSaveAndExit.jsp'), 'utf8');
  const openTag = '<script>';
  const closeTag = '</script>';
  const start = jsp.indexOf(openTag);
  const end = jsp.indexOf(closeTag, start + openTag.length);
  assert.ok(start >= 0 && end > start, 'expected inline script block in formSaveAndExit.jsp');
  const script = jsp.slice(start + openTag.length, end)
    .replace('${carlos:forJavaScript(requestScope.demographicNo)}', '123')
    .replace('${carlos:forJavaScript(requestScope.diagnosisVT)}', 'See Vascular Tracker Template');
  const f = fixture();
  const events = new EventTarget();
  require('node:vm').runInNewContext(script, {window: f.popup, document: events, completeEncounterForm, encounterTarget});
  assert.deepEqual(f.actions, []);
  events.dispatchEvent(new Event('DOMContentLoaded'));
  events.dispatchEvent(new Event('DOMContentLoaded'));
  assert.equal(f.editor.value, 'Existing draft\nSee Vascular Tracker Template');
  assert.deepEqual(f.actions.map(action => action[0]), ['event', 'event', 'refresh', 'refresh', 'close']);
});

test('Save and Exit refreshes only the owning patient Forms list and never reloads another chart', () => {
  for (const patient of ['123', '456']) {
    const f = fixture({globalId: undefined, query: `?demographic_no=${patient}`, hidden: []});
    f.opener.location = new URL(`https://fixture.invalid/clinic/encounter/ViewFormlist?demographic_no=${patient}`);
    let reloaded = false;
    f.opener.location.reload = () => { reloaded = true; };
    completeEncounterForm(f.popup, '123', '');
    assert.equal(reloaded, patient === '123');
    assert.equal(f.editor.value, 'Existing draft');
    assert.deepEqual(f.actions, [['close']]);
  }
});

test('ordinary Save refreshes the owning chart without closing the form or changing its draft', () => {
  for (const patient of ['123', '456']) {
    const f = fixture();
    assert.equal(refreshEncounterForms(f.popup, patient), patient === '123' ? true : undefined);
    assert.equal(f.editor.value, 'Existing draft');
    assert.deepEqual(f.actions.map(action => action[0]), patient === '123' ? ['refresh', 'refresh'] : []);
  }
});

test('a failed chart dispatch still tries the other panel and reports only the immediate failure', () => {
  for (const first of ['throw', 'callback', 'both']) {
    const f = fixture();
    const panels = [];
    let later;
    let warnings = 0;
    f.opener.loadDiv = (panel, url, limit, complete) => {
      panels.push(panel);
      if (panel === 'forms') {
        if (first !== 'throw') complete(false);
        if (first !== 'callback') throw new Error('Panel unavailable');
      } else {
        later = complete;
      }
      return false;
    };
    assert.equal(refreshEncounterForms(f.popup, '123', () => warnings++), false);
    assert.deepEqual(panels, ['forms', 'measurements']);
    later(false);
    assert.equal(warnings, 0);
    assert.equal(f.editor.value, 'Existing draft');
    assert.deepEqual(f.actions, []);
  }
});

test('a later chart error is reported once even if both requests fail', () => {
  for (const results of [[true, true], [true, false], [false, true], [false, false]]) {
    const f = fixture();
    const callbacks = [];
    let warnings = 0;
    f.opener.loadDiv = (panel, url, limit, complete) => {
      callbacks.push(complete);
      return false; // Normal CARLOS dispatch.
    };
    assert.equal(refreshEncounterForms(f.popup, '123', () => warnings++), true);
    assert.equal(warnings, 0);
    assert.equal(callbacks.length, 2);
    callbacks[1](results[1]);
    callbacks[0](results[0]);
    assert.equal(warnings, results.includes(false) ? 1 : 0);
    assert.deepEqual(f.actions, []);
  }
});

test('only a matching chart can fail refresh, including a refused Forms list reload', () => {
  for (const condition of ['missing', 'closed', 'inaccessible', 'navigated', 'missing loader', 'bad origin', 'reload']) {
    const f = fixture();
    if (condition === 'missing') f.popup.opener = null;
    if (condition === 'closed') f.opener.closed = true;
    if (condition === 'inaccessible') Object.defineProperty(f.opener, 'document', {get() { throw new Error('Denied'); }});
    if (condition === 'navigated') f.opener.location.search = '?demographicNo=456';
    if (condition === 'missing loader') delete f.opener.loadDiv;
    if (condition === 'bad origin') f.opener.ctx = 'https://elsewhere.invalid';
    if (condition === 'reload') {
      f.opener.location.pathname = '/clinic/encounter/ViewFormlist';
      f.opener.location.reload = () => { throw new Error('Reload denied'); };
    }
    const matching = ['missing loader', 'bad origin', 'reload'].includes(condition);
    assert.equal(refreshEncounterForms(f.popup, '123'), matching ? false : undefined, condition);
    assert.deepEqual(f.actions, []);
  }
});

test('the legacy chart refresh uses encounterConfig and rejects conflicting configured patients', () => {
  for (const patient of ['123', '456']) {
    const f = fixture({globalId: undefined, query: '', hidden: []});
    delete f.opener.ctx;
    f.opener.encounterConfig = {ctx: '/clinic', demographicNo: patient};
    refreshEncounterForms(f.popup, '123');
    assert.deepEqual(f.actions.map(action => action[0]), patient === '123' ? ['refresh', 'refresh'] : []);
    if (patient === '123') assert.match(f.actions[0][2], /\/clinic\/encounter\/displayForms/);
  }
});

test('the generic Save and Exit page supplies either legacy or BC-AR patient parameter to the shared completion helper', () => {
  const page = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/encounter/close.jsp'), 'utf8');
  assert.match(page, /defer src="[^"]+\/form\/form-completion\.js\?v=3"/);
  assert.match(page, /defer src="[^"]+\/js\/completeEncounterPopup\.js\?v=2"/);
  assert.match(page, /data-demographic-no="\$\{carlos:forHtmlAttribute\(/);
  const f = fixture();
  const listeners = {};
  const addEventListener = (event, fn) => { listeners[event] = fn; };
  const button = {dataset: {demographicNo: '123'}, addEventListener};
  Object.assign(f.popup, {completeEncounterForm, addEventListener});
  const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/completeEncounterPopup.js'), 'utf8');
  require('node:vm').runInNewContext(script, {
    document: {getElementById: id => id === 'closeEncounterPopup' ? button : null}, window: f.popup,
  });
  assert.deepEqual(f.actions, [], 'wait for linked scripts before closing');
  listeners.load();
  assert.deepEqual(f.actions.map(action => action[0]), ['refresh', 'refresh', 'close']);
  listeners.click();
  assert.deepEqual(f.actions.at(-1), ['close']);
  assert.match(page, /not empty param\.demographic_no \? param\.demographic_no : param\.demographicNo/);
  assert.doesNotMatch(page, /window\.opener\.location\.reload\(/);
});

/**
 * The eChart's production hold and paste (newCaseManagementView.js.jsp) installed on the opener,
 * so completion is checked against what the chart itself does while Sign & Save checks the
 * sign-in: the note's controls are disabled and insertions are held for review.
 */
function withChartPaste(f) {
  const vm = require('node:vm');
  const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/newCaseManagementView.js.jsp'), 'utf8');
  const start = source.indexOf('    var noteSignPreflightPending');
  const end = source.indexOf('    function writeToEncounterNote(', start);
  assert.ok(start > 0 && end > start, 'the production hold and paste are present');
  f.editor.id = 'caseNote_note7';
  const chart = {
    caseNote: 'caseNote_note7', adjustCaseNote() {}, setCaretPosition() {}, console,
    document: {getElementById: id => (id === 'caseNote_note7' ? f.editor : null)},
  };
  vm.createContext(chart);
  vm.runInContext(source.slice(start, end), chart);
  f.opener.pasteToEncounterNote = (...args) => chart.pasteToEncounterNote(...args);
  return chart;
}

test('a form completed while Sign & Save checks the sign-in is held, then added to the note for review', () => {
  const f = fixture();
  const chart = withChartPaste(f);
  // As beginNoteSwitchSave leaves it during the check.
  require('node:vm').runInContext('noteSignPreflightPending = true;', chart);
  f.editor.disabled = true;
  completeEncounterForm(f.popup, '123', 'FAKE completed form text');
  assert.equal(f.editor.value, 'Existing draft', 'nothing reaches the note during the check');
  assert.equal(f.recovery.hidden, false);
  assert.equal(f.reference.value, 'FAKE completed form text');
  assert.deepEqual(f.actions.map(action => action[0]), ['refresh', 'refresh'], 'the saved reference remains available until insertion');
  f.editor.disabled = false;
  assert.equal(chart.releaseHeldNoteInsertions(), 1, 'the completion text was held, not dropped');
  assert.equal(f.editor.value, 'Existing draft\nFAKE completed form text');
  assert.deepEqual(f.actions.slice(2).map(action => action[0]), ['event', 'event', 'close']);
});

test('a form completed outside the check goes through the chart paste and marks the note changed', () => {
  const f = fixture();
  withChartPaste(f);
  completeEncounterForm(f.popup, '123', 'FAKE completed form text');
  assert.equal(f.editor.value, 'Existing draft\nFAKE completed form text');
  assert.deepEqual(f.actions.slice(0, 2), ['input', 'change'].map(type => ['event', type, true, f.editor.value]));
  assert.deepEqual(f.actions.at(-1), ['close']);
});

test('a read-only note receives nothing even when the chart paste is available', () => {
  const f = fixture();
  withChartPaste(f);
  f.editor.readOnly = true;
  completeEncounterForm(f.popup, '123', 'FAKE completed form text');
  assert.equal(f.editor.value, 'Existing draft');
});

test('ordinary AJAX save keeps its serialized editor intact and leaves the saved form reference available', () => {
  const f = fixture();
  withChartPaste(f);
  f.editor.disabled = true;
  completeEncounterForm(f.popup, '123', 'Reference to saved form');
  assert.equal(f.editor.value, 'Existing draft');
  assert.equal(f.reference.value, 'Reference to saved form');
  assert.equal(f.recovery.hidden, false);
  assert.deepEqual(f.actions.map(action => action[0]), ['refresh', 'refresh']);
});
