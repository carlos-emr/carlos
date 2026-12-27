/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const test = require('node:test');
const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/provider/providerpreference.jsp'), 'utf8');
const linked = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/providerPreferences.js'), 'utf8');
const script = linked.slice(linked.indexOf('function submitQuickLinkAction('), linked.indexOf('/**\n * Adds a quick link'));

test('quick-link POST form exists at page load outside the preferences form for CSRFGuard injection', () => {
  const match = jsp.match(/<form id="quickLinkActionForm"[^>]*(?:%>[^>]*)?>[\s\S]*?<\/form>/);
  assert.ok(match);
  assert.match(match[0], /method="post"/);
  assert.match(match[0], /\/provider\/ViewProviderPreferenceQuickLinks/);
  assert.ok(jsp.lastIndexOf('</form>', match.index) > jsp.lastIndexOf('<form', match.index - 1));
  for (const name of ['action', 'name', 'url']) assert.ok(match[0].includes(`name="${name}"`));
});

for (const action of ['add', 'remove']) {
  test(`${action} preserves the injected token and literal values when submitting`, () => {
    const fields = Object.fromEntries(['action', 'name', 'url', 'CSRF-TOKEN'].map(name => [name, { value: name === 'CSRF-TOKEN' ? 'test-token' : 'old value' }]));
    let submitted = 0;
    const form = { elements: { namedItem: name => fields[name] }, submit() { submitted++; } };
    const context = { document: { getElementById(id) { assert.equal(id, 'quickLinkActionForm'); return form; } } };
    vm.createContext(context); vm.runInContext(script, context);
    const url = action === 'add' ? 'https://example.invalid/?a=A%2BB&b=1' : '';
    context.submitQuickLinkAction(action, "Fixture & 'link'", url);
    assert.equal(submitted, 1);
    assert.equal(fields['CSRF-TOKEN'].value, 'test-token');
    assert.equal(fields.action.value, action);
    assert.equal(fields.name.value, "Fixture & 'link'");
    assert.equal(fields.url.value, url);
  });
}

const addScript = linked.slice(linked.indexOf('function addQuickLink('), linked.indexOf('/**\n * Closes the preferences window'));

function pressAdd(name, url) {
  const inputs = Object.fromEntries([['quickLinkName', name, '64'], ['quickLinkUrl', url, '255']].map(([field, value, longest]) => {
    const tag = jsp.match(new RegExp(`<input[^>]*name="${field}"[\\s\\S]*?>\\s*(?:</td>|<span)`));
    assert.ok(tag, `the page has no ${field} input`);
    assert.doesNotMatch(tag[0], /\bmaxlength=/i, 'a browser clips a pasted address to maxlength without a word');
    assert.match(tag[0], /\bdata-longest="/);
    return [field, { value, dataset: { longest } }];
  }));
  const alerts = [];
  const submitted = [];
  const context = {
    document: { UPDATEPRE: inputs },
    _i18n: { quickLinkRequired: 'required', quickLinkTooLong: 'too long', quickLinkNavigate: 'navigate' },
    alert: message => alerts.push(message),
    confirm: () => true,
    submitQuickLinkAction: (...values) => submitted.push(values),
  };
  vm.createContext(context);
  vm.runInContext(`${addScript}\naddQuickLink();`, context);
  return { alerts, submitted };
}

test('a quick link that would lose its end is not sent, and the provider is told', () => {
  const address = 'https://example.invalid/'.padEnd(255, 'a');
  for (const [name, url] of [['Fixture', `${address}a`], ['n'.repeat(65), address]]) {
    assert.deepEqual(pressAdd(name, url), { alerts: ['too long'], submitted: [] });
  }
  const emoji = '\u{1F600}'.repeat(64);
  assert.deepEqual(pressAdd(emoji, address), { alerts: [], submitted: [['add', emoji, address]] });
});
