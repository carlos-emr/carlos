/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const test = require('node:test');
const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/provider/providerpreference.jsp'), 'utf8');
const linked = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/providerPreferences.js'), 'utf8');
const script = linked.slice(linked.indexOf('function submitQuickLinkForm('), linked.indexOf('/**\n * Adds a quick link'));

const forms = {
  quickLinkAddForm: { address: 'ProviderPreferenceQuickLinkAdd', values: { name: "Fixture & 'link'", url: 'https://example.invalid/?a=A%2BB&b=1' } },
  quickLinkRemoveForm: { address: 'ProviderPreferenceQuickLinkRemove', values: { name: "Fixture & 'link'" } },
};

for (const [id, { address, values }] of Object.entries(forms)) {
  test(`${id} exists at page load outside the preferences form for CSRFGuard injection`, () => {
    const match = jsp.match(new RegExp(`<form id="${id}"[^>]*>[\\s\\S]*?</form>`));
    assert.ok(match);
    assert.match(match[0], /method="post"/);
    assert.ok(match[0].includes(`/provider/${address}"`));
    assert.ok(jsp.lastIndexOf('</form>', match.index) > jsp.lastIndexOf('<form', match.index - 1));
    assert.deepEqual([...match[0].matchAll(/ name="([^"]*)"/g)].map(field => field[1]), Object.keys(values));
  });

  test(`${id} preserves the injected token and literal values when submitting`, () => {
    const fields = Object.fromEntries([...Object.keys(values), 'CSRF-TOKEN'].map(name => [name, { value: name === 'CSRF-TOKEN' ? 'test-token' : 'old value' }]));
    let submitted = 0;
    const form = { elements: { namedItem: name => fields[name] }, submit() { submitted++; } };
    const context = { document: { getElementById(asked) { assert.equal(asked, id); return form; } } };
    vm.createContext(context); vm.runInContext(script, context);
    context.submitQuickLinkForm(id, values);
    assert.equal(submitted, 1);
    assert.equal(fields['CSRF-TOKEN'].value, 'test-token');
    for (const [name, value] of Object.entries(values)) assert.equal(fields[name].value, value);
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
    submitQuickLinkForm: (form, values) => submitted.push([form, { ...values }]),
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
  assert.deepEqual(pressAdd(emoji, address), { alerts: [], submitted: [['quickLinkAddForm', { name: emoji, url: address }]] });
});
