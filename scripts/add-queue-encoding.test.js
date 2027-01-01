/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

// Execute the production page's click handler. Only the DOM and transport are synthetic.
const jsp = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/WEB-INF/jsp/admin/addQueue.jsp'), 'utf8');
const script = jsp.match(/<script type="text\/javascript">([\s\S]*?)<\/script>/)[1]
  .replace(/<fmt:message\b[^>]*\/>/g, 'fixture message');

function submit(name) {
  const document = { title: 'Queue fixture' };
  let clicked;
  let currentName = name;
  const requests = [];
  const alerts = [];
  const alertClasses = new Set();
  const $ = selector => {
    if (selector === document) return { ready: callback => callback($) };
    if (selector === '#add-btn') return { click: callback => { clicked = callback; } };
    if (selector === '#newQueueName') {
      const input = {
        val: (...args) => {
          if (args.length) { currentName = args[0]; return input; }
          return currentName;
        },
      };
      return input;
    }
    const classes = selector === '.alert' ? alertClasses : new Set();
    const element = {
      removeClass: c => { classes.delete(c); return element; },
      addClass: c => { classes.add(c); return element; },
      show: () => element,
      hide: () => element,
      text: () => element,
      html: value => {
        if (selector === '#addQueueSuccessMsg') alerts.push(value);
        return element;
      },
    };
    return element;
  };
  $.ajax = options => requests.push(options);
  vm.runInNewContext(script, { document, $, registerFormSubmit: () => {} });
  assert.equal(typeof clicked, 'function', 'The page must bind its Add button');
  let prevented = false;
  clicked({ preventDefault: () => { prevented = true; } });
  assert.equal(prevented, true);
  return { requests, alerts, alertClasses, getName: () => currentName };
}

for (const name of ['Labs & Imaging', 'A+B', '100% results', 'Équipe 漢字',
  'Queue &method=deleteQueue&id=1', 'Queue #1 = results']) {
  test(`shouldPreserveTheWholeQueueName_for${JSON.stringify(name)}`, () => {
    const { requests } = submit(`  ${name}  `);
    assert.equal(requests.length, 1);
    const request = requests[0];
    assert.equal(request.url, '${ctx}/documentManager/InboxManageAddQueue');
    assert.equal(request.method, 'POST');
    assert.equal(request.dataType, 'json');
    const body = new URLSearchParams(request.data);
    assert.deepEqual([...body.entries()], [['newQueueName', name]]);
  });
}

for (const name of ['', '   ', 'default', ' default ']) {
  test(`shouldNotSendAQueueCreation_forReservedOrBlank${JSON.stringify(name)}`, () => {
    assert.equal(submit(name).requests.length, 0);
  });
}

test('shouldPreserveTypedName_whenQueueCreationAnswersFalseOrUnexpectedJson', () => {
  for (const response of [{ addNewQueue: false }, {}, null]) {
    const result = submit('  FAKE-Queue  ');
    assert.equal(result.requests.length, 1);
    result.requests[0].success(response);
    assert.equal(result.getName(), '  FAKE-Queue  ');
    assert.equal(result.alerts.length, 1);
    assert.equal(result.alertClasses.has('alert-danger'), true);
    assert.equal(result.alertClasses.has('alert-success'), false);
  }
});

test('shouldClearTypedName_onlyWhenAddNewQueueIsTrue', () => {
  const result = submit('  FAKE-Queue  ');
  assert.equal(result.requests.length, 1);
  result.requests[0].success({ addNewQueue: true });
  assert.equal(result.getName(), '');
  assert.equal(result.alerts.length, 1);
  assert.equal(result.alertClasses.has('alert-success'), true);
  assert.equal(result.alertClasses.has('alert-danger'), false);
});
