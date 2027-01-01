/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

// Execute the production page's externalized script. Only the DOM and transport are synthetic.
const jsp = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/WEB-INF/jsp/admin/addQueue.jsp'), 'utf8');
const script = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/js/admin/addQueue.js'), 'utf8');

const flush = () => new Promise((resolve) => setImmediate(resolve));

function getAddQueueUrl() {
  const match = jsp.match(/data-add-queue-url="([^"]+)"/);
  assert.ok(match, 'addQueue.jsp must define data-add-queue-url');
  return match[1];
}

function submit(name, trigger = 'submit') {
  const input = { value: name };
  const alertClasses = new Set();
  const alertBox = {
    style: { display: '' },
    classList: {
      remove: (c) => alertClasses.delete(c),
      add: (c) => alertClasses.add(c),
    },
  };
  const alerts = [];
  const messageBox = {
    replaceChildren: (...nodes) => { alerts.push(nodes); },
  };
  const addQueueUrl = getAddQueueUrl();
  const root = {
    dataset: {
      documentTitle: 'Queue fixture',
      addQueueUrl,
      msgError: 'Error',
      msgSuccess: 'Success',
      msgDefaultQueueError: 'Default queue reserved',
      msgEmptyQueue: 'Queue name required',
      msgQueueAddedPrefix: 'Added',
      msgQueueAddedSuffix: 'successfully',
      msgQueueNotAddedPrefix: 'Could not add',
      msgQueueNotAddedSuffix: 'try again',
      msgQueueContactPrefix: 'Could not contact server for',
      msgQueueContactSuffix: 'try again',
    },
  };
  const elements = {
    addQueuePage: root,
    newQueueName: input,
    addQueueAlert: alertBox,
    addQueueSuccessMsg: messageBox,
  };
  const document = {
    title: '',
    getElementById: (id) => elements[id] || null,
    createElement: (tagName) => ({ tagName, textContent: '' }),
    createTextNode: (text) => ({ nodeType: 3, textContent: text }),
  };

  let starter;
  const clickHandlers = {};
  const submitHandlers = {};
  const requests = [];
  let resolveSend;
  let rejectSend;

  const carlosPage = {
    start: (key, fn) => {
      if (key === 'admin.addQueue') starter = fn;
    },
    on: (type, map) => {
      if (type === 'click') Object.assign(clickHandlers, map);
      if (type === 'submit') Object.assign(submitHandlers, map);
    },
    send: (url, data) => new Promise((resolve, reject) => {
      requests.push({ url, data });
      resolveSend = resolve;
      rejectSend = reject;
    }),
  };

  vm.runInNewContext(script, { document, carlosPage });
  assert.equal(typeof starter, 'function', 'The script must register admin.addQueue starter');
  starter(root);
  assert.equal(document.title, 'Queue fixture');
  assert.equal(typeof clickHandlers['admin.addQueue.add'], 'function', 'The script must bind its Add button');
  assert.equal(typeof submitHandlers['admin.addQueue.submit'], 'function', 'The script must bind its form submit');

  if (trigger === 'submit') {
    let prevented = false;
    submitHandlers['admin.addQueue.submit']({}, { preventDefault: () => { prevented = true; } });
    assert.equal(prevented, true);
  } else {
    clickHandlers['admin.addQueue.add']();
  }

  return {
    requests,
    alerts,
    alertBox,
    alertClasses,
    getName: () => input.value,
    respond: async (payload) => {
      assert.equal(typeof resolveSend, 'function', 'Expected an active send request');
      resolveSend({ json: async () => payload });
      await flush();
    },
    fail: async (err) => {
      assert.equal(typeof rejectSend, 'function', 'Expected an active send request');
      rejectSend(err);
      await flush();
    },
  };
}

test('shouldLoadExternalAddQueueScriptWithoutInlineScript', () => {
  const sources = [...jsp.matchAll(/<(?:carlos:)?script\b[^>]*\bsrc="([^"]*)"/g)].map((match) => match[1]);
  const csrf = sources.findIndex((src) => src.endsWith('/share/javascript/carlosCsrfForm.js'));
  const page = sources.findIndex((src) => src.endsWith('/js/carlosPage.js'));
  const own = sources.findIndex((src) => src.endsWith('/js/admin/addQueue.js'));
  assert.ok(csrf >= 0 && csrf < own, `addQueue.jsp loads ${JSON.stringify(sources)}`);
  assert.ok(page >= 0 && page < own, `addQueue.jsp loads ${JSON.stringify(sources)}`);
  assert.doesNotMatch(jsp, /<script(?![^>]*\bsrc=)/i, 'addQueue.jsp must not contain inline scripts');
  assert.match(jsp, /data-start="admin\.addQueue"/);
  assert.match(jsp, /data-on-submit="admin\.addQueue\.submit"/);
  assert.match(jsp, /data-on-click="admin\.addQueue\.add"/);
});

for (const name of ['Labs & Imaging', 'A+B', '100% results', 'Équipe 漢字',
  'Queue &method=deleteQueue&id=1', 'Queue #1 = results']) {
  test(`shouldPreserveTheWholeQueueName_for${JSON.stringify(name)}`, () => {
    const { requests } = submit(`  ${name}  `);
    assert.equal(requests.length, 1);
    const request = requests[0];
    assert.equal(request.url, '${pageContext.request.contextPath}/documentManager/InboxManageAddQueue');
    assert.deepEqual({ ...request.data }, { newQueueName: name });
    const body = new URLSearchParams(request.data);
    assert.deepEqual([...body.entries()], [['newQueueName', name]]);
  });
}

test('shouldPreserveTheWholeQueueName_whenClickingAddButton', () => {
  const name = 'Labs & Imaging #1 + 100%';
  const { requests } = submit(`  ${name}  `, 'add');
  assert.equal(requests.length, 1);
  assert.equal(requests[0].url, '${pageContext.request.contextPath}/documentManager/InboxManageAddQueue');
  assert.deepEqual({ ...requests[0].data }, { newQueueName: name });
  const body = new URLSearchParams(requests[0].data);
  assert.deepEqual([...body.entries()], [['newQueueName', name]]);
});

for (const name of ['', '   ', 'default', ' default ']) {
  test(`shouldNotSendAQueueCreation_forReservedOrBlank${JSON.stringify(name)}`, () => {
    const result = submit(name);
    assert.equal(result.requests.length, 0);
    assert.equal(result.alerts.length, 1);
    assert.equal(result.alertBox.style.display, 'block');
    assert.equal(result.alertClasses.has('alert-danger'), true);
    assert.equal(result.alertClasses.has('alert-success'), false);
  });
}

test('shouldPreserveTypedName_whenQueueCreationAnswersFalseOrUnexpectedJson', async () => {
  for (const response of [{ addNewQueue: false }, {}, null]) {
    const result = submit('  FAKE-Queue  ');
    assert.equal(result.requests.length, 1);
    await result.respond(response);
    assert.equal(result.getName(), '  FAKE-Queue  ');
    assert.equal(result.alerts.length, 1);
    assert.equal(result.alertBox.style.display, 'block');
    assert.equal(result.alertClasses.has('alert-danger'), true);
    assert.equal(result.alertClasses.has('alert-success'), false);
    const emphasized = result.alerts[0].find((node) => node.tagName === 'em');
    assert.equal(emphasized?.textContent, 'FAKE-Queue');
  }
});

test('shouldPreserveTypedName_whenQueueCreationRequestFails', async () => {
  const result = submit('  FAKE-Queue  ');
  assert.equal(result.requests.length, 1);
  await result.fail(new Error('network failure'));
  assert.equal(result.getName(), '  FAKE-Queue  ');
  assert.equal(result.alerts.length, 1);
  assert.equal(result.alertBox.style.display, 'block');
  assert.equal(result.alertClasses.has('alert-danger'), true);
  assert.equal(result.alertClasses.has('alert-success'), false);
  const emphasized = result.alerts[0].find((node) => node.tagName === 'em');
  assert.equal(emphasized?.textContent, 'FAKE-Queue');
});

test('shouldClearTypedName_onlyWhenAddNewQueueIsTrue', async () => {
  const result = submit('  FAKE-Queue  ');
  assert.equal(result.requests.length, 1);
  await result.respond({ addNewQueue: true });
  assert.equal(result.getName(), '');
  assert.equal(result.alerts.length, 1);
  assert.equal(result.alertBox.style.display, 'block');
  assert.equal(result.alertClasses.has('alert-success'), true);
  assert.equal(result.alertClasses.has('alert-danger'), false);
  const emphasized = result.alerts[0].find((node) => node.tagName === 'em');
  assert.equal(emphasized?.textContent, 'FAKE-Queue');
});
