/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// Task-list Delete asks before it submits (#5683, finding 337). Runs the real handlers from
// js/tickler/ticklerMain.js and js/tickler/ticklerDemoMain.js and pins the JSP/assembler wiring.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const ROOT = path.join(__dirname, '..');
const PAGES = {
  'ticklerMain.jsp': {
    key: 'tickler.ticklerMain.msgConfirmDelete',
    script: 'ticklerMain.js',
    startName: 'tickler.main',
    assembler: 'TicklerMainViewModelAssembler.java',
    promptField: 'confirmDelete',
    settings(confirmText) {
      return {
        contextPath: '/carlos',
        refreshChannelScope: 'all',
        completeAction: 'CompleteTicklers',
        deleteAction: 'DeleteTicklers',
        messages: { confirmDelete: confirmText },
      };
    },
  },
  'ticklerDemoMain.jsp': {
    key: 'tickler.ticklerDemoMain.msgConfirmDelete',
    script: 'ticklerDemoMain.js',
    startName: 'tickler.demoMain',
    assembler: 'TicklerDemoMainViewModelAssembler.java',
    promptField: 'confirmDeleteText',
    settings(confirmText) {
      return {
        contextPath: '/carlos',
        parentAjaxId: '',
        updateParent: 'false',
        confirmDeleteText: confirmText,
        completeAction: 'CompletePatientTicklers',
        deleteAction: 'DeletePatientTicklers',
      };
    },
  },
};
/** What the Delete and Complete buttons of each list set as the address of its form. */
const TARGETS = {
  'ticklerMain.jsp': { Delete: 'DeleteTicklers', Complete: 'CompleteTicklers' },
  'ticklerDemoMain.jsp': { Delete: 'DeletePatientTicklers', Complete: 'CompletePatientTicklers' },
};
const LOCALES = ['en', 'es', 'fr', 'pl', 'pt_BR'];
const jsp = name => fs.readFileSync(path.join(ROOT, 'src/main/webapp/WEB-INF/jsp/tickler', name), 'utf8');
const jsFile = name => fs.readFileSync(path.join(ROOT, 'src/main/webapp/js/tickler', name), 'utf8');
const assemblerFile = name => fs.readFileSync(
  path.join(ROOT, 'src/main/java/io/github/carlos_emr/carlos/tickler/pageUtil', name), 'utf8',
);

/** Runs the page's migrated action handler against the supplied checkbox states. */
function runAction(page, boxes, answer, actionName) {
  const meta = PAGES[page];
  const prompts = [];
  const elements = boxes.map(checked => ({ name: 'checkbox', checked }));
  const form = { elements, action: 'unchanged', submits: 0, submit() { this.submits++; } };
  const starters = new Map();
  const clickHandlers = new Map();
  const noop = () => {};
  const chain = { dialog: noop, off: () => chain, on: () => chain, prepend: noop };
  const jQuery = selector => selector === '#ticklerResults'
    ? { DataTable: () => ({ ajax: { reload: noop } }) }
    : chain;
  class BroadcastChannel { close() {} }
  const context = {
    window: { addEventListener: noop, location: { reload: noop } },
    document: {
      ticklerform: form,
      forms: { ticklerform: form },
      getElementById: () => null,
      querySelector: () => null,
      querySelectorAll: () => [],
    },
    localStorage: { getItem: () => null, setItem: noop },
    BroadcastChannel,
    jQuery,
    console: { error: noop, warn: noop },
    confirm: message => { prompts.push(message); return answer; },
    carlosPage: {
      opener: () => null,
      start(name, fn) { starters.set(name, fn); },
      on(type, handlers) {
        if (type === 'click') {
          for (const [name, fn] of Object.entries(handlers)) clickHandlers.set(name, fn);
        }
      },
    },
  };
  vm.createContext(context);
  vm.runInContext(jsFile(meta.script), context);
  assert.ok(starters.has(meta.startName), `${meta.script} must register ${meta.startName}`);
  starters.get(meta.startName)({
    dataset: { settings: JSON.stringify(meta.settings('Delete the selected tasks?')) },
  });
  const handler = clickHandlers.get(actionName);
  assert.equal(typeof handler, 'function', `${meta.script} must define ${actionName}`);
  handler();
  return { prompts, form };
}

for (const [page, meta] of Object.entries(PAGES)) {
  const { key } = meta;

  test(`${page} Delete asks once when a task is ticked and a dismissed prompt blocks the submit`, () => {
    const dismissed = runAction(page, [false, true, false], false, 'tickler.deleteSelected');
    assert.deepEqual(dismissed.prompts, ['Delete the selected tasks?']);
    assert.equal(dismissed.form.submits, 0, 'a dismissed confirmation must stop the submit');
  });

  test(`${page} Delete proceeds once the confirmation is accepted`, () => {
    const accepted = runAction(page, [true], true, 'tickler.deleteSelected');
    assert.equal(accepted.prompts.length, 1);
    assert.equal(accepted.form.submits, 1);
    assert.equal(accepted.form.action, TARGETS[page].Delete);
  });

  test(`${page} Delete with nothing ticked raises no prompt, because the server only redirects back`, () => {
    const none = runAction(page, [false, false], false, 'tickler.deleteSelected');
    assert.deepEqual(none.prompts, []);
    assert.equal(none.form.submits, 1);
    assert.equal(none.form.action, TARGETS[page].Delete);
  });

  test(`${page} native Delete handler preserves the action and selection without submitting on Cancel`, () => {
    const { prompts, form } = runAction(page, [true, true, false], false, 'tickler.deleteSelected');
    assert.equal(prompts.length, 1, 'multiple selected tasks still need exactly one prompt');
    assert.equal(form.submits, 0);
    assert.equal(form.action, 'unchanged');
    assert.deepEqual(form.elements.map(e => e.checked), [true, true, false]);
  });

  test(`${page} native Delete handler submits Delete exactly once after OK`, () => {
    const { prompts, form } = runAction(page, [true, true], true, 'tickler.deleteSelected');
    assert.equal(prompts.length, 1);
    assert.equal(form.submits, 1);
    assert.equal(form.action, TARGETS[page].Delete);
  });

  test(`${page} native Delete handler submits an empty selection without asking`, () => {
    const { prompts, form } = runAction(page, [], false, 'tickler.deleteSelected');
    assert.deepEqual(prompts, []);
    assert.equal(form.submits, 1);
    assert.equal(form.action, TARGETS[page].Delete);
  });

  test(`${page} native Complete handler submits once without asking`, () => {
    const { prompts, form } = runAction(page, [true], false, 'tickler.completeSelected');
    assert.deepEqual(prompts, []);
    assert.equal(form.submits, 1);
    assert.equal(form.action, TARGETS[page].Complete);
  });

  test(`${page} wires the guard into Delete only and keeps the selectors the browser checks use`, () => {
    const source = jsp(page);
    const script = jsFile(meta.script);
    const assembler = assemblerFile(meta.assembler);
    assert.ok(source.includes('/js/carlosPage.js'));
    assert.ok(source.includes(`/js/tickler/${meta.script}`));
    assert.equal((source.match(/data-on-click="tickler\.deleteSelected"/g) || []).length, 1, 'exactly one Delete control');
    assert.equal((source.match(/data-on-click="tickler\.completeSelected"/g) || []).length, 1, 'exactly one Complete control');
    assert.doesNotMatch(source, /onclick="[^"]*\.action='(?:Delete|Complete)\w*'/);
    if (page === 'ticklerMain.jsp') {
      assert.ok(source.includes('id="deleteButton"'));
      assert.ok(source.includes('id="completeButton"'));
      assert.match(source, /class="btn btn-danger status-action-live" id="deleteButton"/);
    }
    assert.ok(assembler.includes(`"${TARGETS[page].Complete}"`));
    assert.ok(assembler.includes(`"${TARGETS[page].Delete}"`));
    const deleteBlock = script.match(/'tickler\.deleteSelected': function \(\) \{[\s\S]*?\n        \}/);
    const completeBlock = script.match(/'tickler\.completeSelected': function \(\) \{[\s\S]*?\n        \}/);
    assert.ok(deleteBlock, `${meta.script} must define tickler.deleteSelected`);
    assert.ok(completeBlock, `${meta.script} must define tickler.completeSelected`);
    assert.ok(deleteBlock[0].indexOf('confirmDeleteSelected()') < deleteBlock[0].indexOf('form.action ='),
      'the confirmation must precede setting the address');
    assert.ok(deleteBlock[0].includes('form.submit();'), 'Delete must still submit the form');
    assert.ok(!completeBlock[0].includes('confirm'), 'Complete must not ask');
  });

  test(`${page} reads its prompt text from ${key} through the JSON-attribute encoder`, () => {
    const source = jsp(page);
    const assembler = assemblerFile(meta.assembler);
    const script = jsFile(meta.script);
    assert.match(source, /data-settings="\$\{carlos:forJsonAttribute\(page\.settings\)\}"/);
    assert.ok(assembler.includes(`LocaleUtils.getMessage(locale, "${key}")`));
    const expectedConfirm = meta.promptField === 'confirmDelete'
      ? "confirm(msg('confirmDelete'))"
      : 'confirm(settings.confirmDeleteText)';
    assert.ok(script.includes(expectedConfirm), `${meta.script} must prompt with ${meta.promptField}`);
  });

  for (const locale of LOCALES) {
    test(`oscarResources_${locale} defines ${key} as non-empty ASCII with unicode escapes`, () => {
      const text = fs.readFileSync(path.join(ROOT, `src/main/resources/oscarResources_${locale}.properties`), 'utf8');
      const line = text.split(/\r?\n/).find(row => row.startsWith(`${key}=`));
      assert.ok(line, `${locale} lacks ${key}`);
      const value = line.slice(key.length + 1);
      assert.ok(value.trim().length > 10, `${locale} has an empty ${key}`);
      assert.ok(!/[^\x00-\x7f]/.test(value), `${locale} ${key} has a raw non-ASCII byte; use a \\u escape`);
      assert.ok(!/['"{}]/.test(value), `${locale} ${key} has a quote or brace that MessageFormat or the JS string would mishandle`);
    });
  }
}

// A browser check that clicks the task list's Delete without answering its prompt would have the strict harness
// dismiss the dialog, so the click changes nothing and the step times out (this is how tickler-crud was first missed).
// Any check that drives the task-list form and selects a Delete control must go through the shared helper.
test('every browser check that clicks the task-list Delete control answers the prompt through the shared helper', () => {
  const scriptsDir = __dirname;
  const DRIVES_LIST = /tickler/i;
  const SELECTS_DELETE = /input\.btn-danger|action='(?:Delete|\$\{)|\[onclick\*="Delete"\]|submit\('Delete'\)/;
  const offenders = [];
  const covered = [];
  for (const name of fs.readdirSync(scriptsDir).filter(file => /-playwright-checks\.js$/.test(file))) {
    const source = fs.readFileSync(path.join(scriptsDir, name), 'utf8');
    if (!DRIVES_LIST.test(source) || !SELECTS_DELETE.test(source)) continue;
    (source.includes('withTicklerConfirmations') ? covered : offenders).push(name);
  }
  assert.deepEqual(offenders, [], `these checks click task-list Delete without withTicklerConfirmations: ${offenders.join(', ')}`);
  assert.deepEqual(covered.sort(), [
    'concurrency-tickler-list-status-playwright-checks.js',
    'tickler-bulk-actions-playwright-checks.js',
    'tickler-crud-playwright-checks.js',
    'tickler-demo-main-status-playwright-checks.js',
    'tickler-main-list-lifecycle-playwright-checks.js',
    'tickler-paged-selection-playwright-checks.js',
    'tickler-stale-selection-playwright-checks.js',
  ].sort(), 'the set of checks driving the task-list Delete changed; confirm each one answers the prompt, then update this list');
});
