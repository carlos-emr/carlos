/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingONMRI.jsp'), 'utf8');
assert.match(jsp, /data-on-click="billing\.mri\.recreate"/);
assert.match(jsp, /<carlos:script\s+src="\/js\/billing\/CA\/ON\/billingONMRI\.js"/);
const js = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/billing/CA/ON/billingONMRI.js'), 'utf8');

function regenerate(token, confirmed = true) {
  const submissions = [];
  const errors = [];
  const appended = [];
  let startFn;
  let clickFn;
  const win = {
    confirm: () => confirmed,
    alert: (message) => errors.push(message),
    carlosPage: {
      start(_name, fn) { startFn = fn; },
      on(type, map) { if (type === 'click') clickFn = map['billing.mri.recreate']; },
    },
    parent: null,
  };
  win.parent = win;
  vm.runInNewContext(js, {
    window: win,
    document: {
      querySelector: () => token,
      forms: { form1: { billcenter: Object.assign([{ value: '4' }], { selectedIndex: 0 }), useProviderMOH: { checked: true } } },
      body: { appendChild(form) { appended.push(form); } },
      createElement(tag) {
        return { tag, children: [], appendChild(child) { this.children.push(child); }, submit() { submissions.push(this); } };
      },
    },
  });
  startFn({ dataset: { regenAction: '/carlos/billing/CA/ON/ViewOnregenreport', csrfMissing: 'Missing security token; reload the page' } });
  clickFn({ dataset: { diskId: '42' } });
  return { submissions, errors, appended };
}

test('R submits the selected disk and current token together by POST', () => {
  const result = regenerate({ value: 'session-token' });
  assert.equal(result.submissions.length, 1);
  assert.deepEqual(result.errors, []);
  const form = result.submissions[0];
  assert.equal(form.method, 'post');
  assert.equal(form.action, '/carlos/billing/CA/ON/ViewOnregenreport');
  assert.deepEqual(Object.fromEntries(form.children.map((input) => [input.name, input.value])),
    { diskId: '42', billcenter: '4', useProviderMOH: true, 'CSRF-TOKEN': 'session-token' });
});

test('R reports missing or empty tokens without submitting a mutation', () => {
  for (const token of [null, { value: '' }]) {
    const result = regenerate(token);
    assert.equal(result.submissions.length, 0);
    assert.equal(result.appended.length, 0);
    assert.deepEqual(result.errors, ['Missing security token; reload the page']);
  }
});

test('cancelling regeneration creates no form and sends no request', () => {
  const result = regenerate({ value: 'session-token' }, false);
  assert.equal(result.submissions.length, 0);
  assert.equal(result.appended.length, 0);
  assert.deepEqual(result.errors, []);
});
