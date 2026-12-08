/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

test('loading OHIP simulation initializes its own form without hijacking shell navigation', () => {
  const source = fs.readFileSync(path.join(__dirname,
    '../src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingOHIPsimulation.jsp'), 'utf8');
  const marker = "registerFormSubmit('serviceform'";
  const markerAt = source.indexOf(marker);
  const openingTag = '<script type="text/javascript">';
  // extracts trusted repository JSP code for a mocked VM regression, not application-user input.
  // nosemgrep: javascript.lang.security.audit.unknown-value-with-script-tag.unknown-value-with-script-tag
  const start = source.lastIndexOf(openingTag, markerAt);
  const end = source.indexOf('</script>', markerAt);
  assert.ok(markerAt >= 0 && start >= 0 && end > markerAt,
    'The billing simulation initialization script was not found');
  // extracts trusted repository JSP code for a mocked VM regression, not application-user input.
  // nosemgrep: javascript.lang.security.audit.unknown-value-with-script-tag.unknown-value-with-script-tag
  const script = source.slice(start + openingTag.length, end);
  const registered = [], dates = [], listeners = [];
  vm.runInNewContext(script, {
    registerFormSubmit: (...args) => registered.push(args),
    flatpickr: selector => dates.push(selector),
    document: { querySelectorAll: () => [{addEventListener: (...args) => listeners.push(args)}] },
  });
  assert.deepEqual(registered, [['serviceform', 'dynamic-content']]);
  assert.deepEqual(dates, ['#xml_vdate', '#xml_appointment_date']);
  assert.equal(listeners.length, 0, 'A billing fragment attached an extra shell navigation handler');
});


test('the encounter header no longer carries the calculators link', () => {
  // The calculators moved to a drop-down beside the notes' Filter button (ChartNotes.jsp).
  // phc007 once reported two header links; the header now has none, so there is nothing to duplicate.
  const source = fs.readFileSync(path.join(__dirname,
    '../src/main/webapp/WEB-INF/jsp/casemgmt/newEncounterHeader.jsp'), 'utf8');
  const withoutComments = source.replace(/<%--[\s\S]*?--%>/g, '');
  assert.doesNotMatch(withoutComments, /\/encounter\/ViewCalculators|chartCalculatorsLink/);
});

test('the calculators drop-down sits beside Filter and exposes no patient attributes as a link', () => {
  const source = fs.readFileSync(path.join(__dirname,
    '../src/main/webapp/WEB-INF/jsp/casemgmt/ChartNotes.jsp'), 'utf8');
  const markup = source.replace(/<%--[\s\S]*?--%>/g, '');
  const filterAt = markup.indexOf('id="notesFilterToggle"');
  const toggleAt = markup.indexOf('id="chartCalculatorsToggle"');
  assert.ok(filterAt > 0 && toggleAt > filterAt, 'The Calculators toggle must follow the Filter button');
  assert.ok(toggleAt - filterAt < 1500, 'The Calculators toggle must sit beside the Filter button');
  const menu = markup.slice(markup.indexOf('id="chartCalculatorsMenu"'), markup.indexOf('</c:forEach>', toggleAt));
  assert.match(menu, /<button type="button" role="menuitem"/, 'Menu entries must be buttons');
  assert.doesNotMatch(menu, /<a\b|href=/, 'Menu entries must not expose a followable URL');
  assert.match(menu, /onclick="return openChartCalculator\(/);
  assert.match(menu, /carlos:forJavaScriptAttribute\(calculator\.url\(/,
    'The calculator address must be JavaScript-attribute encoded');
});

test('the calculators drop-down opens and closes from the chart script', () => {
  const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/newCaseManagementView.js.jsp'), 'utf8');
  const start = script.indexOf('function setChartCalculatorsOpen');
  const end = script.indexOf('function clearIssueFilter');
  assert.ok(start > 0 && end > start, 'The drop-down functions were not found');
  const listeners = {};
  const registrations = [];
  const toggle = {attrs: {}, setAttribute(k, v) { this.attrs[k] = v; }, focus() {}};
  const item = {focus() { focused.push('item'); }};
  const focused = [];
  const menu = {hidden: true, parentNode: {contains: () => false},
    querySelector: () => item, querySelectorAll: () => [item]};
  const popups = [];
  const context = {
    document: {
      getElementById: (id) => ({chartCalculatorsMenu: menu, chartCalculatorsToggle: toggle})[id],
      addEventListener: (type, fn) => { registrations.push(type); listeners[type] = fn; },
      activeElement: null,
    },
    window: {open: (...args) => { popups.push(args); return {focus() {}}; }},
  };
  vm.runInNewContext(script.slice(start, end) +
    '; this.toggle = toggleChartCalculators; this.open = openChartCalculator;', context);
  assert.deepEqual(registrations, [], 'Loading the chart script must register no document listener');
  assert.equal(context.toggle(), false);
  assert.equal(menu.hidden, false);
  assert.equal(toggle.attrs['aria-expanded'], 'true');
  assert.deepEqual(focused, ['item'], 'Opening the menu moves focus to its first entry');
  listeners.click({target: {}});
  assert.equal(menu.hidden, true, 'A click outside closes the menu');
  context.toggle();
  listeners.keydown({key: 'Escape', preventDefault() {}});
  assert.equal(menu.hidden, true, 'Escape closes the menu');
  context.toggle();
  assert.equal(context.open(525, 775, '/carlos/encounter/calculators/ViewSimpleCalculator', 'SimpleCalc'), false);
  assert.equal(menu.hidden, true, 'Choosing a calculator closes the menu');
  assert.equal(popups.length, 1);
  assert.equal(popups[0][0], '/carlos/encounter/calculators/ViewSimpleCalculator');
  assert.equal(popups[0][1], 'SimpleCalc');
  assert.deepEqual(registrations, ['click', 'keydown'],
    'The click-away and keyboard listeners are registered once, however often the menu opens');
});

test('the chart script touches no document while it loads', () => {
  // EncounterLayoutSessionEndedMessageJspIntegrationTest and echart-issues-filter.test.js evaluate
  // this script where there is no document to register a listener on.
  const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/newCaseManagementView.js.jsp'), 'utf8');
  const start = script.indexOf('function setChartCalculatorsOpen');
  const end = script.indexOf('function clearIssueFilter');
  assert.ok(start > 0 && end > start, 'The drop-down functions were not found');
  assert.doesNotThrow(() => vm.runInNewContext(script.slice(start, end), {}));
});
