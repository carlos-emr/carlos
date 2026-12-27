/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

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

function autosaveSession() {
  const messages = [{ innerText: '' }];
  const requests = [];
  const listeners = {};
  const form = { addEventListener(name, callback) { listeners[name] = callback; } };
  class Request {
    constructor() { this.listeners = {}; requests.push(this); }
    addEventListener(name, callback) { this.listeners[name] = callback; }
    open() {}
    setRequestHeader() {}
    send() {}
    answer(status, body) { this.status = status; this.responseText = body; this.listeners.load({ target: this }); }
    fail(type) { this.listeners[type]({ target: this }); }
  }
  const history = [];
  const context = vm.createContext({
    document: { getElementById: () => form, getElementsByName: () => messages },
    window: { addEventListener() {}, history: { replaceState: (...args) => history.push(args) } },
    setInterval() {}, FormData: class extends FormData { constructor() { super(); this.append('note', 'FAKE clinical note'); } },
    URLSearchParams, XMLHttpRequest: Request,
  });
  vm.runInContext(fs.readFileSync(path.join(__dirname, '../src/main/webapp/share/javascript/forms/forms-timed-autosave.js'), 'utf8'), context);
  const saver = vm.runInContext("new FormsTimedAutosave('form', 10000, '/form/formname', () => true, '', 'status', true)", context);
  const edit = () => listeners.change(new Event('change'));
  const input = () => listeners.input(new Event('input'));
  const warns = () => {
    const closing = new Event('beforeunload', { cancelable: true });
    saver.promptSaveBeforeClose(closing);
    return closing.defaultPrevented;
  };
  const success = JSON.stringify({ success: true, newFormId: 42, newNewUrl: '?formId=42', formAutosaveDate: '10:00 AM' });
  return { saver, requests, messages, history, edit, input, warns, success };
}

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
  const jsp = fs.readFileSync(path.join(__dirname, `../src/main/webapp/WEB-INF/jsp/form/formrourke${edition}complete.jsp`), 'utf8');
  // A translated message reads as the name of its variable here.
  const script = (from, to) => {
    const start = jsp.indexOf(from);
    assert.ok(start >= 0 && jsp.indexOf(to, start) > start, `formrourke${edition}complete.jsp: ${from}`);
    return jsp.slice(start, jsp.indexOf(to, start)).replace(/<%=.*?%>/g, '/carlos')
      .replace(/<fmt:message key=['"]([^'"]+)['"]\s*\/>/g, '$1')
      .replace(/<carlos:encode value="\$\{(\w+)}"[^>]*\/>/g, '$1').replace(/\$\{carlos:forJavaScript\((\w+)\)}/g, '$1');
  };
  const listeners = {};
  const fields = { formId: { value: formId }, p2_pConcern2m: { value: '' }, p1_ht1w: { value: '' }, 'CSRF-TOKEN': { value: 'FAKE-1' },
    c_birthDate: { value: '30/08/2024' }, c_startOfGestation: { value: startOfPregnancy } };
  const banner = {};
  const printed = [];
  const alerts = [];
  const popups = [];
  const requests = [];
  const form = {
    elements: new Proxy(fields, { get: (all, name) => all[name] || { value: '' } }), action: '', target: '',
    addEventListener(name, callback) { listeners[name] = callback; }, setAttribute() {},
    submit() { printed.push({ formId: fields.formId.value, target: this.target, submit: new URLSearchParams(this.action.split('?')[1]).get('submit') }); },
  };
  class PageFormData extends FormData {
    constructor() { super(); for (const [name, field] of Object.entries(fields)) this.append(name, field.value); }
  }
  class Request {
    constructor() { this.listeners = {}; requests.push(this); }
    addEventListener(name, callback) { this.listeners[name] = callback; }
    open() {}
    setRequestHeader() {}
    send(body) { this.sent = new URLSearchParams(body); }
    answer(newFormId) {
      this.status = 200;
      this.responseText = JSON.stringify({ success: true, newFormId, newNewUrl: `?formId=${newFormId}`, formAutosaveDate: '10:00 AM' });
      this.listeners.load();
    }
    refuse() { this.status = 500; this.responseText = '<html>Error</html>'; this.listeners.load(); }
  }
  const context = vm.createContext({
    document: { forms: Object.assign([form], { frmP1: form }), getElementById: id => (id === 'frmP1' ? form : fields[id] || { value: '', textContent: '' }),
      getElementsByName: () => [banner], getElementsByClassName: () => [] },
    window: { addEventListener() {}, history: { replaceState() {} },
      open(_url, name) { const popup = { name, closed: false, document: { body: {} }, close() { this.closed = true; } }; popups.push(popup); return popup; } },
    alert: message => alerts.push(message), confirm: () => confirmSave, setInterval() {}, Date, FormData: PageFormData, URLSearchParams, XMLHttpRequest: Request,
  });
  const dialog = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/form/demographicMeasurementModal.jsp'), 'utf8');
  for (const [name] of (dialog + jsp).matchAll(/share\/javascript\/forms\/[\w-]+\.js/g)) {
    vm.runInContext(fs.readFileSync(path.join(__dirname, '../src/main/webapp', name), 'utf8'), context);
  }
  vm.runInContext(script('function showNotes()', '</script>'), context);
  vm.runInContext(script('let validationFailedMessage', 'let limitRowsTextAreas'), context);
  // The page marks unanswered items as "not discussed" by itself while it loads; that is not an edit.
  Object.assign(context, { calcAge() {}, calcDefaultCurUnit() {}, adjustSizes() {},
    setDefaultValues() { fields.p1_carSeatNotDiscussed = { value: 'on' }; } });
  context.init();
  return {
    printed, alerts, popups, requests, fields, banner,
    type(name, value) { fields[name].value = value; listeners.input(); },
    // The Print buttons are submit buttons whose onclick is "return onPrint();": the browser submits unless it answers false.
    pressPrint() { if (context.onPrint() !== false) form.submit(); },
    pressSave() { if (context.onSave() !== false) form.submit(); },
    pressSaveAndExit() { if (context.onSaveExit() !== false) form.submit(); },
    hasPendingEdits() { return vm.runInContext('formsTimedAutosaver.changed', context); },
    autosave() { vm.runInContext('formsTimedAutosaver.timerIncrement(); formsTimedAutosaver.timerIncrement()', context); },
  };
}

for (const edition of ['2017', '2020']) {
  test(`Rourke ${edition}: Print stores text typed just before it and asks for the record that holds it`, () => {
    const page = rourkePage(edition);
    page.type('p2_pConcern2m', 'FAKE concern typed last');
    page.pressPrint();
    assert.deepEqual(page.printed, [], 'nothing may print before the text is stored');
    assert.equal(page.requests.length, 1);
    assert.equal(page.requests[0].sent.get('p2_pConcern2m'), 'FAKE concern typed last');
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
    assert.equal(page.requests[1].sent.get('p2_pConcern2m'), 'FAKE first and second');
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
    assert.equal(page.requests[1].sent.get('p2_pConcern2m'), 'FAKE edited while saving');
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
      assert.equal(page.requests[1].sent.get('p2_pConcern2m'), 'FAKE edited while saving');
      assert.equal(page.requests[1].sent.get('formId'), '9');
      page.requests[1].answer(10);
      assert.deepEqual(page.printed, [{
        formId: '10', submit: 'printAllJasperReport', target: edition === '2017' ? '_self' : page.popups[0].name,
      }]);
      assert.equal(page.hasPendingEdits(), false);
      page.type('p2_pConcern2m', 'FAKE after print');
      page[save]();
      assert.equal(page.printed[1].submit, save === 'pressSave' ? 'save' : 'exit');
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
      assert.deepEqual(page.printed, [{
        formId: '8', submit: save === 'pressSave' ? 'save' : 'exit', target: '',
      }]);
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
    assert.equal(page.requests[1].sent.get('formId'), '9');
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
      assert.equal(page.requests[0].sent.get('c_startOfGestation'), '23/11/2023');
    });
  }

  for (const date of ['', '23/11/2023', '3/1/2024', '03/1/2024', '3/01/2024', '30/08/2024', '2024-01-03', '2024-02-29']) {
    test(`Rourke ${edition}: a save takes the start of pregnancy "${date}"`, () => {
      const page = rourkePage(edition, { formId: '8', startOfPregnancy: date });
      page.pressSave();
      assert.deepEqual(page.alerts, []);
      assert.deepEqual(page.printed.map(save => save.submit), ['save']);
      page.type('p2_pConcern2m', 'FAKE concern');
      page.autosave();
      assert.equal(page.requests.length, 1);
    });
  }
}
