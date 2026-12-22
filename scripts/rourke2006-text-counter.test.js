/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
/**
 * The end of a longer remark in the four Rourke 2006 guides was lost without a message: a box with wrap="physical"
 * sent the line breaks of the screen, the next opening of the page kept only 3 or 5 lines, and the next save stored
 * the short text. These tests run the real js/carlosTextCounter.js in a vm on the boxes and the limits that the pages
 * declare, and send each box as a browser does. A real browser is not used here. All texts are made up. Run with:
 *   node --test scripts/rourke2006-text-counter.test.js
 */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const WEBAPP = path.join(__dirname, '..', 'src', 'main', 'webapp');
const SCRIPT = fs.readFileSync(path.join(WEBAPP, 'js', 'carlosTextCounter.js'), 'utf8');
const GUIDES = [1, 2, 3, 4].map((number) => {
  const source = fs.readFileSync(path.join(WEBAPP, 'WEB-INF', 'jsp', 'form', `formrourke2006p${number}.jsp`), 'utf8');
  return {
    name: `guide ${number}`,
    boxes: [...source.matchAll(/<textarea\s([^>]*)>/g)].map(([, tag]) => {
      const attributes = new Map([...tag.matchAll(/(?:^|\s)([\w-]+)="([^"]*)"/g)].map(([, name, value]) => [name, value]));
      return { id: attributes.get('id'), cols: Number(attributes.get('cols')), wrap: attributes.get('wrap') };
    }),
    counters: [...source.matchAll(/new ylib\.widget\.TextCounter\("([^"]+)", (\d+), (\d+)\)/g)]
      .map(([, id, characters, lines]) => ({ id, characters: Number(characters), lines: Number(lines) })),
  };
});

/** Opens a guide with stored texts: its boxes, its counters and the parts of a page that the script uses. */
function open(guide, stored) {
  const boxes = new Map(guide.boxes.map((box) => {
    const listeners = {};
    const text = stored(box.id);
    return [box.id, {
      ...box, value: text, selectionStart: text.length, selectionEnd: text.length,
      parentNode: { insertBefore(counter) { boxes.get(box.id).counter = counter; } },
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
  for (const { id, characters, lines } of guide.counters) {
    vm.runInContext(`new ylib.widget.TextCounter(${JSON.stringify(id)}, ${characters}, ${lines});`, page);
  }
  return boxes;
}

/** What a browser sends for a box: wrap="hard", and "physical" as its old name, adds a line break at each full line. */
function sent(box) {
  if (!['hard', 'physical'].includes(box.wrap)) return box.value;
  return box.value.split('\n').map((line) => line.split(' ').reduce(({ text, length }, word) => {
    if (length && length + 1 + word.length > box.cols) return { text: `${text}\n${word}`, length: word.length };
    return { text: length ? `${text} ${word}` : word, length: length ? length + 1 + word.length : word.length };
  }, { text: '', length: 0 }).text).join('\n');
}

const REMARK = 'FAKE born at 38 weeks, jaundice, phototherapy, hip click left, seen again soon';
const limits = (id) => GUIDES.flatMap((guide) => guide.counters).find((counter) => counter.id === id);
const letters = (count) => 'FAKE remark '.repeat(Math.ceil(count / 12)).slice(0, count);

test('shouldFindABoxForEveryCounter_inTheFourGuides', () => {
  assert.equal(GUIDES.flatMap((guide) => guide.counters).length, 44);
  for (const guide of GUIDES) {
    const boxes = guide.boxes.map((box) => box.id);
    for (const { id } of guide.counters) assert.ok(boxes.includes(id), `${guide.name}: ${id}`);
  }
});

test('shouldSendTheTextAsTyped_withoutTheLineBreaksOfTheScreen', () => {
  for (const guide of GUIDES) {
    for (const [id, box] of open(guide, () => '')) {
      box.value = REMARK;
      box.fire('input');
      assert.equal(sent(box), REMARK, `${guide.name}: ${id}`);
    }
  }
});

test('shouldKeepAStoredText_whenAGuideIsOpenedAndSaved', () => {
  for (const guide of GUIDES) {
    const stored = new Map(guide.counters.map(({ id, characters, lines }) =>
      [id, `${letters(characters + 12)}${'\nFAKE line'.repeat(lines + 2)}`]));
    const boxes = open(guide, (id) => stored.get(id) || '');
    for (const { id } of guide.counters) {
      assert.equal(sent(boxes.get(id)), stored.get(id), `${guide.name}: ${id}`);
    }
  }
});

test('shouldKeepAStoredText_whenItsBoxIsOnlyVisited', () => {
  const stored = REMARK.replaceAll(', ', ',\n');
  for (const guide of GUIDES) {
    const boxes = open(guide, () => stored);
    for (const { id } of guide.counters) {
      const box = boxes.get(id);
      box.fire('focus');
      box.takes('ArrowLeft');
      for (const type of ['keyup', 'change', 'blur']) box.fire(type);
      assert.equal(box.value, stored, `${guide.name}: ${id}`);
    }
  }
});

test('shouldKeepAPasteWhole_whenItIsLongerThanTheLimit', () => {
  const { characters } = limits('c_birthRemarks');
  const box = open(GUIDES[0], () => '').get('c_birthRemarks');
  box.fire('focus');
  box.value = letters(characters + 12);
  box.fire('input');
  assert.equal(box.value, letters(characters + 12));
  assert.equal(box.counter.textContent, 'Chars left: -12');
  assert.equal(box.counter.style.display, '');
});

test('shouldStopTyping_atTheLimit', () => {
  const { characters, lines } = limits('c_birthRemarks');
  const at = (text) => open(GUIDES[0], () => text).get('c_birthRemarks');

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
  const { characters } = limits('c_riskFactors');
  for (const guide of GUIDES) {
    const box = open(guide, () => letters(characters + 12)).get('c_riskFactors');
    assert.equal(box.takes('a'), false, `${guide.name}: the text gets no longer`);
    box.selectionStart = 2;
    box.selectionEnd = 3;
    assert.equal(box.takes('a'), true, `${guide.name}: a selected letter can be replaced`);
  }
});
