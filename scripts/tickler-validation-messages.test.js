/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const check = require('./tickler-validation-messages-playwright-checks');

const root = path.join(__dirname, '..');
const jspDir = path.join(root, 'src/main/webapp/WEB-INF/jsp/tickler');
const jsDir = path.join(root, 'src/main/webapp/js/tickler');
const javaDir = path.join(root, 'src/main/java/io/github/carlos_emr/carlos/tickler/pageUtil');
const pages = [
  {
    name: 'ticklerAdd.jsp',
    scriptName: 'ticklerAdd.js',
    startName: 'tickler.add',
    actionName: 'tickler.save',
    viewModelName: 'TicklerAddViewModel.java',
    assemblerName: 'TicklerAddViewModelAssembler.java',
  },
  {
    name: 'ticklerEdit.jsp',
    scriptName: 'ticklerEdit.js',
    startName: 'tickler.edit',
    actionName: 'tickler.update',
    viewModelName: 'TicklerEditViewModel.java',
    assemblerName: 'TicklerEditViewModelAssembler.java',
  },
].map(meta => ({
  ...meta,
  source: fs.readFileSync(path.join(jspDir, meta.name), 'utf8'),
  script: fs.readFileSync(path.join(jsDir, meta.scriptName), 'utf8'),
  viewModel: fs.readFileSync(path.join(javaDir, meta.viewModelName), 'utf8'),
  assembler: fs.readFileSync(path.join(javaDir, meta.assemblerName), 'utf8'),
}));
const shared = fs.readFileSync(path.join(root, 'src/main/webapp/share/javascript/tickler-validation.js'), 'utf8');
const bundle = fs.readFileSync(path.join(root, 'src/main/resources/oscarResources_en.properties'), 'utf8');

function setup(page, multisite = false) {
  const error = { children: [], style: { display: 'none' }, appendChild(line) { this.children.push(line); } };
  Object.defineProperty(error, 'textContent', {
    get() { return this.children.map(c => c.textContent).join(''); },
    set(value) { assert.equal(value, ''); this.children = []; },
  });
  const noop = () => {};
  const form = {
    demographic_no: { value: '1' },
    xml_appointment_date: { value: '' },
    task_assigned_to: { options: [{}], value: '999998' },
    submits: 0,
    submit() { this.submits += 1; },
    addEventListener: noop,
  };
  const iframe = { id: '', name: '', style: {}, addEventListener: noop, removeEventListener: noop };
  const starters = new Map();
  const handlers = { click: new Map(), submit: new Map() };
  const context = vm.createContext({
    window: { addEventListener: noop, focus: noop, close: noop, location: { href: '' } },
    document: {
      activeElement: null,
      body: { clientHeight: 400, appendChild: noop },
      documentElement: {},
      serviceform: form,
      forms: { namedItem: () => null },
      getElementById: id => id === 'error' ? error : id.endsWith('Frame') ? iframe : null,
      querySelector: () => null,
      querySelectorAll: () => [],
      createElement: tag => tag === 'iframe'
        ? iframe
        : (assert.equal(tag, 'div'), { textContent: '', className: '' }),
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
    setTimeout: () => 1,
    clearTimeout: noop,
  });
  vm.runInContext(shared, context);
  vm.runInContext(page.script, context);
  assert.ok(starters.has(page.startName), `${page.scriptName} must register ${page.startName}`);
  starters.get(page.startName)({
    dataset: {
      settings: JSON.stringify({
        addUrl: '/carlos/tickler/DbTicklerAdd',
        writeAndAddUrl: '/carlos/tickler/DbTicklerAdd?writeToEncounter=true',
        broadcastDemoNo: '1',
        multisitesEnabled: multisite,
        messages: {
          draftSearchUnavailable: 'tickler.draft.searchUnavailable',
          msgInvalidDemographic: 'tickler.ticklerAdd.msgInvalidDemographic',
          msgMissingDate: 'tickler.ticklerAdd.msgMissingDate',
          msgMustAssignProvider: 'tickler.ticklerAdd.msgMustAssignProvider',
          recipientRequired: 'tickler.recipient.required',
          permissionDenied: 'tickler.permission.denied',
          attachmentsError: 'tickler.ticklerEdit.attachments.error',
          staleError: 'tickler.ticklerEdit.stale.error',
        },
      }),
    },
  });
  return {
    context,
    error,
    form,
    handlers,
    runValidate: () => handlers.click.get(page.actionName)({ form }),
    messages: () => error.children.map(c => c.textContent),
  };
}

for (const page of pages) {
  test(`${page.name} resets duplicate messages on each actual validation attempt`, () => {
    const s = setup(page);
    for (let attempt = 0; attempt < 3; attempt += 1) {
      s.runValidate();
      assert.deepEqual(s.messages(), ['tickler.ticklerAdd.msgMissingDate']);
      assert.equal(s.error.style.display, 'block');
    }
  });

  test(`${page.name} loads the common alert renderer and has no obsolete program-control dependency`, () => {
    assert.ok(page.source.includes('/share/javascript/tickler-validation.js'));
    assert.ok(page.source.includes(`/js/tickler/${page.scriptName}`));
    assert.match(page.source, /data-settings="\$\{carlos:forJsonAttribute\(page\.settings\)\}"/);
    assert.doesNotMatch(page.source, /program_assigned_to|validateSelectedProgram|caisiEnabled/);
    assert.doesNotMatch(page.source, /function (resetValidationMessages|showValidationMessage)/);
    assert.match(page.source, /id="error"[^>]*role="alert"/);
  });
}

test('add validation reports all current failures and drops corrected failures on the next attempt', () => {
  const s = setup(pages[0], true);
  s.form.demographic_no.value = '';
  delete s.form.task_assigned_to;
  for (let attempt = 0; attempt < 2; attempt += 1) {
    s.runValidate();
    assert.deepEqual(s.messages(), [
      'tickler.ticklerAdd.msgInvalidDemographic',
      'tickler.ticklerAdd.msgMissingDate',
      'tickler.ticklerAdd.msgMustAssignProvider',
    ]);
  }
  s.form.demographic_no.value = '1';
  s.runValidate();
  assert.deepEqual(s.messages(), ['tickler.ticklerAdd.msgMissingDate', 'tickler.ticklerAdd.msgMustAssignProvider']);
  s.form.xml_appointment_date.value = '2026-03-04';
  s.runValidate();
  assert.deepEqual(s.messages(), ['tickler.ticklerAdd.msgMustAssignProvider']);
});

for (const multisite of [false, true]) {
  test(`Add Tickler refuses an unselected assignee with guidance (multisite=${multisite})`, () => {
    const s = setup(pages[0], multisite);
    s.form.xml_appointment_date.value = '2026-03-04';
    s.form.task_assigned_to.value = '';
    s.runValidate();
    assert.equal(s.form.submits, 0);
    assert.deepEqual(s.messages(), ['tickler.ticklerAdd.msgMustAssignProvider']);
    s.form.task_assigned_to.value = '999998';
    s.runValidate();
    assert.equal(s.form.submits, 1);
    assert.deepEqual(s.messages(), []);
  });
}

test('native patient search carries the current Tickler draft through repeated attachment and patient changes', () => {
  const searchMatch = pages[0].source.match(/<form name="ADDAPPT"[\s\S]*?<\/form>/);
  assert.ok(searchMatch, 'Native Tickler patient search must contain the ADDAPPT form');
  const search = searchMatch[0];
  assert.match(search, /data-on-submit="tickler\.preparePatientSearch"/);
  assert.match(search, /<input type="hidden" name="ticklerMessage"/);
  assert.match(search, /<input type="hidden" name="ticklerDraftDate"/);
  assert.match(search, /<input type="hidden" name="ticklerDraftPriority"/);
  const source = { ticklerMessage: { value: '' }, xml_appointment_date: { value: '2026-03-04' }, priority: { value: 'High' } };
  const destination = { ticklerMessage: { value: 'old draft' }, ticklerDraftDate: { value: '' }, ticklerDraftPriority: { value: '' } };
  const form = { elements: { namedItem: name => destination[name] } };
  const s = setup(pages[0]);
  s.context.document.forms.namedItem = name => {
    assert.equal(name, 'serviceform');
    return { elements: { namedItem: field => source[field] } };
  };
  s.context.CarlosTicklerValidation = { show() { assert.fail('A complete draft must remain submittable'); } };
  const submit = s.handlers.submit.get('tickler.preparePatientSearch');
  assert.equal(typeof submit, 'function', 'ticklerAdd.js must register tickler.preparePatientSearch');
  for (const draft of ['Unsaved H&P + "quotes" <tag>\nsecond line', 'Changed patient: é & %26', '']) {
    source.ticklerMessage.value = draft;
    const event = { prevented: false, preventDefault() { this.prevented = true; } };
    submit(form, event);
    assert.equal(event.prevented, false);
    assert.deepEqual(Object.values(destination).map(field => field.value), Object.values(source).map(field => field.value));
  }
});

test('shared rendering keeps hostile message text inert and resetting hides and empties the alert', () => {
  const s = setup(pages[0]);
  const message = '<img src=x onerror="bad()"> & </script>';
  s.context.CarlosTicklerValidation.show(message);
  assert.deepEqual(s.messages(), [message]);
  assert.equal(s.error.children[0].className, 'tickler-validation-message');
  s.context.CarlosTicklerValidation.reset();
  assert.deepEqual(s.messages(), []);
  assert.equal(s.error.style.display, 'none');
});

function messageBundleMap(viewModelSource, assemblerSource) {
  const recordMatch = viewModelSource.match(/public record Messages\(([\s\S]*?)\)\s*\{/);
  assert.ok(recordMatch, 'ViewModel must declare Messages record');
  const fields = recordMatch[1]
    .split(',')
    .map(part => part.trim().split(/\s+/).pop())
    .filter(Boolean);
  const ctorMatch = assemblerSource.match(/Messages messages = new Messages\(([\s\S]*?)\);/);
  assert.ok(ctorMatch, 'Assembler must construct Messages');
  const args = [...ctorMatch[1].matchAll(/LocaleUtils\.getMessage\(locale,\s*"([^"]+)"\)/g)].map(m => m[1]);
  assert.equal(args.length, fields.length, 'Messages constructor arguments must match record fields');
  return Object.fromEntries(fields.map((field, index) => [field, args[index]]));
}

test('all validation messages are encoded bundle strings and browser selectors match the rendered controls', () => {
  for (const page of pages) {
    const calls = [...page.script.matchAll(/CarlosTicklerValidation\.show\(([^\n]*)\);/g)];
    assert.ok(calls.length >= 1, `${page.scriptName} must invoke CarlosTicklerValidation.show`);
    const bundleKeys = messageBundleMap(page.viewModel, page.assembler);
    for (const [, argument] of calls) {
      const match = argument.trim().match(/^msg\('([A-Za-z]+)'\)$/);
      assert.ok(match, `Validation text must come from localized settings via msg(...), got: ${argument}`);
      const bundleKey = bundleKeys[match[1]];
      assert.ok(bundleKey, `${page.assemblerName} must populate Messages.${match[1]}`);
      assert.match(bundleKey, /^(tickler\.tickler(?:Add\.[A-Za-z]+|Edit\.(?:attachments|stale)\.error)|tickler\.permission\.denied|tickler\.recipient\.required|tickler\.draft\.searchUnavailable)$/);
      assert.ok(bundle.includes(bundleKey + '='), `Missing bundle key ${bundleKey}`);
    }
    assert.ok(page.source.includes('name="xml_appointment_date"'));
  }
  assert.equal(check.SELECTORS.messageLine, '#error .tickler-validation-message');
  assert.equal(check.bundleMessage(check.MISSING_DATE_KEY, ''), 'Missing service date, please verify!');
  assert.ok(pages[0].source.includes('name="Button" class="btn btn-primary"'));
  assert.ok(pages[1].source.includes('name="updateTickler"'));
  assert.ok(fs.readFileSync(path.join(jspDir, 'dbTicklerAdd.jsp'), 'utf8').includes('id="tickler-save-ok"'));
  assert.ok(fs.readFileSync(path.join(jspDir, 'ticklerEditSuccess.jsp'), 'utf8').includes('tickler-edit-ok'));
});
