/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * Source tests for two BC-AR 2020 defects that lost what a clinician entered (issue #7004):
 *
 *  - js/formBCAR2020Record.js: disableField() blanked the value of every control it disabled,
 *    checkboxes included. The value of a checkbox is what the browser sends when the box is ticked,
 *    and the save keeps a box only when that value arrives, so a box that was disabled, enabled again
 *    and then ticked was sent empty and came back unticked.
 *  - WEB-INF/jsp/form/formBCAR2020pg1.jsp: the Tdap date input was filled from the influenza date.
 *
 * Run with:
 *   node --test scripts/bcar2020-field-rules.test.js
 */

const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const WEBAPP = path.join(__dirname, '..', 'src', 'main', 'webapp');
const SCRIPT = fs.readFileSync(path.join(WEBAPP, 'js', 'formBCAR2020Record.js'), 'utf8');
const PAGES = ['1', '2', '3', '4', '5'].map((page) => {
  const file = `formBCAR2020pg${page}.jsp`;
  return { file, source: fs.readFileSync(path.join(WEBAPP, 'WEB-INF', 'jsp', 'form', file), 'utf8') };
});

/** A control as the page script sees it. `value` is "on" for a checkbox the markup gives no value. */
function control(type, name, extra = {}) {
  return { type, name, id: extra.id || '', value: '', checked: false, disabled: false, ...extra };
}

/**
 * Loads the page script with a `$` that resolves the three selector shapes the field rules use
 * (`[name=x],#x`, `input[name="x"],#x` and `input[name="x"]`) against `controls`.
 */
function load(controls) {
  const select = (selector) => {
    const names = [...selector.matchAll(/\[name="?([^"\]]+)"?\]/g)].map((m) => m[1]);
    const ids = [...selector.matchAll(/#([A-Za-z0-9_]+)/g)].map((m) => m[1]);
    const matched = controls.filter((el) => names.includes(el.name) || (el.id && ids.includes(el.id)));
    const collection = {
      each(callback) { matched.forEach((el) => callback.call(el)); return collection; },
      prop(key, value) {
        if (value === undefined) { return matched.length ? matched[0][key] : undefined; }
        matched.forEach((el) => { el[key] = value; });
        return collection;
      },
      change(handler) {
        if (handler) { matched.forEach((el) => { el.onchange = handler; }); }
        else { matched.forEach((el) => { if (el.onchange) { el.onchange.call(el); } }); }
        return collection;
      },
    };
    return collection;
  };
  const context = { document: { forms: [{ getAttribute: () => '/carlos/form/BCAR2020Save' }] }, $: select };
  vm.createContext(context);
  vm.runInContext(SCRIPT, context);
  return context;
}

test('shouldKeepTheValueACheckboxSubmits_whenItIsDisabledAndEnabledAgain', () => {
  const box = control('checkbox', 'c_medicalHistoryMHMethadone', { value: 'on', checked: true });
  const context = load([box]);

  context.disableField('c_medicalHistoryMHMethadone');
  assert.deepEqual({ value: box.value, checked: box.checked, disabled: box.disabled },
    { value: 'on', checked: false, disabled: true });

  context.enableField('c_medicalHistoryMHMethadone');
  box.checked = true; // the clinician ticks it again
  assert.deepEqual({ value: box.value, checked: box.checked, disabled: box.disabled },
    { value: 'on', checked: true, disabled: false });
});

test('shouldBlankAndDisableATextField_whenItIsDisabled', () => {
  const date = control('text', 'd_medicalHistoryImmunizationsTDAPDate',
    { id: 'd_medicalHistoryImmunizationsTDAPDate', value: '01/02/2026' });
  const context = load([date]);

  context.disableField('d_medicalHistoryImmunizationsTDAPDate');

  assert.deepEqual({ value: date.value, disabled: date.disabled }, { value: '', disabled: true });
});

test('shouldLeaveAButtonsLabelAlone_whenItIsDisabled', () => {
  const button = control('button', 'calcButton', { value: 'Calculate' });
  const context = load([button]);

  context.disableField('calcButton');

  assert.deepEqual({ value: button.value, disabled: button.disabled }, { value: 'Calculate', disabled: true });
});

test('shouldSendATickedBox_whenItsParentBoxIsUntickedThenTickedAgain', () => {
  // The rule the page sets up for "Substance use" and the two boxes under it.
  const parent = control('checkbox', 'c_medicalHistoryMHSubstanceUse', { value: 'on', checked: true });
  const child = control('checkbox', 'c_medicalHistoryMHMethadone', { value: 'on', checked: true });
  const context = load([parent, child]);
  context.toggleFieldRulesSingle('c_medicalHistoryMHSubstanceUse', ['c_medicalHistoryMHMethadone']);

  parent.checked = false;
  parent.onchange.call(parent);
  assert.deepEqual({ checked: child.checked, disabled: child.disabled }, { checked: false, disabled: true });

  parent.checked = true;
  parent.onchange.call(parent);
  child.checked = true;

  // What a browser submits for an enabled, ticked checkbox is its value.
  assert.equal(child.disabled, false);
  assert.equal(child.value, 'on');
});

test('shouldFillEveryControl_fromThePropertyOfItsOwnName', () => {
  // A control that shows another field's stored value shows the wrong data and, on the next save,
  // writes it under its own name. Compare each control's name with the property its value reads.
  // The JSP expression and the encode tag are matched without a lazy wildcard, so a run of them
  // can be read in one way only (a lazy one inside a repeated group backtracks exponentially).
  const control = /<(?:input|textarea)\b(?:[^<>]|<%(?:[^%]|%+[^%>])*%+>|<carlos:encode(?:[^/]|\/+[^/>])*\/+>)*?\/?>/g;
  let checked = 0;
  const wrong = [];
  for (const { file, source } of PAGES) {
    for (const [tag] of source.matchAll(control)) {
      const name = /\bname="([^"]+)"/.exec(tag);
      const value = /\bvalue="<%=[^%]*?props\.getProperty\("([^"]+)"/.exec(tag);
      if (!name || !value) { continue; }
      checked += 1;
      if (name[1] !== value[1]) { wrong.push(`${file}: ${name[1]} is filled from ${value[1]}`); }
    }
  }
  assert.ok(checked > 150, `expected to compare the forms' text controls, compared ${checked}`);
  assert.deepEqual(wrong, []);
});
