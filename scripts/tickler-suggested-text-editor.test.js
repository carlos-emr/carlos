/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const ROOT = path.join(__dirname, '..');
const jsp = fs.readFileSync(path.join(ROOT, 'src/main/webapp/WEB-INF/jsp/tickler/ticklerSuggestedText.jsp'), 'utf8');
const script = fs.readFileSync(path.join(ROOT, 'src/main/webapp/js/tickler/ticklerSuggestedText.js'), 'utf8');
const assembler = fs.readFileSync(
  path.join(ROOT, 'src/main/java/io/github/carlos_emr/carlos/tickler/pageUtil/TicklerSuggestedTextViewModelAssembler.java'),
  'utf8',
);
const emptyValue = jsp.match(/<option value="([^"]*)"><\/option>/)[1];
const option = (value, text = value) => ({ value, text, className: 'existing-style', selected: true });

function editor(value = '  Follow up <tomorrow>  ') {
  const select = () => ({
    options: [option(emptyValue, '')],
    selectedIndex: 0,
    add(item) { this.options.push(item); },
    remove(index) { this.options.splice(index, 1); },
  });
  const lists = { activeText: select(), inactiveText: select() };
  const input = { value, focused: false, focus() { this.focused = true; } };
  const starters = new Map();
  const clickHandlers = new Map();
  const context = {
    document: {
      getElementsByName: name => [lists[name]],
      getElementById: () => input,
      createElement: () => option('', ''),
    },
    carlosPage: {
      start(name, fn) { starters.set(name, fn); },
      on(type, map) {
        if (type === 'click') {
          for (const [name, fn] of Object.entries(map)) clickHandlers.set(name, fn);
        }
      },
    },
  };
  vm.createContext(context);
  const instrumented = script.replace(/\}\(\)\);\s*$/, 'globalThis.__addToList = addToList;\n}());\n');
  assert.notEqual(instrumented, script, 'expected IIFE terminator to expose addToList for direct list coverage');
  vm.runInContext(instrumented, context);
  assert.ok(starters.has('tickler.suggestedText'), 'ticklerSuggestedText.js must register tickler.suggestedText');
  starters.get('tickler.suggestedText')({ dataset: { settings: JSON.stringify({ emptyText: 'Empty' }) } });
  return {
    addSuggestion: () => clickHandlers.get('tickler.addSuggestion')(),
    addToList: (list, id) => context.__addToList(list, id),
    moveToInactive: () => clickHandlers.get('tickler.moveToInactive')(),
    moveToActive: () => clickHandlers.get('tickler.moveToActive')(),
    lists,
    input,
  };
}

test('ticklerSuggestedText.jsp delegates editor actions to ticklerSuggestedText.js and assembler emptyText', () => {
  assert.ok(jsp.includes('/js/carlosPage.js'));
  assert.ok(jsp.includes('/js/tickler/ticklerSuggestedText.js'));
  assert.ok(jsp.includes('data-start="tickler.suggestedText"'));
  assert.match(jsp, /data-settings="\$\{carlos:forJsonAttribute\(page\.settings\)\}"/);
  for (const action of ['tickler.addSuggestion', 'tickler.moveToInactive', 'tickler.moveToActive']) {
    assert.ok(jsp.includes(`data-on-click="${action}"`), `missing ${action}`);
  }
  assert.ok(jsp.includes('data-on-keydown="tickler.addOnEnter"'));
  assert.ok(jsp.includes('data-on-submit="tickler.selectAllSuggestions"'));
  assert.ok(assembler.includes('LocaleUtils.getMessage(locale, "encounter.oscarConsultationRequest.AttachDocPopup.empty")'));
});

for (const list of ['activeText', 'inactiveText']) {
  test(`the first suggestion in an empty ${list} retains its exact text and removes the placeholder`, () => {
    const { addSuggestion, addToList, lists, input } = editor();
    if (list === 'activeText') addSuggestion();
    else addToList(list, 'newTextSuggest');
    assert.equal(lists[list].options.length, 1);
    assert.equal(lists[list].options[0].value, 'text:  Follow up <tomorrow>  ');
    assert.equal(lists[list].options[0].text, '  Follow up <tomorrow>  ');
    assert.equal(input.value, '');
  });
}

for (const value of ['', ' \t ']) {
  test(`blank text ${JSON.stringify(value)} does not replace the empty-list placeholder`, () => {
    const { addSuggestion, lists, input } = editor(value);
    addSuggestion();
    assert.deepEqual(lists.activeText.options.map(x => x.value), ['']);
    assert.equal(input.value, value);
    assert.equal(input.focused, true);
  });
}

test('moving the only real suggestion leaves a placeholder and preserves the destination value', () => {
  const { moveToInactive, lists } = editor();
  lists.activeText.options = [option('11', 'Existing suggestion')];
  moveToInactive();
  assert.deepEqual(lists.activeText.options.map(x => x.value), ['']);
  assert.equal(lists.activeText.options[0].text, 'Empty');
  assert.deepEqual(lists.inactiveText.options.map(x => x.value), ['11']);
  assert.equal(lists.inactiveText.options[0].text, 'Existing suggestion');
  assert.equal(lists.inactiveText.options[0].className, 'existing-style');
});

test('literal zero survives another addition and moves independently of the empty placeholder', () => {
  const { addSuggestion, moveToInactive, lists, input } = editor('0');
  addSuggestion();
  input.value = 'Another suggestion';
  addSuggestion();
  assert.deepEqual(lists.activeText.options.map(x => x.value), ['text:0', 'text:Another suggestion']);
  lists.activeText.options[0].selected = true;
  lists.activeText.options[1].selected = false;
  moveToInactive();
  assert.deepEqual(lists.activeText.options.map(x => x.value), ['text:Another suggestion']);
  assert.deepEqual(lists.inactiveText.options.map(x => x.value), ['text:0']);
  assert.equal(lists.inactiveText.options[0].text, '0');
});
