/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

// These three JSPs keep the save handlers and validation helpers together in one inline script.
function handlerScript(markup, jsp) {
  // Match HTML tag boundaries, including whitespace before '>', but never a longer tag name.
  const scripts = markup.matchAll(/<script(?=[\t\n\f\r />])(?:"[^"]*"|'[^']*'|[^'">])*>([\s\S]*?)<\/script(?=[\t\n\f\r />])[^>]*>/gi);
  const handlers = Array.from(scripts, match => match[1])
    .filter(script => script.includes('function onSaveExit('));
  assert.equal(handlers.length, 1, `Expected one save script in ${jsp}`);
  return handlers[0];
}

function editor(jsp, ...answers) {
  const markup = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/form', jsp), 'utf8');
  const source = handlerScript(markup, jsp)
    .replace(/<%=.*?%>/g, value => value.includes('project_home') ? 'carlos' : '/carlos')
    .replace(/<(?:fmt:message|carlos:encode)\b[^>]*\/>/g, 'Localized message');
  const form = { submit: { value: 'exit' }, elements: [], target: '_blank', action: '/print' };
  const context = { document: { forms: [form] }, confirm: () => answers.shift() };
  vm.runInNewContext(source, context, { filename: jsp });
  return { form, context };
}

for (const jsp of ['formGrowth0_36.jsp', 'formGrowthChart.jsp', 'formInvoice.jsp']) {
  test(`${jsp} submits exit after cancelling Save and confirming Save & Exit`, () => {
    const { form, context } = editor(jsp, false, true);
    assert.equal(context.onSave(), false);
    assert.equal(form.submit.value, 'save');
    // A print action may have changed the destination since the cancelled Save.
    form.target = '_blank';
    form.action = '/print';
    assert.equal(context.onSaveExit(), true);
    assert.equal(form.submit.value, 'exit');
    assert.equal(form.target, '');
    assert.equal(form.action, '/carlos/form/formname');
  });

  test(`${jsp} restores save after cancelling Save & Exit`, () => {
    const { form, context } = editor(jsp, false, true);
    assert.equal(context.onSaveExit(), false);
    assert.equal(form.submit.value, 'save');
    assert.equal(context.onSave(), true);
    assert.equal(form.submit.value, 'save');
  });

  test(`${jsp} refuses invalid input before asking to exit`, () => {
    const { form, context } = editor(jsp);
    form.elements.push({ name: 'age_1', value: 'invalid', focus() {} });
    context.alert = () => {};
    context.confirm = () => assert.fail('Unexpected confirmation');
    assert.equal(context.onSaveExit(), false);
    assert.equal(form.submit.value, 'save');
  });
}

test('the fixture reader keeps script-like text and stops at the actual end tag', () => {
  const source = 'function onSaveExit() { return "</script-not-real>"; }';
  const fixture = '<SCRIPT title="a > b">function onSaveExit() { return "</script-not-real>"; }</sCrIpT >after';
  assert.equal(handlerScript(fixture, 'synthetic.jsp'), source);
  assert.throws(() => handlerScript(fixture.repeat(2), 'synthetic.jsp'), /Expected one save script/);
  assert.throws(() => handlerScript('<script-example>function onSaveExit() {}</script-example>', 'synthetic.jsp'),
    /Expected one save script/);
});
