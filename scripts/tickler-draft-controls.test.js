/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const ROOT = path.join(__dirname, '..');
const add = fs.readFileSync(path.join(ROOT, 'src/main/webapp/WEB-INF/jsp/tickler/ticklerAdd.jsp'), 'utf8');
const addJs = fs.readFileSync(path.join(ROOT, 'src/main/webapp/js/tickler/ticklerAdd.js'), 'utf8');
const addAssembler = fs.readFileSync(
  path.join(ROOT, 'src/main/java/io/github/carlos_emr/carlos/tickler/pageUtil/TicklerAddViewModelAssembler.java'), 'utf8',
);

test('draft POST fields cannot shadow visible date and priority controls', () => {
  assert.equal([...add.matchAll(/<(?:input|select)\b[^>]*\bname="xml_appointment_date"/g)].length, 1);
  assert.equal([...add.matchAll(/<(?:input|select)\b[^>]*\bname="priority"/g)].length, 1);
  assert.match(add, /name="ticklerDraftDate"/);
  assert.match(add, /name="ticklerDraftPriority"/);
});

test('Add priority values remain stable across translated draft round trips', () => {
  for (const value of ['High', 'Normal', 'Low']) assert.match(add, new RegExp('<option value="' + value + '"'));
  assert.ok(addAssembler.includes('List.of("High", "Normal", "Low")'));
  assert.doesNotMatch(add, /<option value="<carlos:encode value='<%= oscarBundle\.getString\("tickler\.ticklerMain\.priority/);
});

function loadTicklerAdd(settings, documentOverrides, windowOverrides = {}) {
  const starters = new Map();
  const handlers = { submit: new Map(), change: new Map(), click: new Map() };
  const noop = () => {};
  const context = {
    window: { addEventListener: noop, focus: noop, close: noop, location: { href: '' }, ...windowOverrides },
    document: {
      activeElement: null,
      body: { clientHeight: 400 },
      documentElement: {},
      getElementById: () => null,
      querySelector: () => null,
      querySelectorAll: () => [],
      createElement: tag => ({ tag, value: '', textContent: '', style: {}, options: [], children: [] }),
      ...documentOverrides,
    },
    carlosPage: {
      opener: () => null,
      start(name, fn) { starters.set(name, fn); },
      on(type, map) {
        if (!handlers[type]) handlers[type] = new Map();
        for (const [name, fn] of Object.entries(map)) handlers[type].set(name, fn);
      },
    },
    console: { error: noop, warn: noop },
    setTimeout,
    clearTimeout,
  };
  vm.createContext(context);
  vm.runInContext(addJs, context);
  assert.ok(starters.has('tickler.add'), 'ticklerAdd.js must register tickler.add');
  starters.get('tickler.add')({ dataset: { settings: JSON.stringify(settings) } });
  return { handlers, context };
}

const fieldNames = ['ticklerMessage', 'xml_appointment_date', 'priority'];
const hiddenNames = ['ticklerMessage', 'ticklerDraftDate', 'ticklerDraftPriority'];

function searchForms(missingSource, missingDestination) {
  const source = Object.fromEntries(fieldNames.map((name, index) => [name, {
    value: ['Draft "quoted" & café\nsecond line', '2031-01-31', 'High'][index],
  }]));
  const destination = Object.fromEntries(hiddenNames.map(name => [name, { value: 'stale ' + name }]));
  if (missingSource) delete source[missingSource];
  if (missingDestination) delete destination[missingDestination];
  const messages = [];
  const { handlers, context } = loadTicklerAdd(
    { messages: { draftSearchUnavailable: 'Keep the draft before reloading' } },
    {
      forms: {
        namedItem: name => name === 'serviceform' ? { elements: { namedItem: field => source[field] } } : null,
      },
    },
  );
  context.CarlosTicklerValidation = { show: message => messages.push(message) };
  const submit = () => {
    const event = { prevented: false, preventDefault() { this.prevented = true; } };
    handlers.submit.get('tickler.preparePatientSearch')(
      { elements: { namedItem: name => destination[name] } },
      event,
    );
    return !event.prevented;
  };
  return { source, destination, messages, submit };
}

test('native patient search copies the complete visible draft exactly before permitting submission', () => {
  const f = searchForms();
  assert.equal(f.submit(), true);
  assert.deepEqual(hiddenNames.map(name => f.destination[name].value), fieldNames.map(name => f.source[name].value));
  assert.deepEqual(f.messages, []);
  assert.match(add, /data-on-submit="tickler\.preparePatientSearch"/);
  assert.ok(add.includes('/js/tickler/ticklerAdd.js'));
});

for (const [kind, names] of [['source', fieldNames], ['destination', hiddenNames]]) {
  for (const name of names) {
    test(`missing ${kind} ${name} prevents search, preserves every control and gives visible guidance`, () => {
      const f = searchForms(kind === 'source' ? name : undefined, kind === 'destination' ? name : undefined);
      const before = JSON.stringify([f.source, f.destination]);
      assert.equal(f.submit(), false);
      assert.equal(JSON.stringify([f.source, f.destination]), before);
      assert.deepEqual(f.messages, ['Keep the draft before reloading']);
    });
  }
}

function makeSelect(initialValue = '') {
  return {
    value: initialValue,
    options: [],
    replaceChildren(...nodes) {
      this.options = [...nodes];
      this.value = nodes.length ? nodes[0].value : '';
    },
    appendChild(node) {
      this.options.push(node);
      if (node.selected) this.value = node.value;
    },
  };
}

function recipientForm({ value = '100', disabled = true, showPreferenceOption = false, taskTo = '', taskToNameBinValue = '' } = {}) {
  const taskToEl = { value, disabled };
  const listeners = {};
  const assignee = makeSelect('100');
  const form = {
    task_assigned_to: assignee,
    addEventListener: (name, listener) => { listeners[name] = listener; },
  };
  const siteSelect = {
    value: 'none',
    form,
    style: {},
    options: [{ value: 'none', style: { backgroundColor: 'white' } }],
    selectedIndex: 0,
    appendChild(node) {
      this.options.push(node);
      if (node.selected) {
        this.value = node.value;
        this.selectedIndex = this.options.length - 1;
      }
    },
  };
  const searchForm = {
    keyword: { focus() {}, select() {} },
    elements: { taskTo: taskToEl },
  };
  const { handlers } = loadTicklerAdd(
    {
      multisitesEnabled: true,
      hasSavedPreference: false,
      showPreferenceOption,
      taskTo,
      taskToNameBinValue,
      sites: [
        { name: 'Alpha', providers: [{ providerNo: '100', lastName: 'A', firstName: 'A' }] },
        { name: 'Beta', providers: [{ providerNo: '200', lastName: 'B', firstName: 'B' }] },
      ],
      messages: { selectPreference: 'Preference' },
    },
    {
      forms: { namedItem: name => name === 'ADDAPPT' ? searchForm : null },
      serviceform: form,
      getElementById: id => id === 'site' ? siteSelect : null,
      createElement: () => ({ value: '', textContent: '', selected: false, style: { backgroundColor: 'white' } }),
    },
  );
  const clinic = { value: 'Beta', form, style: {}, options: [{ style: { backgroundColor: 'white' } }], selectedIndex: 0 };
  return {
    taskTo: taskToEl,
    assignee,
    change: () => handlers.change.get('tickler.changeSite')(clinic),
    choose: next => {
      assignee.value = next;
      listeners.change({ target: { name: 'task_assigned_to', value: next } });
    },
  };
}

test('initial clinic rendering leaves automatic MRP transport disabled', () => {
  const f = recipientForm();
  assert.equal(f.taskTo.disabled, true);
});

test('a user clinic change transports the cleared recipient instead of a stale deliberate provider', () => {
  const f = recipientForm();
  f.choose('100');
  f.change();
  assert.equal(f.assignee.value, '');
  assert.deepEqual(f.taskTo, { value: '', disabled: false });
  assert.match(add, /data-on-change="tickler\.changeSite"/);
});

test('a deliberate recipient after changing clinics replaces the transported clear', () => {
  const f = recipientForm();
  f.choose('100');
  f.change();
  f.choose('200');
  assert.deepEqual(f.taskTo, { value: '200', disabled: false });
});

test('rendering a restored deliberate recipient does not clear its transport', () => {
  const f = recipientForm({
    value: '200',
    disabled: false,
    showPreferenceOption: true,
    taskTo: '200',
    taskToNameBinValue: 'B, B',
  });
  assert.deepEqual(f.taskTo, { value: '200', disabled: false });
});
