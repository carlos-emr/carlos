/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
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

/** Loads the bar as the chart page does and returns its document keydown handler. */
function chartKeydown() {
  const fs = require('node:fs');
  const vm = require('node:vm');
  const handlers = {};
  const document = { addEventListener: (type, handler) => { handlers[type] = handler; } };
  const window = { document, Event: class { constructor(type) { this.type = type; } } };
  window.window = window;
  vm.runInNewContext(fs.readFileSync(path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'noteFormatToolbar.js'), 'utf8'),
    window);
  return handlers.keydown;
}

function noteBox(value, start, end) {
  return { tagName: 'TEXTAREA', name: 'caseNote_note', value, selectionStart: start, selectionEnd: end,
    focus() {}, setSelectionRange(s, e) { this.selectionStart = s; this.selectionEnd = e; }, dispatchEvent() {} };
}

test('Ctrl+I makes the selection italic in a note box', () => {
  const box = noteBox('FAKE pain now', 5, 9);
  let prevented = false;
  chartKeydown()({ target: box, key: 'i', ctrlKey: true, preventDefault: () => { prevented = true; } });
  assert.equal(box.value, 'FAKE *pain* now');
  assert.ok(prevented);
});

test('Ctrl+B is left to the chart, whose Sign, Save & Bill shortcut it is', () => {
  const box = noteBox('FAKE pain now', 5, 9);
  let prevented = false;
  chartKeydown()({ target: box, key: 'b', ctrlKey: true, preventDefault: () => { prevented = true; } });
  assert.equal(box.value, 'FAKE pain now');
  assert.ok(!prevented);
});

test('a caret at the very start marks the first line, even when the note starts with a newline', () => {
  assert.equal(fmt.ACTIONS.bullets('\nabc', 0, 0).value, '- \nabc');
  assert.equal(fmt.ACTIONS.heading('\nPlan', 0, 0).value, '## \nPlan');
  assert.equal(fmt.ACTIONS.numbers('abc', 0, 0).value, '1. abc');
  assert.equal(fmt.ACTIONS.bullets('\nabc', 1, 1).value, '\n- abc', 'the line after it, from its own start');
});

test('a bar whose note box has been taken away goes; one before its box stays', () => {
  const removed = [];
  const parent = { removeChild: (node) => removed.push(node) };
  const kept = { parentNode: parent, nextElementSibling: { tagName: 'TEXTAREA', name: 'caseNote_note' } };
  const orphan = { parentNode: parent, nextElementSibling: null };
  const beforeOther = { parentNode: parent, nextElementSibling: { tagName: 'DIV', name: '' } };
  const doc = { querySelectorAll: (selector) => (selector === '.' + fmt.BAR_CLASS ? [kept, orphan, beforeOther] : []) };
  fmt.sweep(doc);
  assert.deepEqual(removed, [orphan, beforeOther]);
});

/** A note box in a document that has execCommand: insertText replaces the selection, as a browser does. */
function editableNoteBox(value, start, end, accepts) {
  const calls = [];
  const events = [];
  const box = noteBox(value, start, end);
  box.dispatchEvent = (event) => events.push(event.type);
  box.ownerDocument = {
    execCommand(command, showUi, text) {
      calls.push({ command, showUi, text, from: box.selectionStart, to: box.selectionEnd, before: box.value });
      if (!accepts) {
        return false;
      }
      box.value = box.value.slice(0, box.selectionStart) + text + box.value.slice(box.selectionEnd);
      return true;
    }
  };
  return { box, calls, events };
}

test('a change is made as an editing command over the whole text, so the browser can undo it', () => {
  const { box, calls, events } = editableNoteBox('FAKE pain now', 5, 9, true);
  chartKeydown()({ target: box, key: 'i', ctrlKey: true, preventDefault() {} });
  assert.deepEqual(calls, [{ command: 'insertText', showUi: false, text: 'FAKE *pain* now', from: 0, to: 13, before: 'FAKE pain now' }]);
  assert.equal(box.value, 'FAKE *pain* now');
  assert.deepEqual([box.selectionStart, box.selectionEnd], [6, 10], 'the words stay selected inside their marks');
  assert.deepEqual(events, ['keyup', 'change'], 'the command sends its own input event');
});

test('where the browser refuses the editing command, the text is set and typing\'s events are sent', () => {
  const { box, calls, events } = editableNoteBox('FAKE pain now', 5, 9, false);
  chartKeydown()({ target: box, key: 'i', ctrlKey: true, preventDefault() {} });
  assert.equal(calls.length, 1);
  assert.equal(box.value, 'FAKE *pain* now');
  assert.deepEqual([box.selectionStart, box.selectionEnd], [6, 10]);
  assert.deepEqual(events, ['input', 'keyup', 'change']);
});
