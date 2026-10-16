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
  assert.match(menu, /, \$\{calculator\.external\}\);"/,
    'Each entry must tell the chart script whether it opens an outside site');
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

test('an outside calculator is opened without a handle on the chart', () => {
  // With an opener, an outside page could navigate the chart window away. CARLOS's own
  // calculators keep theirs: "paste to note" reaches the chart through window.opener.
  const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/newCaseManagementView.js.jsp'), 'utf8');
  const start = script.indexOf('function setChartCalculatorsOpen');
  const end = script.indexOf('function clearIssueFilter');
  assert.ok(start > 0 && end > start, 'The drop-down functions were not found');
  const popups = [];
  const focused = [];
  const context = {
    document: {getElementById: () => null, addEventListener() {}},
    // As a browser does: a window opened with noopener is not handed back to its opener.
    window: {open: (...args) => {
      popups.push(args);
      return /(^|,)noopener(,|$)/.test(args[2]) ? null : {focus() { focused.push(args[1]); }};
    }},
  };
  vm.runInNewContext(script.slice(start, end) + '; this.open = openChartCalculator;', context);

  assert.equal(context.open(650, 775, 'https://www.mcw.edu/calculators/body-mass-index', 'BodyMassIndex', true), false);
  assert.equal(context.open(525, 775, '/carlos/encounter/calculators/ViewOsteoporoticFracture?sex=F&age=40',
    'OsteoporoticFracture', false), false);

  const features = (popup) => popup[2].split(',');
  assert.ok(features(popups[0]).includes('noopener'), 'An outside site must be opened with noopener');
  assert.ok(features(popups[0]).includes('noreferrer'), 'An outside site must not be sent the chart as referrer');
  assert.ok(!features(popups[1]).includes('noopener') && !features(popups[1]).includes('noreferrer'),
    'A CARLOS calculator keeps its opener, which its paste to note needs');
  assert.deepEqual(focused, ['OsteoporoticFracture'], 'Only a window the chart still holds is focused');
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

test('encounter copy controls use native non-submitting buttons for keyboard activation', () => {
  const source = fs.readFileSync(path.join(__dirname,
    '../src/main/webapp/WEB-INF/jsp/casemgmt/newEncounterHeader.jsp'), 'utf8');
  // Phones share one copy button whose id comes from the phone's kind (patient-phone, patient-cell-phone,
  // patient-work-phone); unless the provider turned on click-to-dial links, that button is what renders.
  const phoneIds = [...source.matchAll(/<c:set var="phoneId" value="([^"]+)"\/>/g)].map((match) => match[1]);
  assert.deepEqual(phoneIds.sort(), ['patient-cell-phone', 'patient-phone', 'patient-work-phone']);
  const ids = { 'patient-hin': 'patient-hin', 'patient-email': 'patient-email', phone: '\\$\\{carlos:forHtmlAttribute\\(phoneId\\)\\}' };
  for (const [label, id] of Object.entries(ids)) {
    const tag = source.match(new RegExp('<button[^>]*id="' + id + '"[^>]*>'));
    assert.ok(tag, `Missing native copy button: ${label}`);
    assert.match(tag[0], /type="button"/, 'Copy must never submit the surrounding form');
    assert.match(tag[0], /onclick="copyToClip\(/, 'Native keyboard activation must invoke the copy handler');
    assert.doesNotMatch(tag[0], /onkey(?:down|up)=/, 'Use native Enter/Space behavior without duplicate activation');
  }
});
