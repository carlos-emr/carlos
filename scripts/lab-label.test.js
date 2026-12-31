/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
// Label and Remove label on the lab viewer (labDisplay.jsp) and in the inbox preview (labDisplayAjax.jsp):
// the page shows a label only once the server has stored it, and an empty box never removes one. The
// handlers are read from the pages themselves and run against stubbed browser objects.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');

const STORE = '/carlos/lab/CA/ALL/createLabLabel', REMOVE = '/carlos/lab/CA/ALL/RemoveLabLabel';
const REFUSED_BLANK = 'msgLabelRequired';
const NOT_SAVED = 'msgLabelNotSaved';

function pageScript(file, ...ranges) {
  const jsp = fs.readFileSync(`src/main/webapp/WEB-INF/jsp/lab/CA/ALL/${file}`, 'utf8');
  return ranges.map(([from, to]) => {
    const start = jsp.indexOf(from);
    const end = jsp.indexOf(to, start);
    assert.ok(start >= 0 && end > start, `${from.trim()} markers missing or out of order in ${file}`);
    return jsp.slice(start, end);
  }).join('\n')
    .replace(/<carlos:encode value='<%= segmentID %>' context="javaScript"\/>/g, '7')
    .replace(/<%=\s*request\.getContextPath\(\)\s*%>/g, '/carlos')
    .replace(/\$\{carlos:forJavaScript\((\w+)\)\}/g, '$1');
}

/** Both pages behind one face: the box, the shown label, the two buttons and what was sent. */
function viewer(page, {stored = 'Wrong', status = 200, confirmed = true} = {}) {
  const alerts = [], posts = [], confirms = [], clicks = {}, ready = [];
  const shown = {textContent: stored || '(not set)'};
  const input = value => ({value});
  const box = input(''), hidden = input(stored);
  const button = id => ({hidden: false, addEventListener(type, handler) { clicks[id] = handler; }});
  const removeButton = Object.assign(button('remove'), {hidden: !stored});
  const context = {
    URLSearchParams, setTimeout,
    alert(message) { alerts.push(message); },
    confirm(message) { confirms.push(message); return confirmed; },
    console: {log() {}, error() {}},
    getCsrfToken: () => 'synthetic token',
    fetch(url, options) {
      posts.push({url, data: new URLSearchParams(options.body)});
      return Promise.resolve({ok: status >= 200 && status < 300, status});
    },
    CarlosAjax: {
      request(url, options) {
        posts.push({url, data: new URLSearchParams(options.parameters)});
        const answer = status >= 200 && status < 300 ? options.onSuccess : options.onFailure;
        if (answer) answer({status});
      }
    },
    // The hidden form holds lab_no and label; FormData reads it as the browser does.
    FormData: function () { return new URLSearchParams({lab_no: '42', label: hidden.value}); }
  };
  const forms = {acknowledgeForm_7: {label: box}, labLabelForm_7: {label: hidden}, labLabelForm7: {label: hidden}};
  const span = {
    get textContent() { return shown.textContent; },
    set textContent(text) { shown.textContent = text; },
    querySelector: () => shown,
    appendChild(child) { shown.textContent = child.textContent; }
  };
  const ajax = page === 'labDisplayAjax.jsp';
  const elements = {
    labelspan_7: span, removeLabel_7: removeButton, createLabel_7: button('label'),
    label_7: ajax ? box : hidden, labNum_7: {value: '42'}, labLabelForm7: forms.labLabelForm7
  };
  context.document = {
    forms, getElementById: id => elements[id] || null, createElement: () => ({textContent: ''}),
    querySelector: selector => (selector === '#labelspan_7 i' ? shown : null),
    addEventListener(type, handler) { ready.push(handler); }
  };
  vm.runInNewContext(ajax
    ? pageScript(page, ['    createLabLabel = function (', '</script>\n<div id="labdoc_'])
    : pageScript(page, ['        function submitLabel(', '        const labConfigs'],
      ["    document.addEventListener('DOMContentLoaded', function () {\n        var btn", '    var _in_window']), context);
  ready.forEach(handler => handler());
  const settled = () => new Promise(setImmediate);
  return {
    alerts, posts, confirms, removeButton, box,
    shown: () => shown.textContent.replace('Label:', '').trim(),
    async label(text) {
      box.value = text;
      if (ajax) {
        context.createLabLabel('labLabelForm7', 'acknowledgeForm_7', 'labelspan_7', 'label_7');
      } else {
        context.submitLabel(null, '7');
        clicks.label();
      }
      await settled();
    },
    async remove() {
      if (ajax) context.removeLabLabel('7');
      else clicks.remove();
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
