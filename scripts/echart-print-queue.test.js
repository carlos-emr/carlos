/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/newCaseManagementView.js'), 'utf8');
function functions(from, to) {
  const start = source.indexOf(`function ${from}(`);
  const end = source.indexOf(`function ${to}(`, start + 1);
  assert.ok(start >= 0 && end > start);
  return source.slice(start, end);
}
function setup(queue, maxNcId = 0) {
  const elements = {notes2print: {value: queue}, printStartDate: {value: '01-Oct-2026'},
    printEndDate: {value: '03-Oct-2026'}, printopDates: {checked: true},
    printopAll: {checked: true}, printopSelected: {checked: false}};
  for (const section of ['CPP', 'Rx', 'Labs', 'Preventions', 'Allergies']) {
    elements[`print${section}`] = {value: 'true'};
    elements[`imgPrint${section}`] = {src: 'green'};
  }
  for (const id of ['11', '12']) elements[`print${id}`] = {id: `print${id}`, src: 'green'};
  const buttonIcon = {src: 'green'};
  elements.print12 = {id: 'print12', tagName: 'BUTTON', pressed: 'true',
    querySelector: () => buttonIcon, setAttribute(name, value) { this.pressed = value; }};
  const context = vm.createContext({ctx: '/carlos', maxNcId,
    $: id => typeof id === 'string' ? elements[id] || null : id,
    $F: id => elements[id].value,
    Event: {stop() {}},
    document: {querySelectorAll: selector => {
      assert.equal(selector, '#encMainDiv img[id^="print"], #encMainDiv button[id^="print"]');
      return [elements.print11, elements.print12];
    }},
  });
  vm.runInContext(functions('printInfo', 'togglePrint')
    + functions('removePrintQueue', 'printDateRange')
    + functions('clearAll', 'printAll'), context);
  return {context, elements};
}
test('Clear empties explicit queued IDs even when paging bookkeeping is exhausted', () => {
  const {context, elements} = setup('11,12');
  context.clearAll({});
  assert.equal(elements.notes2print.value, '');
  assert.equal(elements.print11.src, '/carlos/encounter/graphics/printer.png');
  assert.equal(elements.print12.querySelector('img').src, '/carlos/encounter/graphics/printer.png');
  assert.equal(elements.print12.pressed, 'false');
});
test('Clear removes ALL_NOTES and resets every section, date and scope', () => {
  const {context, elements} = setup('ALL_NOTES');
  context.clearAll({});
  assert.equal(elements.notes2print.value, '');
  for (const section of ['CPP', 'Rx', 'Labs', 'Preventions', 'Allergies']) {
    assert.equal(elements[`print${section}`].value, 'false');
    assert.equal(elements[`imgPrint${section}`].src, '/carlos/encounter/graphics/printer.png');
  }
  assert.equal(elements.printStartDate.value, '');
  assert.equal(elements.printEndDate.value, '');
  assert.equal(elements.printopDates.checked, false);
  assert.equal(elements.printopAll.checked, false);
  assert.equal(elements.printopSelected.checked, true);
});
test('a print dialog section button toggles its flag, its icon and aria-pressed', () => {
  const {context, elements} = setup('');
  const icon = {src: '/carlos/encounter/graphics/printer.png'};
  elements.printRx.value = 'false';
  elements.imgPrintRx = {id: 'imgPrintRx', tagName: 'BUTTON', pressed: 'false',
    querySelector: selector => (assert.equal(selector, 'img'), icon),
    setAttribute(name, value) { assert.equal(name, 'aria-pressed'); this.pressed = value; }};
  assert.equal(context.printInfo(elements.imgPrintRx, 'printRx'), false);
  assert.equal(elements.printRx.value, 'true');
  assert.equal(icon.src, '/carlos/encounter/graphics/printerGreen.png');
  assert.equal(elements.imgPrintRx.pressed, 'true');
  context.printInfo('imgPrintRx', 'printRx');
  assert.equal(elements.printRx.value, 'false');
  assert.equal(icon.src, '/carlos/encounter/graphics/printer.png');
  assert.equal(elements.imgPrintRx.pressed, 'false');
});
test('a section whose button the reader may not see still has its flag cleared', () => {
  const {context, elements} = setup('');
  delete elements.imgPrintLabs;
  context.clearAll({});
  assert.equal(elements.printLabs.value, 'false');
});
test('paging retains loaded container IDs through an empty final batch and resets on a fresh chart', () => {
  const context = vm.createContext({maxNcId: 9});
  const batch = (offset, maxId) => require('./lib/chart-notes-test').loadBatch(context, offset, maxId);
  batch(20, 2020);
  assert.equal(context.maxNcId, 2020);
  batch(40, 0);
  assert.equal(context.maxNcId, 2020);
  batch(0, 3);
  assert.equal(context.maxNcId, 3);
});

test('an appended batch initializes an absent or invalid container bound', () => {
  for (const state of [{}, {maxNcId: undefined}, {maxNcId: NaN}, {maxNcId: Infinity}]) {
    const context = vm.createContext(state);
    require('./lib/chart-notes-test').loadBatch(context, 20, 201);
    assert.equal(context.maxNcId, 201);
  }
});

for (const [start, end, expected] of [['03-janv-2026', '04-janv-2026', true],
  ['04-janv-2026', '03-janv-2026', false], ['invalid', '03-janv-2026', false],
  ['03-Jan-2026', '04-Jan-2026', true]]) {
  test(`date range uses the calendar locale and preserves Today compatibility: ${start} / ${end}`, () => {
    const {context, elements} = setup('');
    for (const id of ['printStartDate', 'printEndDate']) {
      elements[id]._flatpickr = {l10n: {months: {shorthand:
        ['janv', 'févr', 'mars', 'avr', 'mai', 'juin', 'juil', 'août', 'sept', 'oct', 'nov', 'déc']}}};
    }
    elements.printStartDate.value = start;
    elements.printEndDate.value = end;
    const alerts = [];
    context.alert = value => alerts.push(value);
    context.printDateMsg = 'invalid';
    context.printDateOrderMsg = 'reversed';
    vm.runInContext(functions('printDateRange', 'printSetup'), context);
    assert.equal(context.printDateRange(), expected);
    assert.equal(alerts.length, expected ? 0 : 1);
  });
}

test('date range queues notes whose observation dates use the chart locale', () => {
  const {context, elements} = setup('', 1);
  for (const id of ['printStartDate', 'printEndDate']) {
    elements[id].value = '15-juin-2021';
    elements[id]._flatpickr = {l10n: {months: {shorthand:
      ['janv', 'févr', 'mars', 'avr', 'mai', 'juin', 'juil', 'août', 'sept', 'oct', 'nov', 'déc']}}};
  }
  elements.nc1 = {down: () => ({id: 'n11'})};
  elements.obs11 = {innerHTML: '15-juin-2021 12:00'};
  const queued = [];
  context.noteIsQeued = () => -1;
  context.addPrintQueue = id => queued.push(id);
  context.alert = () => assert.fail('A valid French range must not alert');
  vm.runInContext(functions('printDateRange', 'printSetup'), context);
  assert.equal(context.printDateRange(), true);
  assert.deepEqual(queued, ['11']);
});

for (const [kind, observationDate, expected] of [
  ['with a date typed without its time', {value: ' 02-Oct-2026 '}, ['0-open']],
  ['outside the range', {value: '04-Oct-2026 09:30'}, []],
  ['without a field for its date', null, []],
]) {
  test(`date range and an open note ${kind}`, () => {
    const {context, elements} = setup('', 2);
    elements.nc2 = {down: () => ({id: 'n0-open'})};
    elements['print0-open'] = {id: 'print0-open'};
    elements.observationDate = observationDate;
    const queued = [];
    context.noteIsQeued = () => -1;
    context.addPrintQueue = id => queued.push(id);
    context.alert = () => assert.fail('A valid range must not alert');
    vm.runInContext(functions('printDateRange', 'printSetup'), context);
    assert.equal(context.printDateRange(), true);
    assert.deepEqual(queued, expected);
  });
}

test('Today formats the server day through both localized calendars', () => {
  const {context, elements} = setup('');
  elements.serverDate = {value: 'irrelevant localized server text', dataset: {printDate: '2026-01-03'}};
  const calls = [];
  for (const id of ['printStartDate', 'printEndDate']) {
    elements[id]._flatpickr = {setDate: (...args) => calls.push([id, ...args])};
  }
  let printed = false;
  context.printNotes = () => { printed = true; };
  vm.runInContext(functions('printToday', 'clearAll'), context);
  context.printToday({});
  assert.deepEqual(calls, [['printStartDate', '2026-01-03', false, 'Y-m-d'],
    ['printEndDate', '2026-01-03', false, 'Y-m-d']]);
  assert.equal(elements.printopDates.checked, true);
  assert.equal(printed, true);
});

for (const previousTarget of [null, 'existing-editor-target']) {
  test(`printing uses a separate context and restores the form target ${previousTarget}`, () => {
    const {context, elements} = setup('11');
    elements.printopDates.checked = false;
    elements.printopAll.checked = false;
    let target = previousTarget;
    let action = '/carlos/CaseManagementEntrySave';
    const submissions = [];
    const timers = [];
    const form = {
      pStartDate: {}, pEndDate: {}, pType: {},
      getAttribute: name => (name === 'action' ? action : target),
      setAttribute(name, value) {
        if (name === 'action') { action = value; return; }
        assert.equal(name, 'target');
        target = value;
      },
      removeAttribute(name) { assert.equal(name, 'target'); target = null; },
      submit() { submissions.push({target, action, release: context.needToReleaseLock}); },
    };
    context.document.forms = {caseManagementEntryForm: form};
    context.ctx = '/carlos';
    context.needToReleaseLock = true;
    context.setTimeout = callback => timers.push(callback);
    vm.runInContext(functions('printNotes', 'printToday'), context);
    for (let print = 0; print < 3; print++) {
      assert.equal(context.printNotes(), false);
      assert.equal(target, previousTarget);
      assert.equal(action, '/carlos/CaseManagementEntrySave', 'The next save must not go to the print');
    }
    for (const timer of timers) timer();
    assert.deepEqual(submissions, Array(3).fill({target: '_blank', action: '/carlos/CaseManagementEntryPrint', release: true}));
    assert.equal(context.needToReleaseLock, true, 'Printing must retain normal navigation lock release');
  });
}

test('a failed print submission restores the form without changing an existing lock-release suppression', () => {
  const {context, elements} = setup('11');
  elements.printopDates.checked = false;
  elements.printopAll.checked = false;
  let target = 'existing-editor-target';
  let action = '/carlos/CaseManagementEntrySave';
  context.document.forms = {caseManagementEntryForm: {
    pStartDate: {}, pEndDate: {}, pType: {},
    getAttribute: name => (name === 'action' ? action : target),
    setAttribute(name, value) { if (name === 'action') action = value; else target = value; },
    removeAttribute() { target = null; },
    submit() { throw new Error('Submission failed'); },
  }};
  context.ctx = '/carlos';
  context.needToReleaseLock = false;
  vm.runInContext(functions('printNotes', 'printToday'), context);
  assert.throws(() => context.printNotes(), /Submission failed/);
  assert.equal(target, 'existing-editor-target');
  assert.equal(action, '/carlos/CaseManagementEntrySave');
  assert.equal(context.needToReleaseLock, false);
});
