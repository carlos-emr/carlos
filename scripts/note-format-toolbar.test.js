/* SPDX-License-Identifier: GPL-2.0-or-later */
const assert = require('node:assert/strict');
const path = require('node:path');
const test = require('node:test');

const fmt = require(path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'noteFormatToolbar.js'));

test('bold and italic wrap the selection, or put the marks at the caret', () => {
  assert.deepEqual(fmt.ACTIONS.bold('FAKE pain now', 5, 9), { value: 'FAKE **pain** now', start: 7, end: 11 });
  assert.deepEqual(fmt.ACTIONS.italic('ab', 1, 1), { value: 'a**b', start: 2, end: 2 });
});

test('heading marks the line the caret is on, once', () => {
  const once = fmt.ACTIONS.heading('line one\nPlan', 11, 11);
  assert.equal(once.value, 'line one\n## Plan');
  assert.equal(fmt.ACTIONS.heading(once.value, 13, 13).value, 'line one\n## Plan');
});

test('bullets and numbers mark every selected line, skipping ones already marked', () => {
  const text = 'FAKE intro\nfirst\nsecond\nthird';
  const start = text.indexOf('first');
  const end = text.indexOf('third') + 5;
  assert.equal(fmt.ACTIONS.bullets(text, start, end).value, 'FAKE intro\n- first\n- second\n- third');
  assert.equal(fmt.ACTIONS.numbers(text, start, end).value, 'FAKE intro\n1. first\n2. second\n3. third');
  assert.equal(fmt.ACTIONS.bullets('- a\nb', 0, 5).value, '- a\n- b');
});

test('link makes the selection its words and selects the address to type over', () => {
  const r = fmt.ACTIONS.link('see guide here', 4, 9, { linkText: 'link' });
  assert.equal(r.value, 'see [guide](https://) here');
  assert.equal(r.value.slice(r.start, r.end), 'https://');
  assert.equal(fmt.ACTIONS.link('', 0, 0, { linkText: 'FAKE link' }).value, '[FAKE link](https://)');
});

test('Ctrl+B is left to the encounter page (sign, save and bill); Ctrl+I makes italic', () => {
  const listeners = {};
  fmt.attach({ addEventListener: (type, fn) => { listeners[type] = fn; } });
  const box = { tagName: 'TEXTAREA', name: 'caseNote_note', value: 'cough', selectionStart: 0, selectionEnd: 5,
    setSelectionRange(start, end) { this.selectionStart = start; this.selectionEnd = end; }, focus() {},
    dispatchEvent() { return true; } };
  const press = (key) => {
    const event = { target: box, key, ctrlKey: true, metaKey: false, altKey: false, shiftKey: false, prevented: false,
      preventDefault() { this.prevented = true; } };
    listeners.keydown(event);
    return event;
  };

  const bold = press('b');
  assert.equal(bold.prevented, false, 'the page\'s Ctrl+B still runs');
  assert.equal(box.value, 'cough', 'no bold marks are added to the note being signed');

  const italic = press('i');
  assert.equal(italic.prevented, true);
  assert.equal(box.value, '*cough*');
});
