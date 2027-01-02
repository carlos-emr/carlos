/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
// Label and Remove label on the lab viewer (labDisplay.jsp) and in the inbox preview (labDisplayAjax.jsp):
// the page shows a label only once the server has stored it, and an empty box never removes one. The
// handlers are loaded from js/lab/labDisplay.js and js/lab/labDisplayAjax.js with js/carlosPage.js.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');

const STORE = '/carlos/lab/CA/ALL/createLabLabel', REMOVE = '/carlos/lab/CA/ALL/RemoveLabLabel';
const REFUSED_BLANK = 'msgLabelRequired';
const NOT_SAVED = 'msgLabelNotSaved';

const carlosPageJs = fs.readFileSync('src/main/webapp/js/carlosPage.js', 'utf8');
const labDisplayJsp = fs.readFileSync('src/main/webapp/WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp', 'utf8');
const labDisplayJs = fs.readFileSync('src/main/webapp/js/lab/labDisplay.js', 'utf8');
const labDisplayAjaxJsp = fs.readFileSync('src/main/webapp/WEB-INF/jsp/lab/CA/ALL/labDisplayAjax.jsp', 'utf8');
const labDisplayAjaxJs = fs.readFileSync('src/main/webapp/js/lab/labDisplayAjax.js', 'utf8');
assert.match(labDisplayJsp, /<carlos:script src="\/js\/lab\/labDisplay\.js"/);
assert.match(labDisplayAjaxJsp, /<carlos:script src="\/js\/lab\/labDisplayAjax\.js"/);

/** Both pages behind one face: the box, the shown label, the two buttons and what was sent. */
function viewer(page, {stored = 'Wrong', status = 200, confirmed = true} = {}) {
  const alerts = [], posts = [], confirms = [];
  const shown = {textContent: stored || '(not set)'};
  const input = value => ({value});
  const box = input(''), hidden = input(stored);
  const removeButton = {hidden: !stored};
  const ajax = page === 'labDisplayAjax.jsp';
  const ajaxRoot = {
    dataset: {
      labAjaxSettings: JSON.stringify({
        contextPath: '/carlos',
        segmentId: '7',
        msgConfirmRemoveLabel: 'Remove label?',
        msgLabelRequired: REFUSED_BLANK,
        msgLabelNotSaved: NOT_SAVED
      })
    }
  };
  const displaySettings = {
    contextPath: '/carlos',
    providerNo: '101',
    segmentId: '7',
    createLabelUrl: STORE,
    removeLabelUrl: REMOVE,
    messages: {
      confirmRemoveLabel: 'Remove label?',
      labelRequired: REFUSED_BLANK,
      labelNotSaved: NOT_SAVED
    }
  };
  const forms = {
    acknowledgeForm_7: {label: box, elements: {label: box}},
    labLabelForm_7: {label: hidden, elements: {label: hidden}},
    labLabelForm7: {label: hidden, elements: {label: hidden}}
  };
  const span = {
    get textContent() { return shown.textContent; },
    set textContent(text) { shown.textContent = text; },
    replaceChildren() { shown.textContent = ''; },
    querySelector: () => shown,
    appendChild(child) { shown.textContent = child.textContent; }
  };
  const elements = {
    'lab-display-root': {dataset: {settings: JSON.stringify(displaySettings)}},
    labelspan_7: span,
    removeLabel_7: removeButton,
    label_7: ajax ? box : hidden,
    labNum_7: {value: '42'},
    labLabelForm7: forms.labLabelForm7,
    acknowledgeForm_7: forms.acknowledgeForm_7
  };
  const actions = new Map();
  const win = {
    URL,
    URLSearchParams,
    File: class {},
    Blob: class {},
    Element: class {},
    performance: {getEntriesByType: () => []},
    CarlosCsrf: {token: async () => 'synthetic token'},
    setTimeout,
    alert(message) { alerts.push(message); },
    confirm(message) { confirms.push(message); return confirmed; },
    console: {log() {}, error() {}},
    location: {origin: 'https://example.test'},
    fetch(url, options) {
      posts.push({url, data: new URLSearchParams(options.body)});
      return Promise.resolve({
        ok: status >= 200 && status < 300,
        status,
        redirected: false,
        url: `https://example.test${url}`
      });
    },
    // The hidden form holds lab_no and label; FormData reads it as the browser does.
    FormData: function () { return new URLSearchParams({lab_no: '42', label: hidden.value}); },
    document: {
      readyState: 'loading',
      forms,
      getElementById: id => elements[id] || null,
      createElement: () => ({textContent: ''}),
      querySelector: selector => (selector === '#labelspan_7 i' ? shown : null),
      addEventListener() {}
    }
  };
  win.parent = win;
  win.window = win;
  vm.createContext(win);
  vm.runInContext(carlosPageJs, win);
  const realCarlosPage = win.carlosPage;
  win.carlosPage = {
    ...realCarlosPage,
    start() {},
    on(type, handlers) {
      for (const [name, fn] of Object.entries(handlers)) actions.set(`${type}:${name}`, fn);
    }
  };
  vm.runInContext(ajax ? labDisplayAjaxJs : labDisplayJs, win);
  const control = ajax ? {closest: () => ajaxRoot} : {dataset: {segmentId: '7'}};
  const settled = async () => {
    for (let i = 0; i < 6; i++) await new Promise(setImmediate);
  };
  return {
    alerts, posts, confirms, removeButton, box,
    shown: () => shown.textContent.replace('Label:', '').trim(),
    async label(text) {
      box.value = text;
      actions.get(ajax ? 'click:labAjax.createLabel' : 'click:lab.create-label')(control);
      await settled();
    },
    async remove() {
      actions.get(ajax ? 'click:labAjax.removeLabel' : 'click:lab.remove-label')(control);
      await settled();
    }
  };
}

for (const page of ['labDisplay.jsp', 'labDisplayAjax.jsp']) {
  test(`${page}: a stored label is shown and can then be removed`, async () => {
    const v = viewer(page, {stored: ''});
    assert.equal(v.removeButton.hidden, true, 'there is no label to remove yet');
    await v.label('FAKE label');

    assert.equal(v.posts[0].url, STORE);
    assert.equal(v.posts[0].data.get('label'), 'FAKE label');
    assert.equal(v.posts[0].data.get('lab_no'), '42');
    assert.equal(v.shown(), 'FAKE label');
    assert.equal(v.box.value, '');
    assert.equal(v.removeButton.hidden, false);
    assert.deepEqual(v.alerts, []);
  });

  test(`${page}: a label of one character is sent as typed`, async () => {
    const v = viewer(page);
    await v.label('Q');
    assert.equal(v.posts[0].data.get('label'), 'Q');
    assert.equal(v.shown(), 'Q');
  });

  test(`${page}: an empty box is refused and the stored label stays on the screen`, async () => {
    const v = viewer(page, {status: 400});
    await v.label('');
    assert.equal(v.posts[0].url, STORE);
    assert.equal(v.posts[0].data.get('label'), '', 'the old label is not saved again in its place');
    assert.equal(v.shown(), 'Wrong');
    assert.deepEqual(v.alerts, [REFUSED_BLANK]);
  });

  test(`${page}: a label that was not stored is not shown and stays in the box`, async () => {
    const v = viewer(page, {status: 500});
    await v.label('FAKE label');
    assert.equal(v.shown(), 'Wrong');
    assert.equal(v.box.value, 'FAKE label');
    assert.deepEqual(v.alerts, [NOT_SAVED]);
  });

  test(`${page}: Remove label asks first and has its own address`, async () => {
    const declined = viewer(page, {confirmed: false});
    await declined.remove();
    assert.equal(declined.confirms.length, 1);
    assert.deepEqual(declined.posts, []);

    const v = viewer(page);
    await v.remove();
    assert.equal(v.posts[0].url, REMOVE);
    assert.equal(v.posts[0].data.get('lab_no'), '42');
    assert.equal(v.shown(), '(not set)');
    assert.equal(v.removeButton.hidden, true);
    assert.deepEqual(v.alerts, []);
  });

  test(`${page}: a label that could not be removed stays on the screen`, async () => {
    const v = viewer(page, {status: 403});
    await v.remove();
    assert.equal(v.shown(), 'Wrong');
    assert.equal(v.removeButton.hidden, false);
    assert.deepEqual(v.alerts, [NOT_SAVED]);
  });
}
