/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { decodeHTML } = require('entities');

const jsp = file => fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp', file), 'utf8');
const fixture = { ctx: '/carlos', popupPatientSex: 'F', popupPatientAge: '55', curYear: '2026', curMonth: '10',
  scheduleSettingTitle: 'scheduleSettingTitle' };

// Render just the controls under test with synthetic values. Their event handlers
// remain the repository code, so the tests check the destination and callback contracts.
function render(control) {
  const result = control
    .replaceAll('${carlos:forHtmlAttribute(img.name)}', 'fixture.png')
    .replace(/<fmt:message key="([^"]+)"\/>/g, '$1')
    .replace(/<%=([\s\S]*?)%>/g, (_, expression) => {
      if (expression.includes('request.getContextPath()')) return '/carlos';
      const name = expression.trim().replace(/^io\.github\.carlos_emr\.carlos\.utility\.SafeEncode\.for\w+\((\w+)\)$/, '$1');
      assert.ok(Object.hasOwn(fixture, name), `Unexpected JSP value: ${expression}`);
      return fixture[name];
    })
    .replace(/\$\{carlos:for\w+\((\w+)\)\}/g, (_, name) => {
      assert.ok(Object.hasOwn(fixture, name), `Unexpected EL value: ${name}`);
      return fixture[name];
    });
  assert.doesNotMatch(result, /<%|\$\{|<carlos:/);
  return result;
}

function attribute(control, name) {
  const match = [...control.matchAll(/\b([\w-]+)=(['"])([\s\S]*?)\2/g)]
    .find(candidate => candidate[1].toLowerCase() === name.toLowerCase());
  assert.ok(match, `Missing ${name}: ${control}`);
  return decodeHTML(match[3]);
}

function openWindowClick(control, href) {
  const listeners = {};
  const calls = [];
  class FakeElement {}
  const link = Object.assign(new FakeElement(), {
    href,
    dataset: {
      window: attribute(control, 'data-window'),
      windowSize: attribute(control, 'data-window-size'),
    },
    relList: { contains: () => false },
    hasAttribute: name => name === 'data-on-click',
    getAttribute: name => (name === 'data-on-click' ? attribute(control, 'data-on-click') : null),
  });
  const carlosPageJs = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/carlosPage.js'), 'utf8');
  const context = vm.createContext({
    Element: FakeElement,
    performance: { getEntriesByType: () => [] },
    document: { readyState: 'complete', addEventListener: (type, fn) => { listeners[type] = fn; }, querySelectorAll: () => [] },
    window: { open: (...args) => { calls.push(args); return { focus() {} }; } },
  });
  context.window.window = context.window;
  vm.runInContext(carlosPageJs, context);
  let prevented = false;
  listeners.click({ type: 'click', composedPath: () => [link], preventDefault() { prevented = true; } });
  return { calls, prevented };
}

test('a diagnosis picked in the BC list goes into the bill under correction, and the list closes', () => {
  const source = jsp('billing/CA/BC/billingDigSearch.jsp');
  assert.match(source, /<carlos:script src="\/js\/billing\/CA\/BC\/billingDigSearch\.js"/);
  const [button] = source.match(/<button\b[\s\S]*?<\/button>/);
  assert.equal(attribute(button, 'type'), 'button');
  assert.equal(attribute(button, 'data-on-click'), 'billing.bc.digSearch.pick');
  const detail = {value: ''};
  let closed = 0;
  const clickActions = {};
  const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/billing/CA/BC/billingDigSearch.js'), 'utf8');
  const context = vm.createContext({
    carlosPage: {
      opener: () => ({document: {forms: {serviceform: {elements: {xml_diagnostic_detail: detail}}}}}),
      on(type, handlers) { if (type === 'click') Object.assign(clickActions, handlers); },
    },
    window: {close() { closed++; }},
  });
  vm.runInContext(script, context);
  clickActions['billing.bc.digSearch.pick']({value: "0021|PARATYPHOID FEVER 'A'"});
  assert.equal(detail.value, "0021|PARATYPHOID FEVER 'A'");
  assert.equal(closed, 1);
});

test('tickler date buttons retain separate begin and end popups without submitting the report', () => {
  const page = jsp('tickler/ticklerDemoMain.jsp');
  assert.match(page, /<carlos:script src="\/js\/tickler\/ticklerDemoMain\.js"/);
  const controls = page.match(/<button type="button" class="tickler-date-picker"[\s\S]*?<\/button>/g) || [];
  assert.equal(controls.length, 2);

  const assembler = fs.readFileSync(path.join(
    __dirname, '../src/main/java/io/github/carlos_emr/carlos/tickler/pageUtil/TicklerDemoMainViewModelAssembler.java'), 'utf8');
  const beginExpr = assembler.match(/String beginCalendarUrl = ([\s\S]*?);/)?.[1];
  const endExpr = assembler.match(/String endCalendarUrl = ([\s\S]*?);/)?.[1];
  assert.ok(beginExpr && endExpr, 'TicklerDemoMainViewModelAssembler defines begin and end calendar URLs');
  const resolveCalendarUrl = expr => expr
    .replace(/\bsafeContextPath\b/g, JSON.stringify(fixture.ctx))
    .replace(/\bcurYear\b/g, JSON.stringify(fixture.curYear))
    .replace(/\bcurMonth\b/g, JSON.stringify(fixture.curMonth));

  const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/tickler/ticklerDemoMain.js'), 'utf8');
  const clickActions = {};
  const calls = [];
  vm.runInNewContext(script, {
    carlosPage: { start() {}, on(type, handlers) { if (type === 'click') Object.assign(clickActions, handlers); } },
    window: { open: (...args) => calls.push(args) },
  });
  assert.equal(typeof clickActions['tickler.openDatePicker'], 'function');

  const modelUrls = [
    ['page.beginCalendarUrl', vm.runInNewContext(resolveCalendarUrl(beginExpr))],
    ['page.endCalendarUrl', vm.runInNewContext(resolveCalendarUrl(endExpr))],
  ];
  for (const [index, raw] of controls.entries()) {
    const [prop, resolvedUrl] = modelUrls[index];
    assert.equal(attribute(raw, 'type'), 'button');
    assert.equal(attribute(raw, 'data-on-click'), 'tickler.openDatePicker');
    assert.equal(attribute(raw, 'data-url'), `\${carlos:forHtmlAttribute(${prop})}`);
    calls.length = 0;
    clickActions['tickler.openDatePicker']({ dataset: { url: resolvedUrl } });
    assert.equal(calls.length, 1);
    const url = new URL(calls[0][0], 'https://example.test');
    assert.equal(url.pathname, '/carlos/billing/CA/ON/ViewBillingCalendarPopup');
    assert.equal(url.searchParams.get('type'), index === 0 ? 'admission' : 'end');
    assert.equal(url.searchParams.get('year'), '2026');
    assert.equal(url.searchParams.get('month'), '10');
    assert.deepEqual(calls[0].slice(1), ['', 'width=300,height=300']);
  }
});

test('image delete remains a single encoded action and bypasses anchor-only AJAX navigation', async () => {
  const source = jsp('eform/efmimagemanager.jsp');
  assert.match(source, /<carlos:script src="\/js\/eform\/eformImageManager\.js"/);
  const raw = source.match(/<button type="button" data-on-click="eform\.deleteImage"[\s\S]*?<\/button>/)?.[0];
  assert.ok(raw);
  assert.match(raw, /data-filename="\$\{carlos:forHtmlAttribute\(img\.name\)\}"/);
  const control = render(raw);
  assert.equal(attribute(control, 'type'), 'button');
  assert.equal(attribute(control, 'data-on-click'), 'eform.deleteImage');
  assert.match(attribute(control, 'class'), /\bcontentLink\b/);
  const calls = [];
  let starter;
  const clickActions = {};
  const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/eform/eformImageManager.js'), 'utf8');
  vm.runInNewContext(script, {
    window: {
      carlosPage: {
        start(_name, fn) { starter = fn; },
        on(type, handlers) { if (type === 'click') Object.assign(clickActions, handlers); },
      },
      confirm: () => true,
      carlosEformPostAction: (...args) => calls.push(args),
    },
  });
  starter({dataset: {settings: JSON.stringify({
    contextPath: '/carlos',
    deleteUrl: '/carlos/eform/deleteImage',
    confirmDeleteMessage: 'Confirm deletion',
    deleteTokenUnavailableMessage: 'Token unavailable',
  })}});
  await clickActions['eform.deleteImage']({dataset: {filename: attribute(control, 'data-filename')}});
  assert.deepEqual(JSON.parse(JSON.stringify(calls)),
    [['/carlos/eform/deleteImage', {filename: 'fixture.png'}, '/carlos', 'Token unavailable']]);
});

test('the OMD popup action does not expose patient attributes in a navigation link', () => {
  const source = jsp('casemgmt/newEncounterHeader.jsp');
  const raw = (source.match(/<button\b[\s\S]*?<\/button>/g) || [])
    .find(control => control.includes('key="encounter.Header.OntMD"'));
  assert.ok(raw, 'OMD must remain a native button');
  assert.match(raw, /data-popup-url="\$\{pageContext\.request\.contextPath\}\/common\/omdDiseaseList\?sex=\$\{carlos:forUriComponent\(page\.header\.patientSex\)\}&amp;age=\$\{carlos:forUriComponent\(page\.header\.patientAge\)\}"/,
    'OMD popup URL must URI-component encode patient sex and age in data-popup-url');
  const control = render(raw
    .replaceAll('${pageContext.request.contextPath}', fixture.ctx)
    .replaceAll('${carlos:forUriComponent(page.header.patientSex)}', fixture.popupPatientSex)
    .replaceAll('${carlos:forUriComponent(page.header.patientAge)}', fixture.popupPatientAge));
  assert.equal(attribute(control, 'id'), 'chartOmdButton');
  assert.equal(attribute(control, 'type'), 'button');
  assert.doesNotMatch(control, /\b(?:href|formaction)\s*=/i);
  for (const anchor of source.match(/<a\b[\s\S]*?<\/a>/g) || []) {
    assert.doesNotMatch(anchor, /omdDiseaseList|popupPatientSex|popupPatientAge|patientSex|patientAge/,
      'Patient attributes must not be copied into a navigation link');
  }
  const calls = [];
  let handler;
  const button = {dataset: {popupUrl: attribute(control, 'data-popup-url')},
    addEventListener(type, fn) { if (type === 'click') handler = fn; }};
  const linked = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/encounterHeader.js'), 'utf8');
  vm.runInNewContext(linked, {document: {getElementById: id => id === 'chartOmdButton' ? button : {addEventListener() {}}},
    popupPage: (...args) => calls.push(args)});
  handler.call(button);
  assert.deepEqual(calls, [[600, 175, 'Calculators', '/carlos/common/omdDiseaseList?sex=F&age=55']]);
});

test('messenger navigation has a real fallback route matching its popup', () => {
  const page = jsp('admin/admin.jsp');
  assert.match(page, /<carlos:script src="\/js\/carlosPage\.js"/);
  const raw = (page.match(/<a\b[\s\S]*?<\/a>/g) || [])
    .find(control => control.includes('key="admin.admin.btnMessengerAdmin"'));
  assert.ok(raw);
  const control = render(raw.replaceAll('${pageContext.request.contextPath}', '/carlos'));
  const fallback = attribute(control, 'href');
  assert.equal(attribute(control, 'data-on-click'), 'open-window');
  const { calls, prevented } = openWindowClick(control, fallback);
  assert.equal(prevented, true);
  assert.equal(calls.length, 1);
  assert.equal(fallback, calls[0][0]);
  assert.equal(calls[0][1], 'rx');
  assert.match(calls[0][2], /height=600,width=900\b/);
  assert.equal(new URL(fallback, 'https://example.test').pathname, '/carlos/messenger');
});

test('admin popup links retain their real destinations and context path', () => {
  const page = jsp('admin/admin.jsp');
  assert.match(page, /<carlos:script src="\/js\/carlosPage\.js"/);
  const links = page.match(/<a\b[\s\S]*?<\/a>/g) || [];
  const destinations = [
    ['paymentReceived', 800, 1000, '/billing/CA/ON/BillingONPayment'],
    ['appointmentStatusSetting', 500, 600, '/appointment/apptStatusSetting'],
    ['btnAddGroupNoRecord', 360, 600, '/admin/AdminNewGroup'],
    ['addRole', 300, 600, '/admin/ProviderAddRole'],
  ];
  for (const [key, height, width, route] of destinations) {
    const raw = links.find(link => link.includes(`key="admin.admin.${key}"`));
    assert.ok(raw, `Missing admin link for ${key}`);
    const link = render(raw.replaceAll('${pageContext.request.contextPath}', '/carlos'));
    const href = new URL(attribute(link, 'href'), 'https://example.test/carlos/admin/index');
    assert.equal(href.pathname, '/carlos' + route);
    assert.equal(attribute(link, 'data-on-click'), 'open-window');
    const { calls, prevented } = openWindowClick(link, href.href);
    assert.equal(prevented, true);
    assert.equal(calls.length, 1);
    assert.equal(calls[0][0], href.href);
    assert.equal(calls[0][1], 'groupno');
    assert.match(calls[0][2], new RegExp(`height=${height},width=${width}\\b`));
  }
});

test('remittance row actions keep Error navigation and submit reconciliation through native buttons', () => {
  const source = jsp('billing/CA/ON/onGenRA.jsp')
    .replaceAll('${pageContext.request.contextPath}', '/carlos')
    .replaceAll('${carlos:forHtmlAttribute(row.raNo)}', '42')
    .replaceAll('${carlos:forUriComponent(row.raNo)}', '42');
  const anchors = source.match(/<a\b[\s\S]*?<\/a>/g) || [];
  assert.equal(anchors.length, 1, 'Only Error is a navigation link');
  assert.equal(attribute(anchors[0], 'href'), '/carlos/billing/CA/ON/ViewOnGenRAError?rano=42&proNo=');
  assert.equal(attribute(anchors[0], 'target'), '_blank');
  assert.doesNotMatch(anchors[0], /\bonclick=/i);

  const postButtons = (source.match(/<button\b[\s\S]*?<\/button>/g) || [])
    .filter(button => /data-on-click="billing\.raList\.(?:post|reconcile)"/.test(button));
  assert.equal(postButtons.length, 5);
  const calls = [];
  const prompts = [];
  const alerts = [];
  const clickActions = {};
  const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/billing/CA/ON/onGenRA.js'), 'utf8');
  const context = vm.createContext({
    carlosPage: { on: (type, handlers) => { if (type === 'click') Object.assign(clickActions, handlers); } },
    window: {
      carlosPostForm: (action, {rano}, {target}) => calls.push([action, rano, target]),
      confirm: message => { prompts.push(message); return context.accept; },
      alert: message => alerts.push(message),
    },
    accept: true,
  });
  vm.runInContext(script, context);
  const controlOf = button => {
    const dataset = {};
    for (const [, name, , value] of button.matchAll(/\bdata-([\w-]+)=(['"])([\s\S]*?)\2/g)) {
      const key = name.replace(/-([a-z])/g, (_, ch) => ch.toUpperCase());
      dataset[key] = decodeHTML(value);
    }
    return { dataset };
  };
  for (const button of postButtons) {
    assert.equal(attribute(button, 'type'), 'button');
    assert.match(attribute(button, 'class'), /\bbtn-link\b/);
    clickActions[attribute(button, 'data-on-click')](controlOf(button));
  }
  assert.deepEqual(calls.map(([action, ...args]) => [action.replace('/carlos/billing/CA/ON/', ''), ...args]), [
    ['ViewOnGenRASummary', '42', '_blank'], ['ViewGenRADesc', '42', '_blank'],
    ['ViewOnGenRAsettle', '42', undefined], ['ViewOnGenRAsettle35', '42', undefined],
    ['ViewOnGenRAsettle35', '42', undefined],
  ]);
  assert.equal(prompts.length, 3);
  assert.equal(alerts.length, 0);
  context.accept = false;
  clickActions[attribute(postButtons[2], 'data-on-click')](controlOf(postButtons[2]));
  assert.equal(calls.length, 5, 'Cancelling Settle must leave the form unsubmitted');
  assert.equal(alerts.length, 1);
});
