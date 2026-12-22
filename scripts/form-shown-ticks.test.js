/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// The original British Columbia pages tell the server which tick boxes they have shown (js/formTicks.js), so that a tick which
// was taken away does not come back from the last saved record (ShownTicks.java).
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const WEB = path.join(__dirname, '..', 'src', 'main', 'webapp');
const numbered = name => [1, 2, 3].map(page => `${name}pg${page}`);
const PAGES = [...['formbcar', 'formbcar2007', 'formbcar2012', 'formbcnewborn', 'formBCNewBorn2008'].flatMap(numbered),
  'formbcbirthsummo', 'formbcbirthsummo2008', 'formPositionHazard'];

/** What the server gets of these controls when the browser collects the answers of a form. */
function sent(controls) {
  let listener;
  vm.runInNewContext(fs.readFileSync(path.join(WEB, 'js', 'formTicks.js'), 'utf8'), {
    document: { addEventListener: (type, called) => { if (type === 'formdata') listener = called; } },
  });
  const elements = controls.map(({ disabled = false, ...control }) => ({ ...control, matches: selector => selector === ':disabled' && disabled }));
  const data = new Map(controls.filter(control => control.checked && !control.disabled).map(control => [control.name, 'on']));
  listener({ target: { elements }, formData: data });
  return Object.fromEntries(data);
}

test('shouldSendTheShownBoxes_whenOneIsEmpty', () => {
  assert.deepEqual(sent([
    { type: 'checkbox', name: 'pg1_yes', checked: true }, { type: 'checkbox', name: 'pg1_no', checked: false },
    { type: 'text', name: 'pg1_text' }, { type: 'submit', name: 'submit' },
  ]), { pg1_yes: 'on', carlosShownTicks: 'pg1_yes,pg1_no' });
});

test('shouldLeaveOutABox_whenItsAbsenceSaysNothing', () => {
  assert.deepEqual(sent([
    { type: 'checkbox', name: 'locked', checked: true, disabled: true }, { type: 'checkbox', name: '', checked: false },
    // The Edinburgh scale is filled in by a script. Before it ran, a saved answer is not selected yet.
    { type: 'radio', name: 'ar2_EPDS10', checked: false },
  ]), { carlosShownTicks: '' });
});

/** The text outside of all comments of one kind. A comment without an end is a fault of the page. */
function without(open, close, source) {
  let kept = '';
  let from = 0;
  for (let start = source.indexOf(open); start >= 0; start = source.indexOf(open, from)) {
    const end = source.indexOf(close, start + open.length);
    assert.ok(end >= 0, `${open} has no end`);
    kept += source.slice(from, start);
    from = end + close.length;
  }
  return kept + source.slice(from);
}

/** The page as the browser reads it: the server removes its own comments first. */
const withoutComments = source => without('<!--', '-->', without('<%--', '--%>', source));

for (const page of PAGES) {
  const source = withoutComments(fs.readFileSync(path.join(WEB, 'WEB-INF', 'jsp', 'form', `${page}.jsp`), 'utf8'));

  test(`shouldLoadTheListOfShownTicks_onPage ${page}`, () => {
    assert.equal(source.match(/<script type="text\/javascript" src="[^"]*\/js\/formTicks\.js"><\/script>/g)?.length, 1);
  });

  // A box that hides its saved answer would now lose it at the next save.
  test(`shouldShowTheSavedAnswerOfEachBox_onPage ${page}`, () => {
    const boxes = [...source.matchAll(/<input\b((?:<%[\s\S]*?%>|<fmt:[^>]*\/>|[^>])*)>/gi)].map(tag => tag[1])
      .filter(tag => /\btype\s*=\s*["']?(\w+)/i.exec(tag)?.[1].toLowerCase() === 'checkbox'); // the first one counts, as in a browser
    assert.ok(boxes.length > 0);
    for (const box of boxes) {
      const name = /\bname\s*=\s*["']([^"']*)["']/i.exec(box)?.[1];
      assert.match(name, /^[A-Za-z0-9_]+$/);
      assert.deepEqual([...new Set([...box.matchAll(/getProperty\(\s*"([^"]*)"/g)].map(read => read[1]))], [name]);
    }
  });
}
