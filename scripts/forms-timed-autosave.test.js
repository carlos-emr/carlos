/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const {createHash} = require('node:crypto');
const webapp = path.join(__dirname, '../src/main/webapp');
const revisionComponent = fs.readFileSync(path.join(webapp, 'share/javascript/forms/form-revision-autosave.js'), 'utf8');

function send(entries) {
  const form = { entries, addEventListener() {} };
  const request = { headers: {}, addEventListener() {}, open(method, url) { this.method = method; this.url = url; },
    setRequestHeader(name, value) { this.headers[name] = value; }, send(body) { this.body = body; } };
  class FormFixture extends FormData {
    constructor(element) {
      super();
      for (const entry of element.entries) this.append(...entry);
    }
  }
  const context = vm.createContext({ document: { getElementById: () => form }, setInterval() {},
    FormData: FormFixture, URLSearchParams, XMLHttpRequest: function () { return request; } });
  vm.runInContext(fs.readFileSync(path.join(__dirname, '../src/main/webapp/share/javascript/forms/forms-timed-autosave.js'), 'utf8'), context);
  vm.runInContext("new FormsTimedAutosave('form', 10000, '/form/formname', () => true, '', '').sendRequest()", context);
  return request;
}

test('large text-only records autosave with ordinary form encoding and preserve duplicate fields and Unicode', () => {
  const entries = Array.from({ length: 1400 }, (_, index) => [`field${index}`, `value${index}`]);
  entries.push(['csrf', 'FAKE+&=token'], ['notes', 'Łódź ≥ 5 kg\n≤ 38°C & <follow-up>'], ['choice', 'a'], ['choice', 'b']);
  const request = send(entries);
  assert.equal(request.method, 'POST');
  assert.equal(request.url, '/form/formname');
  assert.equal(request.headers['Content-Type'], 'application/x-www-form-urlencoded;charset=UTF-8');
  assert.equal(typeof request.body, 'string');
  const decoded = new URLSearchParams(request.body);
  assert.deepEqual([...decoded], [...entries, ['submit', 'autosaveAjax']]);
});

test('forms with a file retain multipart upload behavior and leave the boundary to the browser', async () => {
  const file = new Blob(['FAKE attachment'], { type: 'text/plain' });
  const request = send([['csrf', 'FAKE-token'], ['attachment', file, 'fake.txt']]);
  assert.equal(request.headers['Content-Type'], undefined);
  assert.ok(request.body instanceof FormData);
  assert.equal(request.body.get('attachment').name, 'fake.txt');
  assert.equal(request.body.get('attachment').type, 'text/plain');
  assert.equal(await request.body.get('attachment').text(), 'FAKE attachment');
  assert.equal(request.body.get('submit'), 'autosaveAjax');
});

function autosaveSession({ staleAutosave, visible = true, reopen = false } = {}) {
  const messages = [{ innerText: '', getClientRects: () => visible ? [{}] : [],
    setAttribute(name, value) { this[name] = value; } }];
  const requests = [];
  const listeners = {};
  const form = { dataset: { staleAutosave }, addEventListener(name, callback) { listeners[name] = callback; } };
  class Request {
    constructor() { this.listeners = {}; requests.push(this); }
    addEventListener(name, callback) { this.listeners[name] = callback; }
    open() {}
    setRequestHeader() {}
    send() {}
    getResponseHeader(name) { return reopen && name === 'X-Native-Reopen' ? '1' : null; }
    answer(status, body) { this.status = status; this.responseText = body; this.listeners.load({ target: this }); }
    fail(type) { this.listeners[type]({ target: this }); }
  }
  const history = [];
  const intervals = new Set();
  const context = vm.createContext({
    document: { getElementById: () => form, getElementsByName: () => messages },
    window: { addEventListener() {}, history: { replaceState: (...args) => history.push(args) } },
    setInterval(callback) { intervals.add(callback); return callback; },
    clearInterval(callback) { intervals.delete(callback); },
    FormData: class extends FormData { constructor() { super(); this.append('note', 'FAKE clinical note'); } },
    URLSearchParams, XMLHttpRequest: Request,
  });
  vm.runInContext(fs.readFileSync(path.join(__dirname, '../src/main/webapp/share/javascript/forms/forms-timed-autosave.js'), 'utf8'), context);
  // A plain form uses the upstream timer. A legacy editor with stale-window
  // advice uses the extension, even when it has no revision callback.
  vm.runInContext(revisionComponent, context);
  const saver = vm.runInContext(staleAutosave || reopen
    ? "new RevisionedFormAutosave({formId: 'form', interval: 10000, endpoint: '/form/formname', validate: () => true, invalidMessage: '', status: 'status'})"
    : "new FormsTimedAutosave('form', 10000, '/form/formname', () => true, '', 'status', true)", context);
  const edit = () => listeners.change(new Event('change'));
  const input = () => listeners.input(new Event('input'));
  const warns = () => {
    const closing = new Event('beforeunload', { cancelable: true });
    saver.promptSaveBeforeClose(closing);
    return closing.defaultPrevented;
  };
  const success = JSON.stringify({ success: true, newFormId: 42, newNewUrl: '?formId=42', formAutosaveDate: '10:00 AM' });
  return { saver, requests, messages, history, edit, input, warns, success, intervals };
}

test('stale editor advice pauses only automatic saves and leaves unload protection enabled', () => {
  const staleAutosave = 'Vos modifications ne sont pas enregistrées. Rouvrez le formulaire.';
  const f = autosaveSession({ staleAutosave, reopen: true });
  f.edit();
  f.saver.saveForm();
  assert.equal(f.intervals.size, 1);
  f.requests[0].answer(409, '<html>Server details</html>');
  assert.equal(f.intervals.size, 0);
  assert.equal(f.messages[0].role, 'alert');
  assert.equal(f.messages[0].innerText, staleAutosave);
  assert.equal(f.warns(), true);
  assert.deepEqual(f.history, []);
  f.input();
  assert.equal(f.messages[0].innerText, staleAutosave);
  assert.equal(f.warns(), true);
  assert.equal(f.requests.length, 1);
  assert.equal(f.saver.saving, false);
  f.saver.saveForm();
  assert.equal(f.requests.length, 2);
});

test('unrelated conflicts and pages without visible advice retain normal warnings and retries', () => {
  for (const options of [{ reopen: true }, { staleAutosave: 'Advice' },
    { staleAutosave: 'Advice', reopen: true, visible: false }]) {
    const f = autosaveSession(options);
    f.edit();
    f.saver.saveForm();
    f.requests[0].answer(409, 'Conflict');
    assert.equal(f.warns(), true);
    assert.match(f.messages[0].innerText, /still unsaved/);
    assert.equal(f.intervals.size, 1);
    for (const tick of f.intervals) { tick(); tick(); }
    assert.equal(f.requests.length, 2);
  }
});

test('failed or non-JSON autosaves keep clinical edits unsaved and allow a retry', () => {
  for (const [status, body] of [[502, '<html>Bad gateway</html>'], [200, '<html>Login</html>'],
    [500, '{"success":true}'], [200, '{"success":false}'], [200, 'null'], [200, '{"success":true}']]) {
    const f = autosaveSession();
    f.edit();
    f.saver.saveForm();
    assert.doesNotThrow(() => f.requests[0].answer(status, body));
    assert.equal(f.warns(), true);
    assert.match(f.messages[0].innerText, /still unsaved/);
    assert.deepEqual(f.history, []);
    f.saver.saveForm();
    assert.equal(f.requests.length, 2);
    f.requests[1].answer(200, f.success);
    assert.equal(f.warns(), false);
    assert.equal(f.history.length, 1);
    assert.match(f.messages[0].innerText, /Autosaved at/);
  }
});

test('network errors, cancellation and timeouts preserve the unsaved warning', () => {
  for (const type of ['error', 'abort', 'timeout']) {
    const f = autosaveSession();
    f.edit();
    f.saver.saveForm();
    f.requests[0].fail(type);
    assert.equal(f.warns(), true, type);
    f.saver.saveForm();
    assert.equal(f.requests.length, 2, type);
  }
});

test('slow autosaves serialize snapshots and cannot acknowledge newer clinical edits', () => {
  const f = autosaveSession();
  f.edit();
  f.saver.timerIncrement();
  f.saver.timerIncrement();
  for (let tick = 0; tick < 5; tick++) f.saver.timerIncrement();
  assert.equal(f.requests.length, 1, 'one outstanding save despite multiple timer ticks');
  f.edit();
  f.requests[0].answer(200, f.success);
  assert.equal(f.warns(), true, 'the response saved the old snapshot only');
  assert.match(f.messages[0].innerText, /New changes are still unsaved/);
  f.saver.timerIncrement();
  assert.equal(f.requests.length, 2);
  f.requests[1].answer(200, f.success);
  assert.equal(f.warns(), false);
});

test('mouse paste stays unsaved when a response arrives before the field blurs', () => {
  const f = autosaveSession();
  // Paste/cut/drop emit input immediately; no keydown or change/blur is needed.
  f.input();
  assert.equal(f.warns(), true);
  f.saver.saveForm();
  f.input();
  f.requests[0].answer(200, f.success);
  assert.equal(f.warns(), true, 'the in-flight request did not contain the pasted edit');
  f.saver.saveForm();
  f.requests[1].answer(200, f.success);
  assert.equal(f.warns(), false);
});

/*
 * Print on the Rourke 2017 and 2020 pages. The server makes the PDF from the stored record named by the hidden formId, so
 * these tests run the pages' own script with the autosaver and look at which record each Print asks for.
 */
function rourkePage(edition, { formId = '0', startOfPregnancy = '', confirmSave = true } = {}) {
  const visit = legacyVisit(Number(edition), Number(formId), false, startOfPregnancy);
  const {form, alerts, printed, popups, requests, manual, ctx, saver} = visit;
  const fields = Object.fromEntries(Array.from(form.elements, field => [field.name, field]));
  form.openSaved = false;
  ctx.confirm = () => confirmSave;
  return {
    printed, alerts, popups, requests, manual, fields, banner: visit.status,
    type(name, value) { fields[name].value = value; visit.edit(); },
    pressPrint() { if (ctx.onPrint() !== false) form.submit(); },
    pressSave() { ctx.onSave(); },
    pressSaveAndExit() { ctx.onSaveExit(); },
    hasPendingEdits() { return saver.hasEdits(); },
    autosave() { saver.timerIncrement(); saver.timerIncrement(); },
  };
}

for (const edition of ['2017', '2020']) {
  test(`Rourke ${edition}: Print stores text typed just before it and asks for the record that holds it`, () => {
    const page = rourkePage(edition);
    page.type('p2_pConcern2m', 'FAKE concern typed last');
    page.pressPrint();
    assert.deepEqual(page.printed, [], 'nothing may print before the text is stored');
    assert.equal(page.requests.length, 1);
    assert.equal(page.requests[0].body.get('p2_pConcern2m'), 'FAKE concern typed last');
    page.pressPrint();
    page.requests[0].answer(42);
    assert.equal(page.requests.length, 1, 'a second press while storing must not store twice');
    assert.equal(page.printed.length, 1, 'a second press while storing must not print twice');
    assert.equal(page.printed[0].formId, '42');
    assert.equal(page.printed[0].submit, 'printAllJasperReport');
  });

  test(`Rourke ${edition}: Print after an autosave asks for the autosaved record`, () => {
    const page = rourkePage(edition, { formId: '8' });
    page.type('p2_pConcern2m', 'FAKE autosaved concern');
    page.autosave();
    page.requests[0].answer(9);
    page.pressPrint();
    assert.equal(page.requests.length, 1, 'the autosaved record already holds everything');
    assert.deepEqual(page.printed.map(print => print.formId), ['9']);
  });

  test(`Rourke ${edition}: Print during an autosave waits for it and stores what was typed since`, () => {
    const page = rourkePage(edition, { formId: '8' });
    page.type('p2_pConcern2m', 'FAKE first');
    page.autosave();
    page.type('p2_pConcern2m', 'FAKE first and second');
    page.pressPrint();
    page.requests[0].answer(9);
    assert.deepEqual(page.printed, [], 'record 9 does not hold the second text');
    assert.equal(page.requests.length, 2);
    assert.equal(page.requests[1].body.get('p2_pConcern2m'), 'FAKE first and second');
    page.requests[1].answer(10);
    assert.deepEqual(page.printed.map(print => print.formId), ['10']);
  });

  test(`Rourke ${edition}: Print re-saves edits typed while Print's own save request is in flight`, () => {
    const page = rourkePage(edition, { formId: '8' });
    page.type('p2_pConcern2m', 'FAKE before print');
    page.pressPrint();
    assert.equal(page.requests.length, 1);
    page.type('p2_pConcern2m', 'FAKE edited while saving');
    page.requests[0].answer(9);
    assert.deepEqual(page.printed, [], 'record 9 does not hold edits typed while Print was saving');
    assert.equal(page.requests.length, 2);
    assert.equal(page.requests[1].body.get('p2_pConcern2m'), 'FAKE edited while saving');
    page.requests[1].answer(10);
    assert.deepEqual(page.printed.map(print => print.formId), ['10']);
  });

  for (const save of ['pressSave', 'pressSaveAndExit']) {
    test(`Rourke ${edition}: ${save} during Print cannot submit pending edits a second time`, () => {
      const page = rourkePage(edition, { formId: '8' });
      page.type('p2_pConcern2m', 'FAKE before print');
      page.pressPrint();
      page.type('p2_pConcern2m', 'FAKE edited while saving');
      page[save]();
      assert.deepEqual(page.printed, [], 'Print is already saving these entries');
      assert.equal(page.hasPendingEdits(), true);
      assert.equal(page.banner.innerText, 'rourkePreparingPrintMessage');
      page.requests[0].answer(9);
      assert.equal(page.requests.length, 2);
      assert.equal(page.requests[1].body.get('p2_pConcern2m'), 'FAKE edited while saving');
      assert.equal(page.requests[1].body.get('formId'), '9');
      page.requests[1].answer(10);
      assert.deepEqual(page.printed, [{
        formId: '10', submit: 'printAllJasperReport', target: edition === '2017' ? '_self' : page.popups[0].name,
      }]);
      assert.equal(page.hasPendingEdits(), false);
      page.type('p2_pConcern2m', 'FAKE after print');
      page[save]();
      assert.equal(new URL(page.manual[0].responseURL).searchParams.get('submit'), save === 'pressSave' ? 'save' : 'exit');
    });

    test(`Rourke ${edition}: ${save} can retry after Print fails to store the entries`, () => {
      const page = rourkePage(edition, { formId: '8' });
      page.type('p2_pConcern2m', 'FAKE before print');
      page.pressPrint();
      page[save]();
      page.requests[0].refuse();
      assert.equal(page.hasPendingEdits(), true);
      assert.ok(page.popups.every(popup => popup.closed));
      page[save]();
      assert.deepEqual(page.printed, []);
      assert.equal(page.manual.length, 1);
      assert.equal(page.manual[0].body.get('formId'), '8');
      assert.equal(new URL(page.manual[0].responseURL).searchParams.get('submit'), save === 'pressSave' ? 'save' : 'exit');
    });

    test(`Rourke ${edition}: ${save} leaves the print destination intact and can still be cancelled afterwards`, () => {
      const page = rourkePage(edition, { formId: '8', confirmSave: false });
      page.type('p2_pConcern2m', 'FAKE before print');
      page.pressPrint();
      page[save]();
      assert.deepEqual(page.printed, []);
      page.requests[0].answer(9);
      assert.deepEqual(page.printed, [{
        formId: '9', submit: 'printAllJasperReport', target: edition === '2017' ? '_self' : page.popups[0].name,
      }]);
      page.type('p2_pConcern2m', 'FAKE after print');
      page[save]();
      assert.equal(page.printed.length, 1);
      assert.equal(page.hasPendingEdits(), true);
    });
  }

  test(`Rourke ${edition}: Print rejects an invalid measurement entered while saving and allows a corrected retry`, () => {
    const page = rourkePage(edition, { formId: '8' });
    page.type('p2_pConcern2m', 'FAKE before print');
    page.pressPrint();
    page.type('p1_ht1w', '50 cm');
    page.requests[0].answer(9);
    assert.equal(page.requests.length, 1, 'the invalid measurement must never be sent');
    assert.deepEqual(page.printed, []);
    assert.deepEqual(page.alerts, ['rourkeMeasurementError']);
    assert.ok(page.popups.every(popup => popup.closed));
    assert.match(page.banner.innerText, /Measurements must be numeric/);
    page.type('p1_ht1w', '');
    page.type('p2_pConcern2m', 'FAKE corrected');
    page.pressPrint();
    assert.equal(page.requests[1].body.get('formId'), '9');
    page.requests[1].answer(10);
    assert.deepEqual(page.printed.map(print => print.formId), ['10']);
  });

  test(`Rourke ${edition}: Print of an unchanged record prints it without storing another version`, () => {
    const page = rourkePage(edition, { formId: '8' });
    page.fields['CSRF-TOKEN'].value = 'FAKE-2';
    page.pressPrint();
    assert.equal(page.requests.length, 0, 'printing an older version must not make it the newest one');
    assert.deepEqual(page.printed.map(print => print.formId), ['8']);
    assert.deepEqual(page.alerts, []);
  });

  test(`Rourke ${edition}: Print says so and prints nothing when the entries cannot be stored`, () => {
    const page = rourkePage(edition, { formId: '8' });
    page.type('p2_pConcern2m', 'FAKE concern');
    page.pressPrint();
    assert.deepEqual(page.printed, []);
    page.requests[0].refuse();
    assert.deepEqual(page.printed, []);
    assert.deepEqual(page.alerts, ['rourkePrintNotSavedMessage']);
    assert.ok(page.popups.every(popup => popup.closed), 'no empty print window may stay open');
    page.pressPrint();
    page.requests[1].answer(9);
    assert.deepEqual(page.printed.map(print => print.formId), ['9'], 'a second try can still print');

    const unknown = rourkePage(edition, { formId: '8' });
    unknown.type('p2_pConcern2m', 'FAKE pending write');
    unknown.pressPrint();
    unknown.requests[0].answer(9, '?formId=9', 500);
    unknown.pressPrint();
    unknown.pressSave();
    assert.equal(unknown.requests.length, 1, 'an unconfirmed revision must never be replayed');
    assert.equal(unknown.manual.length, 0);
    assert.deepEqual(unknown.printed, []);
    assert.ok(unknown.popups.every(popup => popup.closed));
    assert.equal(unknown.hasPendingEdits(), true);

    const invalid = rourkePage(edition, { formId: '8' });
    invalid.type('p1_ht1w', '50 cm');
    invalid.pressPrint();
    assert.equal(invalid.requests.length, 0);
    assert.deepEqual(invalid.printed, []);
    assert.deepEqual(invalid.alerts, ['rourkeMeasurementError']);
  });

  test(`Rourke ${edition}: the box of the start of pregnancy holds a whole date`, () => {
    const page = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/form',
      edition === '2017' ? 'formrourke2017p1.jsp' : 'formRourke2020p1.jsp'), 'utf8');
    const [box] = page.match(/<input\b[^>]*name="c_startOfGestation"[^%]*/);
    assert.equal(Number(/maxlength="(\d+)"/.exec(box)[1]), '28/03/2023'.length);
    assert.equal(Number(/ size="(\d+)"/.exec(box)[1]), '28/03/2023'.length);
  });

  // A record of an earlier version may hold a year that the short box had cut off.
  // The server also requires two digits for both month and day in ISO dates.
  for (const date of ['28/03/2', '28/3/23', '31/02/2024', '28/03/0002', 'about March', '31/08/2024', '23/11/2026',
    '2024-1-3', '2024-1-03', '2024-01-3', '2024-02-30', '2024-08-31']) {
    test(`Rourke ${edition}: no save takes the start of pregnancy "${date}" of a child born on 30/08/2024`, () => {
      const page = rourkePage(edition, { formId: '8', startOfPregnancy: date });
      page.pressSave();
      page.pressSaveAndExit();
      assert.deepEqual(page.alerts, ['rourkeStartOfPregnancyError', 'rourkeStartOfPregnancyError']);
      page.type('p2_pConcern2m', 'FAKE concern');
      page.pressPrint();
      assert.equal(page.alerts.length, 3);
      page.autosave();
      assert.match(page.banner.innerText, /rourkeStartOfPregnancyError/);
      assert.deepEqual(page.printed, []);
      assert.equal(page.requests.length, 0);

      page.fields.c_startOfGestation.value = '23/11/2023';
      page.autosave();
      assert.equal(page.requests.length, 1, 'the corrected date is saved');
      assert.equal(page.requests[0].body.get('c_startOfGestation'), '23/11/2023');
    });
  }

  for (const date of ['', '23/11/2023', '3/1/2024', '03/1/2024', '3/01/2024', '30/08/2024', '2024-01-03', '2024-02-29']) {
    test(`Rourke ${edition}: a save takes the start of pregnancy "${date}"`, () => {
      const page = rourkePage(edition, { formId: '8', startOfPregnancy: date });
      page.pressSave();
      assert.deepEqual(page.alerts, []);
      assert.equal(page.manual[0].body.get('c_startOfGestation'), date);
      assert.equal(new URL(page.manual[0].responseURL).searchParams.get('submit'), 'save');
      const timed = rourkePage(edition, { formId: '8', startOfPregnancy: date });
      timed.type('p2_pConcern2m', 'FAKE concern');
      timed.autosave();
      assert.equal(timed.requests.length, 1);
      assert.equal(timed.requests[0].body.get('c_startOfGestation'), date);
    });
  }
}

// Exercise the same editor handlers that dispatch manual saves, print and graphs.
function legacyVisit(year, id, updated = false, startOfPregnancy = '') {
  const web = path.join(__dirname, '../src/main/webapp');
  const jsp = fs.readFileSync(path.join(web, 'WEB-INF/jsp/form', 'formrourke' + year + 'complete.jsp'), 'utf8');
  const revision = fs.readFileSync(path.join(web, 'share/javascript/forms/form-saved-revision.js'), 'utf8');
  const shared = name => fs.readFileSync(path.join(web, 'share/javascript/forms', name + '.js'), 'utf8');
  const section = (start, end) => jsp.slice(jsp.indexOf(start), jsp.indexOf(end, jsp.indexOf(start)));
  const setup = section('function init() {', '\n        }')
    .replace(/<%=.*?props.getProperty\("updated".*?%>/, String(updated)).replaceAll(/<%=.*?%>/g, '') + '\n}';
  const measurementCheck = section('function checkMeasures()', 'function popPage(');
  const actions = (section('function reset()', 'function checkMeasures()') + measurementCheck +
    section('function resetDate(textbox)', 'function setDefaultValues()') + setup +
    section('let validationFailedMessage =', 'let limitRowsTextAreas =')).replaceAll(/<fmt:message [^>]*\/>/g, 'Confirm')
    .replaceAll(/<%=\s*request.getContextPath\(\)\s*%>/g, '/carlos').replaceAll('<%=project_home%>', 'carlos')
    .replace(/<carlos:encode value="\$\{(\w+)}"[^>]*\/>/g, '$1').replace(/\$\{carlos:forJavaScript\((\w+)\)}/g, '$1');
  const handlers = {};
  const requests = [], history = [], manual = [], graphs = [], popups = [], redirects = [], exits = [], refreshes = [];
  const status = {getClientRects: () => [{}], setAttribute(key, value) { this[key] = value; }};
  const note = {name: 'note', type: 'text', value: 'First'};
  const prompts = [], changes = [], alerts = [], printed = [];
  const links = Array.from({length: 8}, () => ({hidden: id <= 0}));
  const spaces = id <= 0 ? links.map(() => ({remove() { this.removed = true; }})) : [];
  const date = {name: 'p1_date1w', type: 'text', value: '07/04/2026',
    dispatchEvent(event) {
      changes.push([event.type, event.bubbles]);
      if (event.bubbles) handlers[event.type](event);
    }};
  const choice = (name, checked) => ({name, type: 'radio', value: 'on', defaultChecked: checked, checked});
  const hint = choice('p2_eyesNotDiscussed', false);
  hint.checked = true;
  const no = choice('p2_eyesNo', false);
  const prior = choice('p1_cribOk', id > 0);
  const fields = ['formId', 'ID'].map(name => ({name, type: 'hidden', value: String(id)}));
  for (const [name, value] of [['form_class', 'Rourke' + year], ['form_link', 'formrourke' + year + 'complete.jsp'],
    ['demographic_no', '555005'], ['appointmentNo', '455'], ['csrf', 'fake+&='], ['flag', 'a'], ['flag', 'b']]) {
    fields.push({name, type: 'hidden', value});
  }
  fields.push(note, hint, no, prior, date);
  fields.push({name: 'c_birthDate', type: 'text', value: updated ? '08/01/2020' : '30/08/2024'},
    {name: 'c_startOfGestation', type: 'text', value: startOfPregnancy},
    {name: 'p2_pConcern2m', type: 'textarea', value: ''},
    {name: 'CSRF-TOKEN', type: 'hidden', value: 'FAKE-1'});
  // Exercise the production save validator. A pending height without a visit date must
  // block an append, while an acknowledged graph request reads only the saved revision.
  for (const [, name] of measurementCheck.matchAll(/"(p[1-4]_(?:ht|wt|hc|bmi)\w+)"/g)) {
    const measurement = {name, type: 'text', value: ''};
    fields.push(measurement);
    fields[name] = measurement;
  }
  fields.namedItem = name => fields.find(field => field.name === name);
  class Snapshot extends FormData {
    constructor() {
      super();
      for (const f of fields) {
        if (!f.disabled && (f.type !== 'radio' || f.checked)) this.append(f.name, f.value);
      }
      handlers.formdata({formData: this});
    }
  }
  const location = {origin: 'https://example.invalid', assign: url => redirects.push(url)};
  const form = {elements: fields, action: '/original',
    openSaved: true,
    submit() {
      printed.push({formId: fields.namedItem('formId').value, target: this.target,
        submit: new URL(this.action, location.origin).searchParams.get('submit')});
    },
    querySelectorAll(selector) {
      if (selector === '[data-graph-placeholder]') return spaces.filter(space => !space.removed);
      assert.equal(selector, '[data-saved-graph][hidden]');
      return links.filter(link => link.hidden);
    },
    dataset: {savedReport: 'Only saved entries. Continue?', pendingSave: 'Wait here', failedSave: 'Please retry', staleAutosave: 'Stale autosave', staleSave: 'Stale save',
      newerEdits: 'Newer edits', reloadChart: 'Reload the chart', unconfirmedSave: 'Not confirmed', savedForm: 'Saved'},
    addEventListener(name, fn) {
      const earlier = handlers[name];
      handlers[name] = event => { earlier?.(event); fn(event); };
    },
    dispatchEvent(event) { return event.type === 'submit' && event.cancelable && !this.cancel; },
    setAttribute(key, value) { this[key] = value; }, removeAttribute(key) { delete this[key]; }};
  class Request {
    constructor() { this.listeners = {}; this.headers = {}; }
    addEventListener(key, fn) { this.listeners[key] = fn; }
    open(method, url) {
      this.method = method;
      this.url = url;
      this.responseURL = new URL(url, location.origin).href;
    }
    setRequestHeader(key, value) { this.headers[key] = value; }
    send(body) {
      this.body = new URLSearchParams(body);
      (this.headers['X-Native-Manual'] === '1' ? manual : requests).push(this);
    }
    getResponseHeader(key) {
      if (key === 'Content-Type') return this.mime;
      if (key === 'X-Native-Reopen' && this.reopen) return '1';
      return null;
    }
    answer(newFormId, newNewUrl = '?formId=' + newFormId, statusCode = 200, formAutosaveDate = '10:00 AM') {
      this.status = statusCode;
      this.reopen = statusCode === 409;
      this.responseText = JSON.stringify({success: true, newFormId, newNewUrl, formAutosaveDate});
      this.listeners.load({target: this});
    }
    refuse() { this.answer(0, "", 422); }
    respond(receipt, status = 200, mime = 'application/json; charset=UTF-8') {
      this.status = status;
      this.mime = mime;
      this.responseText = JSON.stringify(receipt);
      this.onload();
    }
  }
  const progress = {};
  const browserHistory = {replaceState: (...args) => history.push(args)};
  const intervals = new Set();
  const ctx = vm.createContext({
    document: {forms: {0: form, frmP1: form}, baseURI: 'https://example.invalid/carlos/form/',
      getElementById: key => ({frmP1: form, rourkeSaveStatus: progress, p1_date1w: date})[key] ?? fields.namedItem(key), getElementsByName: () => [status]},
    location, history: browserHistory, Event, SubmitEvent: Event,
    alert: message => alerts.push(message), setDefaultValues() {}, calcAge() {}, adjustSizes() {},
    window: {location, confirm: message => { prompts.push(message); return form.openSaved; }, addEventListener(name, callback) { handlers[name] = callback; },
      completeEncounterForm: (source, ...args) => { exits.push([source === ctx.window, ...args]); },
      refreshEncounterForms: (source, patient) => { refreshes.push([source === ctx.window, patient]); },
      open(_url, name) {
        const popup = {name, closed: false, document: {body: {}}, close() { this.closed = true; }};
        popups.push(popup);
        return popup;
      }, history: browserHistory},
    confirm: () => true, popPage: url => graphs.push(new URL(url)),
    setInterval(callback) { intervals.add(callback); return callback; },
    clearInterval(callback) { intervals.delete(callback); },
    FormData: Snapshot, URL, URLSearchParams, XMLHttpRequest: Request,
  });
  const saver = vm.runInContext([revision, shared('completed-age'), shared('forms-timed-autosave'), revisionComponent, shared('form-choice-history'), actions, 'formsTimedAutosaver'].join('\n'), ctx);
  ctx.init();
  const warns = () => {
    const event = new Event('beforeunload', {cancelable: true});
    saver.promptSaveBeforeClose(event);
    return event.defaultPrevented;
  };
  const graph = () => ctx.onGraph('/form?formId=' + id + '&__cfgfile=a&__cfgfile=b', 'growth');
  return {form, prior, no, hint, note, printed, alerts, handlers, saver, requests, history, manual, graphs, popups, status, ctx, intervals,
    redirects, exits, refreshes, graph, links, spaces, date, changes, prompts, warns, snapshot: () => new Snapshot(), edit: () => handlers.input(), submit: () => saver.saveForm()};
}

const settle = () => new Promise(resolve => setImmediate(resolve));
function saved(year, formId) {
  const redirect = '/carlos/form/forwardname?form_link=formrourke' + year + 'complete.jsp&demographic_no=555005&formId=' + formId + '&saved=true';
  return {action: 'save', patient: 555005, formId, redirect};
}

function assertReload(visit, year, id, appointment) {
  assert.equal(visit.history.length, 1);
  const [state, , address] = visit.history[0];
  assert.deepEqual({...state}, {formId: id});
  const url = new URL(address, 'https://example.invalid/carlos/form/forwardname?form_link=old&formId=1');
  assert.equal(url.origin + url.pathname, 'https://example.invalid/carlos/form/forwardname');
  const fields = {form_link: 'formrourke' + year + 'complete.jsp', demographic_no: '555005', formId: String(id)};
  if (appointment && appointment !== '0') fields.appointmentNo = appointment;
  assert.deepEqual(Object.fromEntries(url.searchParams), fields);
  assert.equal(url.searchParams.size, Object.keys(fields).length);
  assert.equal(url.hash, '');
}

test('manual Save and Save and Exit reload the confirmed visit when a newer measurement remains', async () => {
  for (const year of [2017, 2020]) {
    for (const [exit, appointment] of [[false, '455'], [true, ''], [false, '0'], [true, '0']]) {
      const f = legacyVisit(year, exit ? 12 : 0);
      assert.equal(f.intervals.size, 1);
      f.form.elements.namedItem('appointmentNo').value = appointment;
      const height = f.form.elements.namedItem('p1_ht1w');
      height.value = '52';
      if (exit) f.ctx.onSaveExit();
      else f.ctx.onSave();
      height.value = '53';
      assert.deepEqual(f.refreshes, []);
      f.manual[0].respond(exit ? {action: 'exit', patient: 555005, formId: 18} : saved(year, 18));
      await settle();
      assert.deepEqual(f.refreshes, [[true, '555005']]);
      assert.equal(f.status.innerText, 'Newer edits');
      assert.equal(f.manual[0].body.get(height.name), '52');
      assert.equal(height.value, '53');
      assert.deepEqual([...f.exits, ...f.redirects], []);
      assert.equal(f.warns(), true);
      assert.equal(f.intervals.size, 0, 'Review newer edits before another manual Save');
      assertReload(f, year, 18, appointment);
    }
  }
});

test('a chart refresh failure keeps the confirmed visit and warns without losing the later edit', async () => {
  for (const year of [2017, 2020]) {
    for (const action of ['save', 'exit']) {
      for (const unavailable of [undefined, () => { throw new Error('Chart unavailable'); }]) {
        const f = legacyVisit(year, 12);
        f.ctx.window.refreshEncounterForms = unavailable;
        f.note.value = 'Submitted';
        const pending = f.saver.submitManual(action);
        f.note.value = 'Later edit';
        f.manual[0].respond(action === 'save' ? saved(year, 18) : {action, patient: 555005, formId: 18});
        await pending;

        assert.equal(f.status.role, 'alert');
        assert.equal(f.status.innerText, 'Newer edits Reload the chart');
        assert.equal(f.form.inert, false);
        assert.equal(f.warns(), true);
        assert.equal(f.intervals.size, 0);
        assert.deepEqual([...f.redirects, ...f.exits, ...f.requests], []);
        assertReload(f, year, 18, '455');
        assert.equal(f.manual[0].body.get('note'), 'Submitted');
        assert.equal(f.note.value, 'Later edit');

        f.ctx.onSave();
        assert.equal(f.manual[1].body.get('formId'), '18');
        assert.equal(f.manual[1].body.get('note'), 'Later edit');
        f.manual[1].respond(saved(year, 19));
        await settle();
        assert.equal(f.redirects.length, 1);
      }
    }
  }
});

function attachChart(visit, loadDiv) {
  const popup = visit.ctx.window;
  popup.refreshEncounterForms = require('../src/main/webapp/form/form-completion').refreshEncounterForms;
  popup.opener = {
    ctx: '/carlos', demographicNo: 555005,
    location: new URL('https://example.invalid/carlos/encounter/?demographicNo=555005'),
    document: {querySelectorAll: () => [], getElementById: () => ({})},
    loadDiv,
  };
}

test('both visit editors keep the receipt and later edits when the real panel loader fails', async () => {
  for (const year of [2017, 2020]) {
    for (const action of ['save', 'exit']) {
      for (const mode of ['throw', 'delayed failure', 'success']) {
        const f = legacyVisit(year, 12);
        const callbacks = [];
        attachChart(f, (panel, url, limit, complete) => {
          callbacks.push(complete);
          if (mode === 'throw') throw new Error('Dispatch failed');
          return false;
        });
        f.note.value = 'Submitted';
        const pending = f.saver.submitManual(action);
        f.note.value = 'Later edit';
        f.manual[0].respond(action === 'save' ? saved(year, 18) : {action, patient: 555005, formId: 18});
        await pending;
        assert.equal(callbacks.length, 2);
        const warning = 'Newer edits Reload the chart';
        assert.equal(f.status.innerText, mode === 'throw' ? warning : 'Newer edits');
        for (const done of callbacks) done(mode === 'success');
        assert.equal(f.status.innerText, mode === 'success' ? 'Newer edits' : warning);
        assert.equal(f.status.role, 'alert');
        assertReload(f, year, 18, '455');
        assert.equal(f.manual.length, 1);
        assert.equal(f.manual[0].body.get('note'), 'Submitted');
        assert.equal(f.note.value, 'Later edit');
        assert.equal(f.warns(), true);
        assert.equal(f.form.inert, false);
        assert.equal(f.intervals.size, 0);
        assert.deepEqual([...f.redirects, ...f.exits, ...f.requests], []);
      }
    }
  }
});

test('an older chart response cannot replace advice from a later manual save attempt', async () => {
  for (const outcome of ['saved', 'draft', 'cancelled', 'unconfirmed']) {
    const f = legacyVisit(2017, 12);
    const callbacks = [];
    attachChart(f, (panel, url, limit, complete) => callbacks.push(complete));
    const first = f.saver.submitManual('save');
    f.note.value = 'Later edit';
    f.manual[0].respond(saved(2017, 18));
    await first;
    assert.equal(f.status.innerText, 'Newer edits');
    assert.equal(callbacks.length, 2);
    f.form.cancel = outcome === 'cancelled';
    const pending = f.saver.submitManual('save');
    if (outcome === 'draft') f.note.value = 'Latest edit';
    if (!f.form.cancel) f.manual[1].respond(outcome === 'unconfirmed' ? {} : saved(2017, 19));
    await pending;
    const message = f.status.innerText;
    callbacks[0](false);
    assert.equal(f.status.innerText, message);
    assert.equal(f.snapshot().get('formId'), ['saved', 'draft'].includes(outcome) ? '19' : '18');
    assert.equal(f.manual.length, f.form.cancel ? 1 : 2);
  }
});

test('an unavailable chart and hidden notice produce one alert with all saved draft advice', async () => {
  const f = legacyVisit(2017, 12);
  const alerts = [];
  f.status.getClientRects = () => [];
  f.ctx.window.alert = text => alerts.push(text);
  delete f.ctx.window.refreshEncounterForms;
  f.ctx.history.replaceState = () => { throw new Error('Browser refused'); };
  f.ctx.onSaveExit();
  f.note.value = 'Later edit';
  f.manual[0].respond({action: 'exit', patient: 555005, formId: 18});
  await settle();
  assert.equal(alerts.length, 1);
  assert.match(alerts[0], /^Newer edits.*Reload could open an older revision.*Reload the chart$/);
  assert.equal(f.snapshot().get('formId'), '18');
  assert.equal(f.note.value, 'Later edit');
  assert.equal(f.warns(), true);
});

test('a timed save on a redisplayed visit keeps the forward route and the confirmed revision', () => {
  for (const year of [2017, 2020]) {
    for (const appointment of ['', '0', '455']) {
      const f = legacyVisit(year, 12);
      f.form.elements.namedItem('appointmentNo').value = appointment;
      f.edit();
      f.submit();
      const context = appointment ? '&appointmentNo=' + appointment : '';
      f.requests[0].answer(13, '?formname=Rourke' + year + '&demographic_no=555005' + context + '&formId=13');
      assert.equal(f.warns(), false);
      assert.equal(f.intervals.size, 1, 'An acknowledged timed save keeps the timer active');
      assertReload(f, year, 13, appointment);
    }
  }
});

test('history failures warn after confirmation and do not lose or resubmit newer edits', async () => {
  for (const manual of [true, false]) {
    const f = legacyVisit(2017, 0);
    f.ctx.history.replaceState = () => { throw new Error('Browser refused'); };
    f.edit();
    if (manual) f.ctx.onSave();
    else f.submit();
    f.note.value = 'Later change';
    if (manual) f.manual[0].respond(saved(2017, 18));
    else f.requests[0].answer(18);
    await settle();
    assert.equal(f.snapshot().get('formId'), '18');
    assert.equal(f.note.value, 'Later change');
    assert.equal(f.warns(), true);
    assert.match(f.status.innerText, /Reload could open an older revision/);
    assert.equal(f.requests.length + f.manual.length, 1);
  }
});

test('Save carries only a valid submitted appointment into the confirmed visit', async () => {
  for (const year of [2017, 2020]) {
    for (const [value, suffix] of [['455', '&appointmentNo=455'], ['', ''], ['0', ''], ['7&formId=2', ''], ['1000000000', '']]) {
      const f = legacyVisit(year, 0);
      const appointment = f.form.elements.namedItem('appointmentNo');
      appointment.value = value;
      f.ctx.onSave();
      appointment.value = '678';
      const receipt = saved(year, 13);
      f.manual[0].respond(receipt);
      await settle();
      assert.deepEqual(f.redirects, [receipt.redirect + suffix]);
      assert.deepEqual(f.refreshes, [], 'The normal completion page refreshes the chart');
      assert.equal(f.warns(), false);
      assert.deepEqual(f.history, []);
    }
  }
});

for (const year of [2017, 2020]) {
  test('Rourke ' + year + ' advances only the sent choices, keeping newer edits through print, graph and manual Save', async () => {
    const f = legacyVisit(year, 12);
    f.edit();
    f.submit();
    assert.equal(f.requests[0].body.has(f.hint.name), false);
    // Selecting an already checked display hint fires a click without a change event.
    f.handlers.click({target: f.hint});
    f.note.value = 'Newer edits';
    f.prior.checked = false;
    f.ctx.onSave();
    f.ctx.onSaveExit();
    assert.equal(f.ctx.onPrint(), false);
    f.graph();
    assert.equal(f.status.innerText, 'Wait here');
    assert.equal(f.status.role, 'alert');
    assert.equal(f.form.action, '/original');
    assert.deepEqual([f.manual.length, f.graphs.length, f.popups.length], [0, 0, year === 2017 ? 0 : 1]);
    f.requests[0].answer(13, '?formname=Rourke' + year + '&demographic_no=555005&formId=13');
    assert.equal(f.saver.changed, true);
    assert.equal(f.ctx.onPrint(), false, 'a second press waits for the pending edits too');
    assert.deepEqual(f.printed, []);
    const print = f.snapshot();
    assert.equal(print.get('formId'), '13');
    assert.equal(print.get('ID'), '13');
    assert.equal(print.get('note'), 'Newer edits');
    assert.equal(print.has(f.hint.name), true);
    assert.equal(print.get('__clearedChoices'), f.prior.name);
    f.submit();
    assert.equal(f.requests.length, 2);
    assert.equal(f.requests[1].body.get('__clearedChoices'), f.prior.name);
    assert.equal(f.requests[1].body.get('note'), 'Newer edits');
    f.requests[1].answer(14);
    assert.equal(f.saver.changed, false);
    assert.equal(f.printed.length, 1);
    assert.equal(f.printed[0].formId, '14');
    assert.match(f.form.action, /submit=printAllJasperReport/);
    f.graph();
    assert.deepEqual(f.graphs[0].searchParams.getAll('formId'), ['14']);
    assert.deepEqual(f.graphs[0].searchParams.getAll('__cfgfile'), ['a', 'b']);
    f.hint.checked = false;
    f.no.checked = true;
    f.note.value = 'Notes\nŁódź & <text>';
    f.edit();
    f.ctx.onSave();
    f.ctx.onSaveExit();
    f.submit();
    assert.equal(f.manual.length, 1);
    assert.equal(f.requests.length, 2);
    assert.equal(f.manual[0].body.get('formId'), '14');
    assert.equal(f.manual[0].body.get('__clearedChoices'), f.hint.name);
    assert.equal(f.manual[0].body.get(f.no.name), 'on');
    assert.equal(f.form.target, '');
    assert.match(f.form.action, /submit=save$/);
    assert.equal(f.form.inert, true);
    assert.equal(f.manual[0].method, 'POST');
    assert.equal(f.manual[0].url, '/carlos/form/formname?submit=save');
    assert.equal(f.manual[0].headers['Content-Type'], 'application/x-www-form-urlencoded;charset=UTF-8');
    assert.equal(f.manual[0].body.has('submit'), false);
    assert.equal(f.manual[0].body.get('csrf'), 'fake+&=');
    assert.equal(f.manual[0].body.get('appointmentNo'), '455');
    assert.equal(f.manual[0].body.get('note'), 'Notes\r\nŁódź & <text>');
    assert.deepEqual(f.manual[0].body.getAll('flag'), ['a', 'b']);
    assert.equal(f.ctx.onPrint(), false);
    f.graph();
    assert.deepEqual([f.graphs.length, f.popups.length], [1, year === 2017 ? 0 : 1]);
    const result = saved(year, 15);
    f.manual[0].respond(result);
    await settle();
    assert.deepEqual(f.redirects, [result.redirect + '&appointmentNo=455']);
    assert.deepEqual(f.exits, []);
    assert.equal(f.snapshot().get('formId'), '15');
    assert.equal(f.form.inert, false);
    assert.equal(f.saver.changed, false);
    assert.equal(f.saver.saving, false);
  });

  test('Rourke ' + year + ' carries first-visit defaults forward and can clear or replace the last timed choice', async () => {
    const f = legacyVisit(year, 0);
    f.edit();
    f.submit();
    assert.equal(f.requests[0].body.get(f.hint.name), 'on');
    f.hint.checked = false;
    f.no.checked = true;
    f.edit();
    f.requests[0].answer(18);
    f.submit();
    assert.equal(f.requests[1].body.get('formId'), '18');
    assert.equal(f.requests[1].body.get('__clearedChoices'), f.hint.name);
    assert.equal(f.requests[1].body.get(f.no.name), 'on');
    f.no.checked = false;
    f.hint.checked = true;
    f.handlers.click({target: f.hint});
    f.edit();
    f.requests[1].answer(19);
    assert.equal(f.saver.changed, true);
    f.ctx.onSaveExit();
    assert.match(f.form.action, /submit=exit$/);
    assert.equal(f.manual[0].body.get('formId'), '19');
    assert.equal(f.manual[0].body.get('__clearedChoices'), f.no.name);
    assert.equal(f.manual[0].body.get(f.hint.name), 'on');
    assert.equal(f.manual[0].url, '/carlos/form/formname?submit=exit');
    f.manual[0].respond({action: 'exit', patient: 555005, formId: 20});
    await settle();
    assert.deepEqual(f.exits, [[true, '555005', '']]);
    assert.deepEqual(f.refreshes, [], 'The normal exit refreshes the chart');
    assert.deepEqual(f.redirects, []);
    assert.equal(f.saver.changed, false);
  });

  test('Rourke ' + year + ' retains a visit date cleared during save and confirms opening a saved report or graph', () => {
    const f = legacyVisit(year, 0);
    assert.ok(f.links.every(link => link.hidden));
    const height = f.form.elements.p1_ht1w;
    height.value = '51';
    f.edit();
    f.submit();
    assert.equal(f.requests[0].body.get('p1_ht1w'), '51');
    assert.equal(f.requests[0].body.get('p1_date1w'), '07/04/2026');
    if (year === 2020) f.ctx.resetDateUsingID('p1_date1w');
    else f.ctx.resetDate(f.date);
    assert.deepEqual(f.changes, [['change', true]]);
    assert.equal(f.date.value, '');
    f.requests[0].answer(18);
    assert.equal(f.saver.changed, true);
    assert.equal(f.warns(), true);
    assert.ok(f.links.every(link => !link.hidden));
    assert.ok(f.spaces.every(space => space.removed));
    assert.equal(f.ctx.checkMeasures(), false);
    f.submit();
    assert.equal(f.requests.length, 1);
    f.form.openSaved = false;
    assert.equal(f.ctx.onPrint(), false);
    f.graph();
    assert.deepEqual(f.prompts, [f.form.dataset.savedReport, f.form.dataset.savedReport]);
    assert.equal(f.form.action, '/original');
    assert.deepEqual([...f.popups, ...f.graphs], []);
    f.form.openSaved = true;
    assert.equal(f.ctx.onPrint(), true);
    f.graph();
    assert.equal(f.graphs[0].searchParams.get('formId'), '18');
    assert.equal(f.prompts.length, 4);
    assert.equal(f.warns(), true);
    assert.equal(height.value, '51');
    assert.equal(f.date.value, '');
    height.value = '';
    f.edit();
    f.submit();
    assert.equal(f.requests[1].body.get('p1_date1w'), '');
    f.requests[1].answer(19);
    f.handlers.keydown(new Event('keydown'));
    assert.equal(f.warns(), false);
    assert.equal(f.ctx.onPrint(), true);
    f.graph();
    assert.equal(f.graphs[1].searchParams.get('formId'), '19');
    assert.equal(f.prompts.length, 4);
  });

  test('Rourke ' + year + ' detects silent clinical changes during and after timed saves', () => {
    const f = legacyVisit(year, 12);
    f.edit();
    f.submit();
    f.date.value = '';
    f.prior.checked = false;
    f.requests[0].answer(13);
    assert.equal(f.saver.changed, true);
    assert.equal(f.warns(), true);
    f.submit();
    assert.equal(f.requests[1].body.get('__clearedChoices'), f.prior.name);
    assert.equal(f.requests[1].body.get('p1_date1w'), '');
    f.form.elements.namedItem('csrf').value = 'renewed';
    f.requests[1].answer(14);
    assert.equal(f.warns(), false);
    f.note.value = 'Silent entry';
    f.saver.timerIncrement();
    f.saver.timerIncrement();
    assert.equal(f.requests[2].body.get('note'), 'Silent entry');
    assert.equal(f.requests[2].body.get('formId'), '14');
    f.requests[2].answer(15);
    assert.equal(f.warns(), false);
    f.date.value = '08/04/2026';
    assert.equal(f.warns(), true);
  });
}

test('only confirmed saves expose new visit graphs, including when a manual exit retains recent edits', async () => {
  const refused = legacyVisit(2017, 0);
  refused.edit();
  refused.submit();
  refused.requests[0].answer(13, '?formId=14');
  assert.ok(refused.links.every(link => link.hidden));
  assert.ok(refused.spaces.every(space => !space.removed));
  const f = legacyVisit(2020, 0);
  f.ctx.onSaveExit();
  f.note.value = 'Recent entry';
  f.manual[0].respond({action: 'exit', patient: 555005, formId: 18});
  await settle();
  assert.ok(f.links.every(link => !link.hidden));
  assert.ok(f.spaces.every(space => space.removed));
  assert.deepEqual(f.exits, []);
  f.graph();
  assert.equal(f.prompts.length, 1);
  assert.equal(f.graphs[0].searchParams.get('formId'), '18');
  assert.equal(f.warns(), true);
});

test('the date shortcuts synchronize Flatpickr and send one bubbling change per clear', () => {
  for (const year of [2017, 2020]) {
    const f = legacyVisit(year, 12);
    let closed = 0;
    f.date._flatpickr = {
      setDate(value, fire) {
        assert.equal(value, null);
        assert.equal(fire, true);
        f.date.value = '';
        f.date.dispatchEvent(new Event('change', {bubbles: true}));
      },
      close() { closed++; },
    };
    if (year === 2020) {
      f.ctx.resetDateUsingID('p1_date1w');
      f.ctx.resetDateUsingID('p1_date1w');
    } else f.ctx.resetDate(f.date);
    assert.equal(closed, 1);
    assert.deepEqual(f.changes, [['change', true]]);
    assert.equal(f.warns(), true);
  }
});

function assertRetained(f, message) {
  const data = f.snapshot();
  assert.equal(data.get('formId'), '12');
  assert.equal(data.get('ID'), '12');
  assert.equal(data.get('note'), 'Keep this');
  assert.equal(data.get('__clearedChoices'), f.prior.name);
  assert.equal(f.saver.changed, true);
  assert.equal(f.saver.saving, false);
  assert.equal(f.form['aria-busy'], undefined);
  assert.equal(f.status.innerText, message);
  assert.equal(f.status.role, 'alert');
  const count = f.manual.length + f.requests.length;
  f.ctx.onSave();
  f.ctx.onSaveExit();
  f.submit();
  assert.equal(f.manual.length + f.requests.length, count);
  assert.equal(f.ctx.onPrint(), true);
  f.graph();
  assert.equal(f.graphs[0].searchParams.get('formId'), '12');
  assert.deepEqual([...f.history, ...f.redirects, ...f.exits, ...f.refreshes], []);
}

function dirtyVisit(year = 2020) {
  const f = legacyVisit(year, 12);
  f.prior.checked = false;
  f.note.value = 'Keep this';
  f.edit();
  return f;
}

test('invalid or stale timed acknowledgements leave both the revision and the pending clear intact', () => {
  for (const args of [[13, '?formId=12'], [13, '?formId=13&formId=13'], [13, '?other=13'], [2147483648],
    [11], [12], [13, '?formId=13', 200, '  '], [0], [13.5], ['13'], [13, 'https://example.invalid/?formId=13'], [13, '?formId=13', 409],
    [13, '?formId=13&demographic_no=555006'], [13, '?formId=13&formname=Rourke2017']]) {
    const f = dirtyVisit();
    f.submit();
    f.requests[0].answer(...args);
    assertRetained(f, args[2] === 409 ? 'Stale autosave' : 'Not confirmed');
  }
});

test('manual cancellation before POST restores unsaved edits and permits a retry', () => {
  const f = dirtyVisit();
  f.form.cancel = true;
  f.ctx.onSave();
  assert.equal(f.saver.changed, true);
  assert.equal(f.saver.saving, false);
  assert.equal(f.status.innerText, 'Please retry');
  assert.equal(f.intervals.size, 0, 'Cancellation must not resubmit on idle');
  assert.equal(f.manual.length, 0);
  f.form.cancel = false;
  f.ctx.onSave();
  assert.equal(f.manual[0].body.get('note'), 'Keep this');
});

test('conflict and uncertain manual responses leave the form open with no further writes', async () => {
  const ok = saved(2020, 13);
  const invalid = [
    req => req.respond(saved(2020, 11)), req => req.respond({...ok, formId: 12}), req => req.respond({...ok, formId: '13'}),
    req => req.respond({...ok, patient: 555006}), req => req.respond({...ok, action: 'exit'}),
    req => req.respond({...ok, redirect: ok.redirect + '&formId=13'}),
    req => req.respond({...ok, redirect: '//other.invalid' + ok.redirect}),
    req => req.respond({...ok, redirect: ok.redirect.replace('2020', '2017')}),
    req => req.respond({...ok, redirect: ok.redirect.replace('formId=13', 'formId=14')}),
    req => req.respond(ok, 200, 'text/html'), req => req.respond(ok, 500), req => req.respond(null, 409),
    req => { req.responseURL += '/login'; req.respond(ok); },
    req => req.ontimeout(), req => req.onerror(), req => req.onabort(),
  ];
  for (const reply of invalid) {
    const f = dirtyVisit();
    f.ctx.onSave();
    assert.equal(f.form['aria-busy'], 'true');
    reply(f.manual[0]);
    await settle();
    assert.equal(f.form.inert, false);
    assertRetained(f, 'Not confirmed');
  }
  for (const method of ['onSave', 'onSaveExit']) {
    const f = dirtyVisit();
    f.ctx[method]();
    f.manual[0].reopen = true;
    f.manual[0].respond(null, 409);
    await settle();
    assertRetained(f, 'Stale save');
  }
});

test('a measurement changed during a confirmed manual save stays editable on the acknowledged revision', async () => {
  const f = dirtyVisit();
  f.ctx.onSaveExit();
  f.note.value = 'Later import';
  f.prior.checked = true;
  f.manual[0].respond({action: 'exit', patient: 555005, formId: 13});
  await settle();
  assert.equal(f.saver.changed, true);
  assert.equal(f.status.innerText, 'Newer edits');
  assert.deepEqual([...f.exits, ...f.redirects], []);
  f.ctx.onSave();
  const data = f.manual[1].body;
  assert.equal(data.get('formId'), '13');
  assert.equal(data.get('ID'), '13');
  assert.equal(data.get('note'), 'Later import');
  assert.equal(data.get(f.prior.name), 'on');
  assert.equal(data.get('__clearedChoices'), '');
  f.manual[1].respond(saved(2020, 14));
  await settle();
  assert.deepEqual(f.redirects, [saved(2020, 14).redirect + '&appointmentNo=455']);
});

test('both legacy editors load the pinned revision component after the shared timer and before use', () => {
  const assets = [
    ['form/form-completion.js', '?v=3'],
    ['share/javascript/forms/form-saved-revision.js', '?v=2'],
    ['share/javascript/forms/forms-timed-autosave.js', '?v=7'],
    ['share/javascript/forms/form-revision-autosave.js', '?v=9'],
    ['share/javascript/forms/form-choice-history.js', '?v=3'],
  ];
  for (const year of [2017, 2020]) {
    const source = fs.readFileSync(path.join(webapp, 'WEB-INF/jsp/form/formrourke' + year + 'complete.jsp'), 'utf8');
    const tags = Array.from(source.matchAll(/<script\b[^>]*\bsrc="[^"]+"[^>]*>/g));
    let previous = -1;
    for (const [name, version] of assets) {
      const matching = tags.filter(([tag]) => tag.includes('/' + name));
      assert.equal(matching.length, 1, name);
      const entry = matching[0];
      assert.ok(entry.index > previous && entry.index < source.indexOf('new RevisionedFormAutosave('), name);
      previous = entry.index;
      const hash = createHash('sha384').update(fs.readFileSync(path.join(webapp, name))).digest('base64');
      assert.ok(entry[0].includes('/' + name + version + '"'), name);
      assert.ok(entry[0].includes('integrity="sha384-' + hash + '"'), name);
      assert.doesNotMatch(entry[0], /\basync\b/);
      assert.equal(/\bdefer\b/.test(entry[0]), name === 'form/form-completion.js', name);
    }
    assert.doesNotMatch(source, /new FormsTimedAutosave\(/);
  }
});

test('keyboard navigation stays clean and acknowledged timers use the shared formId history key', () => {
  for (const year of [2017, 2020]) {
    const f = legacyVisit(year, 12);
    f.handlers.keydown(new Event('keydown'));
    f.saver.timerIncrement();
    f.saver.timerIncrement();
    assert.equal(f.requests.length, 0);
    assert.equal(f.warns(), false);
    f.note.value = 'Changed';
    f.handlers.input(new Event('input'));
    f.saver.timerIncrement();
    assert.equal(f.requests.length, 1);
    f.handlers.keydown(new Event('keydown'));
    f.requests[0].answer(13);
    assert.equal(f.warns(), false);
    assert.deepEqual({...f.history[0][0]}, {formId: 13});
    assert.equal(f.saver.lastSavedTime, '10:00 AM');
    assert.equal(f.saver.lastsavedDateString, f.saver.lastSavedTime);
  }
});

test('both revision-aware editors keep unconfirmed timed writes for review without retrying', () => {
  for (const year of [2017, 2020]) {
    for (const event of ['error', 'abort', 'timeout']) {
      const f = dirtyVisit(year);
      f.submit();
      f.requests[0].listeners[event]();
      f.saver.timerIncrement();
      f.saver.timerIncrement();
      assert.equal(f.requests.length, 1);
      assert.equal(f.warns(), true);
      assertRetained(f, 'Not confirmed');
    }
  }
});

test('an unavailable storage response preserves the draft and shows the localized CARLOS notice', async () => {
  for (const year of [2017, 2020]) {
    for (const manual of [true, false]) {
      const f = dirtyVisit(year);
      const advice = 'Les tables du formulaire sont indisponibles.';
      f.ctx.DOMParser = class {
        parseFromString(body, type) {
          assert.equal(type, 'text/html');
          assert.equal(body, 'FAKE unavailable storage page');
          return {querySelector(selector) {
            assert.match(selector, /#native-form-storage/);
            return {textContent: advice};
          }};
        }
      };
      if (manual) f.ctx.onSave();
      else f.submit();
      const request = manual ? f.manual[0] : f.requests[0];
      request.status = 503;
      request.mime = 'text/html; charset=UTF-8';
      request.responseText = 'FAKE unavailable storage page';
      if (manual) request.onload();
      else request.listeners.load();
      await settle();
      assert.equal(f.warns(), true);
      assertRetained(f, advice);
    }
  }
});

test('Rourke resumes one idle timer only after editing a cancelled or retained manual save', async () => {
  for (const year of [2017, 2020]) {
    for (const cancelled of [true, false]) {
      const f = dirtyVisit(year);
      const [previousTick] = f.intervals;
      previousTick();
      f.form.cancel = cancelled;
      f.ctx.onSave();
      if (!cancelled) {
        f.note.value = 'Later entry';
        f.manual[0].respond(saved(year, 13));
      }
      await settle();
      assert.equal(f.warns(), true);
      f.handlers.keydown(new Event('keydown'));
      f.handlers.change(new Event('change'));
      previousTick();
      assert.equal(f.intervals.size, 0);
      assert.equal(f.requests.length, 0);

      f.note.value = 'Reviewed entry';
      f.handlers.input(new Event('input'));
      f.handlers.change(new Event('change'));
      assert.equal(f.intervals.size, 1);
      const [tick] = f.intervals;
      tick();
      assert.equal(f.requests.length, 0);
      tick();
      assert.equal(f.requests.length, 1);
      assert.equal(f.requests[0].body.get('note'), 'Reviewed entry');
      assert.equal(f.requests[0].body.get('formId'), cancelled ? '12' : '13');
      f.requests[0].answer(14);
      assert.equal(f.warns(), false);
    }
  }
});

test('editing after a failed manual retry cannot resume an unconfirmed write', async () => {
  const f = dirtyVisit();
  f.form.cancel = true;
  f.ctx.onSave();
  f.form.cancel = false;
  f.ctx.onSave();
  f.manual[0].ontimeout();
  await settle();
  f.note.value = 'Still needs review';
  f.edit();
  assert.equal(f.intervals.size, 0);
  assert.equal(f.requests.length, 0);
  assert.equal(f.status.innerText, 'Not confirmed');
  assert.equal(f.warns(), true);
});

for (const year of [2017, 2020]) {
  test('Rourke ' + year + ' confirms saved report when only chart demographics changed', async () => {
    const f = legacyVisit(year, 12, true);
    f.form.openSaved = false;
    const printed = f.ctx.onPrint();
    f.graph();
    assert.deepEqual(f.prompts, [f.form.dataset.savedReport, f.form.dataset.savedReport]);
    assert.equal(printed, false);
    assert.deepEqual([...f.popups, ...f.graphs], []);
    assert.equal(f.saver.hasEdits(), false);
    f.ctx.onSave();
    f.manual[0].respond(saved(year, 18));
    await settle();
    assert.equal(f.saver.reportBlocked(), false);
    assert.equal(f.prompts.length, 2);
  });
}
