/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const test = require('node:test');
const vm = require('node:vm');

// The note editor offers the choices of a template, "<option1|option2>", on a click and on
// Tab/Enter. The same signs are ordinary clinical text ("LDL <2.0", "eGFR >30"), and a choice
// rewrites the note without an undo step, so it may act on a real choice list only.

const page = fs.readFileSync('src/main/webapp/WEB-INF/jsp/casemgmt/newEncounterLayout.js.jsp', 'utf8');
const start = page.indexOf('var smartTmplVM = {');
const end = page.indexOf('* Template Shortcut Feature', start);
assert.ok(start >= 0 && end > start, 'the smart template block is in the page script');
const source = page.slice(start, page.lastIndexOf('/**', end));

/** The note's textarea, with the parts of it the handlers use. */
function noteEditor(text) {
  const handlers = {};
  const note = {
    value: text, selectionStart: 0, selectionEnd: 0,
    addEventListener(type, handler) { handlers[type] = handler; },
    removeEventListener(type) { delete handlers[type]; },
    setSelectionRange(from, to) { this.selectionStart = from; this.selectionEnd = to; },
  };
  const context = {};
  vm.runInNewContext(`${source}\nthis.smartTmpl = smartTmpl;`, context);
  context.smartTmpl.init(note);
  return {
    note,
    /** Clicks in the middle of a word, as a mouse does: the caret goes there, then the click arrives. */
    click(word) {
      const at = note.value.indexOf(word);
      assert.ok(at >= 0, `"${word}" is in the note`);
      note.setSelectionRange(at + 1, at + 1);
      handlers.click({ target: note });
      return note.value;
    },
    /** Presses a key; answers whether the editor kept it for itself. */
    press(key) {
      let taken = false;
      handlers.keydown({ target: note, key, preventDefault() { taken = true; } });
      return taken;
    },
    highlighted: () => note.value.substring(note.selectionStart, note.selectionEnd),
    highlight(words) {
      const at = note.value.indexOf(words);
      assert.ok(at >= 0, `"${words}" is in the note`);
      note.setSelectionRange(at, at + words.length);
    },
  };
}

const CLINICAL_TEXT = [
  ['two comparisons on one line', 'Aim A1c <7, call me if BG >15.', 'call'],
  ['two comparisons lines apart', 'LDL target <2.0 mmol/L.\nContinue statin.\neGFR >60.', 'statin'],
  ['separators between comparisons', 'BP <140 | on ramipril 5 mg | K 5.9 repeat today | eGFR >30', 'ramipril'],
  ['separators and spaced signs', 'BP < 140 | on ramipril 5 mg | eGFR > 30', 'ramipril'],
  ['separators and a comparison with a word', 'Hb <100 | iron started | ferritin > target', 'iron'],
  ['or-equal signs', 'BP <=140 | on ramipril 5 mg | eGFR >= 30', 'ramipril'],
  ['a decimal without a leading zero', 'troponin <.04 | ECG normal | CRP >.5', 'ECG'],
  ['an arrow', 'K <3.5 | hold HCTZ | ramipril 5 -> 10 mg', 'hold'],
  ['a tight arrow', 'K <3.5 | hold HCTZ->recheck Monday', 'hold'],
  ['signs against the words', 'K<3.5 | repeat today | Cr>ULN', 'repeat'],
  ['a space after the second sign, not before it',
    'BP <140 | on ramipril 5 mg | K 5.9 repeat today | eGFR> 30', 'ramipril'],
  ['close separators and a space after the second sign', 'K <3.5|on KCl|Cr> 100', 'KCl'],
  ['a unit after the limit', 'Wt <50 kg | thin | intake> 1200 kcal', 'thin'],
  ['a word after the second sign', 'INR <2 | hold warfarin> recheck Monday', 'hold'],
  ['no spaces at all', 'K<3.5|Cr>ULN', 'Cr'],
  ['separators lines apart', 'BP <140 | home readings\nK 5.9 | repeat today\nplan> see below', 'repeat'],
];

for (const [name, text, word] of CLINICAL_TEXT) {
  test(`a click leaves the note alone: ${name}`, () => {
    assert.equal(noteEditor(text).click(word), text);
  });
  test(`Tab finds no choice and stays an ordinary key: ${name}`, () => {
    const editor = noteEditor(text);
    assert.equal(editor.press('Tab'), false);
    assert.equal(editor.highlighted(), '');
  });
}

test('Enter on a highlighted passage between separators replaces nothing else', () => {
  const text = 'BP <140 | on ramipril 5 mg | eGFR >30';
  const editor = noteEditor(text);
  editor.highlight(' on ramipril 5 mg ');
  assert.equal(editor.press('Enter'), false, 'the browser handles the key');
  assert.equal(editor.note.value, text);
});

const CHOICES = [
  ['Chest: <clear|crackles|wheeze> today', 'crackles', 'Chest: crackles today'],
  ['Chest: <clear | crackles | wheeze>', 'clear', 'Chest: clear '],
  ['Chest: < clear | wheeze > today', 'wheeze', 'Chest:  wheeze  today'],
  ['Take <1|2|3> tablets', '2', 'Take 2 tablets'],
  ['BP <sitting|standing> 120/80', 'standing', 'BP standing 120/80'],
  ['<Rh+|Rh-> on file', 'Rh+', 'Rh+ on file'],
  ['Give <5|10>mg', '10', 'Give 10mg'],
  ['Take <1|2> 500 mg tablets', '2', 'Take 2 500 mg tablets'],
  ['Recheck in <1 week|2 weeks|a month> or sooner', 'month', 'Recheck in a month or sooner'],
  ['Ankle reflexes <0|trace|1+> both sides', 'trace', 'Ankle reflexes trace both sides'],
  ['LDL <2.0. Lungs <clear|wheeze>, eGFR >60', 'wheeze', 'LDL <2.0. Lungs wheeze, eGFR >60'],
];
for (const [text, word, chosen] of CHOICES) {
  test(`a click picks an option of a template: ${text}`, () => {
    assert.equal(noteEditor(text).click(word), chosen);
  });
}

test('Tab passes a comparison, walks the options of the template and Enter picks one', () => {
  const editor = noteEditor('LDL <2.0. Lungs <clear|crackles|wheeze> today, eGFR >60.');
  assert.equal(editor.press('Tab'), true);
  assert.equal(editor.highlighted(), 'clear');
  editor.press('Tab');
  assert.equal(editor.highlighted(), 'crackles');
  editor.press('Tab');
  assert.equal(editor.highlighted(), 'wheeze');
  editor.press('Tab');
  assert.equal(editor.highlighted(), 'clear', 'after the last option Tab starts again');
  editor.press('Tab');
  assert.equal(editor.press('Enter'), true);
  assert.equal(editor.note.value, 'LDL <2.0. Lungs crackles today, eGFR >60.');
});

test('Tab goes to the question mark or the choice, whichever comes first', () => {
  const editor = noteEditor('Pain? Lungs <clear|wheeze>');
  editor.press('Tab');
  assert.equal(editor.highlighted(), '?');
  editor.press('Tab');
  assert.equal(editor.highlighted(), 'clear');
});

test('a click outside the signs, or with only one of them, changes nothing', () => {
  for (const [text, word] of [['Lungs <clear|wheeze> today', 'today'], ['Lungs <clear|wheeze> today', 'Lungs'],
    ['LDL <2.0 | statin', 'statin'], ['eGFR >60 | statin', 'statin']]) {
    assert.equal(noteEditor(text).click(word), text);
  }
});
