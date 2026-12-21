/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * Schedule Workspace (#7452): the appointment cells, tooltips and provider headers. Server text is
 * only ever set as text, links leave the application only as a clinic quick link, and a restricted
 * appointment shows nothing about the patient. All names and values below are FAKE.
 */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const render = require('../src/main/webapp/js/schedule-workspace/workspace-renderers');

/** A document just large enough for the renderers: elements, text, classes, attributes, listeners. */
function fakeDocument() {
  function textNode(value) {
    return {nodeType: 3, nodeValue: String(value), get textContent() {return this.nodeValue;}};
  }
  function element(tag) {
    const attributes = {};
    const listeners = {};
    const node = {
      nodeType: 1, tagName: tag.toUpperCase(), childNodes: [], style: {}, className: '', hidden: false,
      classList: {
        add(name) {node.className = node.className ? node.className + ' ' + name : name;},
        contains(name) {return node.className.split(/\s+/).includes(name);}
      },
      setAttribute(name, value) {attributes[name] = String(value);},
      getAttribute(name) {return Object.prototype.hasOwnProperty.call(attributes, name) ? attributes[name] : null;},
      appendChild(child) {node.childNodes.push(child); return child;},
      addEventListener(type, listener) {(listeners[type] = listeners[type] || []).push(listener);},
      fire(type) {
        let prevented = false;
        const event = {preventDefault() {prevented = true;}, stopPropagation() {}};
        (listeners[type] || []).forEach(listener => listener(event));
        return prevented;
      },
      listens(type) {return !!(listeners[type] && listeners[type].length);},
      get textContent() {return node.childNodes.map(child => child.textContent).join('');},
      set textContent(value) {node.childNodes = [textNode(value)];}
    };
    return node;
  }
  return {createElement: element, createTextNode: textNode};
}

function all(nodes, predicate, found = []) {
  for (const node of nodes) {
    if (node.nodeType === 1) {
      if (predicate(node)) found.push(node);
      all(node.childNodes, predicate, found);
    }
  }
  return found;
}
const byClass = (nodes, name) => all(nodes, node => node.classList.contains(name));
const label = (key, fallback) => fallback;

function appointment(extra = {}) {
  return Object.assign({
    id: 'a-1', status: 't', statusTitle: 'To do', statusIcon: 'images/starbill.gif', nextStatus: 'T',
    shortLetters: 'FU', shortLetterColour: '#ff0000', name: 'FAKE-PATIENT, ALEX', age: '41 y', birthday: true,
    badges: [{kind: 'alert', text: '!', title: 'FAKE alert'}],
    links: [
      {kind: 'edit', url: '/carlos/appointment/appointmentcontrol?appointment_no=1', label: 'Edit'},
      {kind: 'encounter', url: '/carlos/encounter/IncomingEncounter?demographicNo=1', label: 'E'},
      {kind: 'quickLink', url: 'https://example.org/fake-referral', label: 'Q'},
      {kind: 'quickLink', url: 'javascript:alert(1)', label: 'X'},
      {kind: 'billing', url: 'https://evil.example/bill', label: 'B'}
    ],
    reason: 'FAKE reason', site: 'FAKE Site', siteColour: 'lightblue', doctorColour: 'red;background:url(x)'
  }, extra);
}

function options(extra = {}) {
  const calls = {open: [], status: []};
  return {calls, opts: Object.assign({contextPath: '/carlos', base: 'https://clinic.example/carlos/schedule/workspace',
    canEdit: true, showReason: false, label, open: link => calls.open.push(link.kind),
    changeStatus: appt => calls.status.push(appt.id)}, extra)};
}

test('safeColour accepts a hex colour or a colour name and nothing else', () => {
  for (const value of ['#fff', '#ffff', '#a1b2c3', '#A1B2C3D4', 'red', 'lightBlue', ' #abc ']) {
    assert.notEqual(render.safeColour(value), '', value);
  }
  for (const value of ['red;background:url(x)', 'url(x)', 'rgb(1,2,3)', '#12', 'expression(alert(1))', '', null, 7, 're']) {
    assert.equal(render.safeColour(value), '', String(value));
  }
});

test('openable keeps links inside the application, and lets only a clinic quick link leave it', () => {
  const ok = (url, kind = 'encounter') => render.openable({url, kind}, '/carlos', 'https://clinic.example/carlos/');
  assert.equal(ok('/carlos/encounter/IncomingEncounter?demographicNo=1'), true);
  assert.equal(ok('/other/x'), false);
  assert.equal(ok('//evil.example/carlos/x'), false);
  assert.equal(ok('https://example.org/x'), false);
  assert.equal(ok('https://example.org/x', 'quickLink'), true);
  assert.equal(ok('http://example.org/x', 'quickLink'), true);
  assert.equal(ok('javascript:alert(1)', 'quickLink'), false);
  assert.equal(ok('data:text/html,x', 'quickLink'), false);
  assert.equal(ok('/carlos/x\\y'), false);
  assert.equal(ok('/carlos/x\u0000'), false);
  assert.equal(render.openable(null, '/carlos'), false);
  assert.equal(render.openable({url: ''}, '/carlos'), false);
});

test('the clock helpers print the local wall-clock day and minute', () => {
  const date = new Date(2026, 11, 21, 9, 5);
  assert.equal(render.hhmm(date), '09:05');
  assert.equal(render.isoDate(date), '2026-12-21');
  assert.equal(render.isoMinute(date), '2026-12-21T09:05');
});

test('an appointment cell shows its parts as text and offers only openable non-edit links', () => {
  const doc = fakeDocument();
  const {calls, opts} = options();
  const nodes = render.appointmentNodes(doc, appointment({name: '<img src=x onerror=alert(1)>'}), opts);
  const name = byClass(nodes, 'sw-appt-name')[0];
  assert.equal(name.textContent, '<img src=x onerror=alert(1)>');
  assert.equal(all(nodes, node => node.tagName === 'IMG').length, 1, 'only the status icon is an image');
  assert.equal(name.style.color, undefined, 'an unsafe colour is dropped');
  assert.equal(byClass(nodes, 'sw-short-letters')[0].style.color, '#ff0000');
  const links = byClass(nodes, 'sw-link').map(link => link.textContent);
  assert.deepEqual(links, ['E', 'Q']);
  byClass(nodes, 'sw-link')[0].fire('click');
  assert.deepEqual(calls.open, ['encounter']);
  const line = byClass(nodes, 'sw-appt-line')[0];
  assert.equal(byClass([line], 'sw-site-chip')[0].style.backgroundColor, 'lightblue', 'the site colour is on the first line');
  assert.equal(byClass([line], 'sw-site-chip')[0].title, 'FAKE Site');
  assert.equal(byClass([line], 'sw-appt-site')[0].textContent, 'FAKE Site');
  assert.equal(byClass(nodes, 'sw-appt')[0].getAttribute('data-sw-appointment'), 'a-1', 'the cell names its appointment');
});

test('a prevention warning is the stop sign, titled with the warning, and other badges are their letter', () => {
  const doc = fakeDocument();
  const nodes = render.appointmentNodes(doc, appointment({badges: [
    {kind: 'prevention', text: '', title: 'FAKE vaccine is overdue for this patient'},
    {kind: 'tickler', text: '!', title: 'FAKE tickler'}]}), options({showReason: true}).opts);
  const sign = byClass(nodes, 'sw-prevention-icon')[0];
  assert.equal(sign.tagName, 'IMG');
  assert.equal(sign.src, '/carlos/images/stop_sign.png');
  assert.equal(sign.title, 'FAKE vaccine is overdue for this patient');
  assert.equal(sign.alt, 'FAKE vaccine is overdue for this patient', 'the warning is its text alternative');
  assert.equal(byClass(nodes, 'sw-badge-prevention').length, 0, 'no empty badge is drawn');
  const tickler = byClass(nodes, 'sw-badge-tickler')[0];
  assert.equal(tickler.textContent, '!');
  assert.equal(tickler.title, 'FAKE tickler');
});

test('while reasons are hidden a badge says only what kind it is', () => {
  const doc = fakeDocument();
  const nodes = render.appointmentNodes(doc, appointment({badges: [
    {kind: 'prevention', text: '', title: 'FAKE vaccine is overdue'},
    {kind: 'tickler', text: '!', title: 'Tickler Msg: FAKE tickler'},
    {kind: 'alert', text: 'A', title: 'FAKE alert'},
    {kind: 'notes', text: 'N', title: 'FAKE note'},
    {kind: 'feeForService', text: '$', title: 'Fee for service'},
    {kind: 'later', text: '?', title: 'FAKE text of a kind added later'}
  ]}), options().opts);
  const titles = (name) => byClass(nodes, name).map((node) => node.title);
  assert.deepEqual(titles('sw-prevention-icon'), ['Prevention warning']);
  assert.equal(byClass(nodes, 'sw-prevention-icon')[0].alt, 'Prevention warning');
  assert.deepEqual(titles('sw-badge-tickler'), ['Tickler']);
  assert.deepEqual(titles('sw-badge-alert'), ['Alert']);
  assert.deepEqual(titles('sw-badge-notes'), ['Notes']);
  assert.deepEqual(titles('sw-badge-feeForService'), ['Fee for service'], 'a roster status is not patient text');
  assert.ok(!titles('sw-badge-later').some((title) => /FAKE/.test(title || '')), 'an unknown kind shows nothing');
});

test('the site label shows the site even when it has no colour', () => {
  const doc = fakeDocument();
  const site = byClass(render.appointmentNodes(doc, appointment({siteColour: null}), options().opts), 'sw-appt-site')[0];
  assert.equal(site.textContent, 'FAKE Site');
  assert.equal(site.style.borderLeftColor, undefined);
});

test('the status icon is a button only for someone who may change it', () => {
  const doc = fakeDocument();
  const editor = options();
  const button = byClass(render.appointmentNodes(doc, appointment(), editor.opts), 'sw-status')[0];
  assert.ok(button, 'an editor gets the button');
  assert.equal(button.fire('click'), true);
  assert.deepEqual(editor.calls.status, ['a-1']);
  const reader = options({canEdit: false});
  const nodes = render.appointmentNodes(doc, appointment(), reader.opts);
  assert.equal(byClass(nodes, 'sw-status').length, 0);
  assert.equal(byClass(nodes, 'sw-status-icon')[0].src, '/carlos/images/starbill.gif');
  assert.equal(byClass(render.appointmentNodes(doc, appointment({nextStatus: null}), editor.opts), 'sw-status').length, 0);
});

test('the reason is in the cell but hidden until shown', () => {
  const doc = fakeDocument();
  const hidden = byClass(render.appointmentNodes(doc, appointment(), options().opts), 'sw-appt-reason')[0];
  assert.equal(hidden.hidden, true);
  const shown = byClass(render.appointmentNodes(doc, appointment(), options({showReason: true}).opts), 'sw-appt-reason')[0];
  assert.equal(shown.hidden, false);
});

test('a restricted appointment shows only that the time is taken', () => {
  const doc = fakeDocument();
  const nodes = render.appointmentNodes(doc, appointment({restricted: true}), options().opts);
  assert.equal(nodes.map(node => node.textContent).join(''), 'Occupied (Restricted)');
  assert.equal(byClass(nodes, 'sw-appt')[0].getAttribute('data-sw-appointment'), null, 'a restricted block names no appointment');
  assert.deepEqual(render.tooltipLines(appointment({restricted: true, tooltip: [{kind: 'name', text: 'FAKE'}]}), true), []);
});

test('editLink returns the edit address only when it stays in the application', () => {
  assert.equal(render.editLink(appointment(), '/carlos').url, '/carlos/appointment/appointmentcontrol?appointment_no=1');
  assert.equal(render.editLink(appointment({links: [{kind: 'edit', url: 'https://evil.example/'}]}), '/carlos'), null);
  assert.equal(render.editLink(null, '/carlos'), null);
});

test('the short tooltip keeps only the name and the time, whatever else the server sends', () => {
  const kinds = ['name', 'time', 'type', 'reason', 'notes', 'tickler', 'alert', 'patientNotes', 'prevention',
    'FAKE-future-kind'];
  const lines = kinds.map(kind => ({kind, text: 'FAKE ' + kind}));
  assert.deepEqual(render.tooltipLines({tooltip: lines}, false).map(line => line.kind), ['name', 'time']);
  assert.deepEqual(render.tooltipLines({tooltip: lines}, true).map(line => line.kind), kinds);
  assert.deepEqual(render.tooltipLines({tooltip: [{kind: 'toString', text: 'FAKE'}]}, false), [],
    'an inherited property name is not an allowed kind');
  const nodes = render.tooltipNodes(fakeDocument(), [{kind: 'name', text: '<b>FAKE</b>'}]);
  assert.equal(nodes[0].textContent, '<b>FAKE</b>');
  assert.equal(nodes[0].className, 'sw-tooltip-line sw-tooltip-name');
});

test('a provider header offers week, links, zoom, the count and the schedule state', () => {
  const doc = fakeDocument();
  const calls = [];
  const resource = {id: '101', title: 'FAKE-DOCTOR, SAM', links: [
    {kind: 'daySheet', url: '/carlos/report/displayDaysheet?provider_no=101', label: 'DS', title: 'Day sheet'},
    {kind: 'flip', url: '/carlos/schedule/scheduleflipview?provider_no=101', title: 'Flip view'},
    {kind: 'search', url: 'https://evil.example/', label: 'S'}]};
  const nodes = render.resourceHeaderNodes(doc, resource, {count: 4, scheduled: false}, {
    label, contextPath: '/carlos', zoomed: false, toggleReasonByProvider: true, reasonShown: () => true,
    open: link => calls.push('open:' + link.kind), week: id => calls.push('week:' + id), zoom: id => calls.push('zoom:' + id),
    flip: link => calls.push('flip:' + link.kind), toggleReason: id => calls.push('reason:' + id)});
  const name = byClass(nodes, 'sw-resource-name')[0];
  assert.equal(name.textContent, 'FAKE-DOCTOR, SAM (4)');
  assert.equal(name.title, 'zoom view');
  assert.equal(byClass(nodes, 'sw-header-search').length, 0, 'a link out of the application is not offered');
  assert.equal(byClass(nodes, 'sw-not-scheduled')[0].textContent, '[not on Schedule]');
  assert.equal(byClass(nodes, 'sw-reason-toggle')[0].getAttribute('aria-pressed'), 'true');
  byClass(nodes, 'sw-header-button')[0].fire('click');
  byClass(nodes, 'sw-header-daySheet')[0].fire('click');
  byClass(nodes, 'sw-flip')[0].fire('click');
  name.fire('click');
  name.fire('dblclick');
  byClass(nodes, 'sw-reason-toggle')[0].fire('click');
  assert.deepEqual(calls, ['week:101', 'open:daySheet', 'flip:flip', 'zoom:101', 'flip:flip', 'reason:101']);
});

test('a zoomed header offers the way back, and a scheduled one does not say otherwise', () => {
  const doc = fakeDocument();
  const nodes = render.resourceHeaderNodes(doc, {id: '1', title: 'FAKE'}, {count: 0, scheduled: true}, {
    label, contextPath: '/carlos', zoomed: true, toggleReasonByProvider: false});
  assert.equal(byClass(nodes, 'sw-resource-name')[0].title, 'View all providers in the group');
  assert.equal(byClass(nodes, 'sw-not-scheduled').length, 0);
  assert.equal(byClass(nodes, 'sw-reason-toggle').length, 0);
  assert.equal(byClass(nodes, 'sw-resource-name')[0].listens('dblclick'), false);
});

test('template and shift labels are text with safe colours', () => {
  const doc = fakeDocument();
  const code = render.templateNodes(doc, {code: '<', description: 'FAKE <template>'})[0];
  assert.equal(code.textContent, '<');
  assert.equal(code.title, 'FAKE <template>');
  const shift = render.shiftNodes(doc, {title: 'FAKE-DOCTOR', template: 'AM', siteShort: 'N', site: 'FAKE North',
    siteColour: 'url(javascript:alert(1))'})[0];
  assert.equal(shift.textContent, 'FAKE-DOCTORAMN');
  assert.equal(byClass([shift], 'sw-shift-site')[0].style.backgroundColor, undefined);
  assert.equal(byClass([shift], 'sw-shift-site')[0].title, 'FAKE North');
});

test('slotRangeTitle prints the legacy time column hover text', () => {
  assert.equal(render.slotRangeTitle(9 * 60, 15), '09:00am - 09:14am');
  assert.equal(render.slotRangeTitle(12 * 60 + 30, 30), '12:30pm - 12:59pm');
  assert.equal(render.slotRangeTitle(13 * 60 + 45, 15), '01:45pm - 01:59pm');
  assert.equal(render.slotRangeTitle(0, 60), '00:00am - 00:59am');
  assert.equal(render.slotRangeTitle(23 * 60 + 50, 15), '11:50pm - 00:04am');
  assert.equal(render.slotRangeTitle(9 * 60, 0), '09:00am - 09:00am');
});

test('the month strip lays a month out by week, with week and day links only when they may open', () => {
  const doc = fakeDocument();
  const weeks = [];
  const days = [];
  const weekdays = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
  // December 2026 starts on a Tuesday and has 31 days: five rows.
  const table = render.miniMonthGrid(doc, 2026, 11, {weekdays, weekLabel: 'Week', weekTitle: 'Week view',
    highlightDay: 21, onWeek: (date) => weeks.push(date), onDay: (date) => days.push(date)});
  const head = all([table], node => node.tagName === 'TH' && node.scope === 'col');
  assert.deepEqual(head.map(node => node.textContent), ['Week'].concat(weekdays));
  assert.equal(head[1].className, 'sw-dow-sun');
  assert.equal(head[7].className, 'sw-dow-sat');

  const rows = all([table], node => node.tagName === 'TR').slice(1);
  assert.equal(rows.length, 5);
  assert.equal(byClass(rows[0].childNodes, 'sw-mini-blank').length, 2, 'Sunday and Monday belong to November');
  assert.equal(byClass(rows[4].childNodes, 'sw-mini-blank').length, 2, 'Friday and Saturday belong to January');

  const weekLinks = byClass([table], 'sw-mini-week').map(cell => cell.childNodes[0]);
  assert.deepEqual(weekLinks.map(link => link.textContent), ['1', '2', '3', '4', '5']);
  assert.equal(weekLinks[0].title, 'Week view');
  weekLinks.forEach(link => link.fire('click'));
  assert.deepEqual(weeks.map(date => date.getDate()), [1, 6, 13, 20, 27], 'each row opens its own week');

  const current = byClass([table], 'sw-mini-current');
  assert.equal(current.length, 1);
  assert.equal(current[0].textContent, '21');
  byClass([table], 'sw-mini-day')[14].childNodes[0].fire('click');
  assert.deepEqual([days[0].getFullYear(), days[0].getMonth(), days[0].getDate()], [2026, 11, 15]);

  const plain = render.miniMonthGrid(doc, 2026, 11, {weekdays, weekLabel: 'Week', highlightDay: 21});
  assert.equal(byClass([plain], 'sw-mini-link').length, 0, 'a login that may not open them sees plain numbers');
  assert.equal(byClass([plain], 'sw-mini-text').length, 5 + 31);
});
