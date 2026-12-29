/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
/**
 * js/carlosTextCounter.js stops typing at the room on paper, but a text that is already longer (stored, pasted or
 * dictated) must never be cut: older pages kept only 3 or 5 lines when they were opened, and the next save stored the
 * short text. These tests run the real script in a vm on made-up boxes. A real browser is not used here. Run with:
 *   node --test scripts/text-counter.test.js
 */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const SCRIPT = fs.readFileSync(path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'carlosTextCounter.js'), 'utf8');
const COUNTERS = [
  { id: 'remarks', characters: 155, lines: 5 },
  { id: 'riskFactors', characters: 90, lines: 3 },
];

/** Opens a page with stored texts: its boxes, its counters and the parts of a page that the script uses. */
function open(stored) {
  const boxes = new Map(COUNTERS.map(({ id }) => {
    const listeners = {};
    const text = stored(id);
    return [id, {
      value: text, selectionStart: text.length, selectionEnd: text.length,
      parentNode: { insertBefore(counter) { boxes.get(id).counter = counter; } },
      addEventListener(type, listener) { (listeners[type] ||= []).push(listener); },
      fire(type, properties = {}) {
        const event = { type, defaultPrevented: false, preventDefault() { this.defaultPrevented = true; }, ...properties };
        (listeners[type] || []).forEach((listener) => listener(event));
        return event;
      },
      /** Whether the page lets a key through. */
      takes(key, properties = {}) { return !this.fire('keydown', { key, ...properties }).defaultPrevented; },
    }];
  }));
  const page = vm.createContext({ console, document: {
    getElementById: (id) => boxes.get(id) || null,
    createElement: () => ({ style: {}, textContent: '' }),
  } });
  vm.runInContext(SCRIPT, page);
  for (const { id, characters, lines } of COUNTERS) {
    vm.runInContext(`new ylib.widget.TextCounter(${JSON.stringify(id)}, ${characters}, ${lines});`, page);
  }
  return boxes;
}

const REMARK = 'FAKE born at 38 weeks, jaundice, phototherapy, hip click left, seen again soon';
const limits = (id) => COUNTERS.find((counter) => counter.id === id);
const letters = (count) => 'FAKE remark '.repeat(Math.ceil(count / 12)).slice(0, count);

test('shouldKeepAStoredText_whenAPageIsOpened', () => {
  const stored = new Map(COUNTERS.map(({ id, characters, lines }) =>
    [id, `${letters(characters + 12)}${'\nFAKE line'.repeat(lines + 2)}`]));
  for (const [id, box] of open((name) => stored.get(name))) assert.equal(box.value, stored.get(id), id);
});

test('shouldKeepAStoredText_whenItsBoxIsOnlyVisited', () => {
  const stored = REMARK.replaceAll(', ', ',\n');
  for (const [id, box] of open(() => stored)) {
    box.fire('focus');
    box.takes('ArrowLeft');
    for (const type of ['keyup', 'change', 'blur']) box.fire(type);
    assert.equal(box.value, stored, id);
  }
});

test('shouldKeepAPasteWhole_whenItIsLongerThanTheLimit', () => {
  const { characters } = limits('remarks');
  const box = open(() => '').get('remarks');
  box.fire('focus');
  box.value = letters(characters + 12);
  box.fire('input');
  assert.equal(box.value, letters(characters + 12));
  assert.equal(box.counter.textContent, 'Chars left: -12');
  assert.equal(box.counter.style.display, '');
});

test('shouldStopTyping_atTheLimit', () => {
  const { characters, lines } = limits('remarks');
  const at = (text) => open(() => text).get('remarks');

  assert.equal(at(letters(characters - 1)).takes('a'), true);
  const full = at(letters(characters));
  assert.equal(full.takes('a'), false);
  assert.equal(full.takes('Enter'), false);
  assert.equal(full.takes('Backspace'), true);
  assert.equal(full.takes('v', { ctrlKey: true }), true);

  assert.equal(at('\n'.repeat(lines - 2)).takes('Enter'), true);
  assert.equal(at('\n'.repeat(lines - 1)).takes('Enter'), false);
  assert.equal(at('\n'.repeat(lines - 1)).takes('a'), true);
});

test('shouldLetAMistakeBeCorrected_inATextBeyondTheLimit', () => {
  const box = open(() => letters(limits('riskFactors').characters + 12)).get('riskFactors');
  assert.equal(box.takes('a'), false, 'the text gets no longer');
  box.selectionStart = 2;
  box.selectionEnd = 3;
  assert.equal(box.takes('a'), true, 'a selected letter can be replaced');
});
