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
      fire(type, extra) {
        let prevented = false;
        const event = Object.assign({preventDefault() {prevented = true;}, stopPropagation() {}}, extra);
        (listeners[type] || []).forEach(listener => listener(event));
        return prevented;
      },
      /** Whether a key press here reaches the appointment around it. */
      passes(key) {
        let stopped = false;
        node.fire('keydown', {key, stopPropagation() {stopped = true;}});
        return !stopped;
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
  assert.equal(ok('/wiki/index.html?p=1', 'quickLink'), true, 'another page of this server, as the server allows');
  assert.equal(ok('//evil.example/x', 'quickLink'), false);
  assert.equal(ok('javascript:alert(1)', 'quickLink'), false);
  assert.equal(ok('data:text/html,x', 'quickLink'), false);
  assert.equal(ok('/carlos/x\\y'), false);
  assert.equal(ok('/carlos/x\u0000'), false);
  assert.equal(render.openable(null, '/carlos'), false);
  assert.equal(render.openable({url: ''}, '/carlos'), false);
});

test('the clock helpers print the local wall-clock day and minute', () => {
  const date = new Date(Date.UTC(2026, 11, 21, 9, 5));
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
  assert.equal(byClass(nodes, 'sw-doctor-chip').length, 0, 'an unsafe colour is dropped');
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

test('the most responsible provider\'s colour is a swatch, and the name keeps its own colour', () => {
  const nodes = render.appointmentNodes(fakeDocument(), appointment({background: '#FDFEC7', doctorColour: '#FFFFCC'}), options().opts);
  assert.equal(byClass(nodes, 'sw-doctor-chip')[0].style.backgroundColor, '#FFFFCC');
  assert.equal(byClass(nodes, 'sw-appt-name')[0].style.color, undefined, 'it could not be read on a like status colour');
});

test('Enter and Space on a control of an appointment stay with it, and other keys pass', () => {
  const nodes = render.appointmentNodes(fakeDocument(), appointment({badges: [{kind: 'tickler', text: '!', title: 'FAKE'}],
    links: [{kind: 'master', url: '/carlos/demographic/DemographicEdit', label: 'M'},
      {kind: 'tickler', url: '/carlos/tickler/ViewTicklerMain?demoview=1'}]}), options().opts);
  const controls = byClass(nodes, 'sw-link').concat(byClass(nodes, 'sw-status'), byClass(nodes, 'sw-appt-more'));
  assert.equal(controls.length, 4);
  for (const control of controls) {
    assert.equal(control.passes('Enter'), false, control.className + ': the appointment would open its edit form');
    assert.equal(control.passes(' '), false, control.className);
    assert.equal(control.passes('Tab'), true, control.className);
  }
});

test('the tickler sign opens the patient\'s ticklers, and is plain text without a link', () => {
  const doc = fakeDocument();
  const badges = [{kind: 'tickler', text: '!', title: 'Tickler Msg: FAKE follow-up'}];
  const link = {kind: 'tickler', url: '/carlos/tickler/ViewTicklerMain?demoview=42', width: 1200, height: 800};
  const {calls, opts} = options();
  const nodes = render.appointmentNodes(doc, appointment({badges, links: [link]}), opts);
  const sign = byClass(nodes, 'sw-badge-tickler')[0];
  assert.deepEqual([sign.tagName, sign.href, sign.textContent], ['A', link.url, '!']);
  assert.deepEqual([sign.title, sign.getAttribute('aria-label')], ['Tickler', 'Tickler'], 'reasons are hidden: only its kind');
  assert.equal(byClass(nodes, 'sw-appt-links').length, 0, 'it is not listed among the letters');
  sign.fire('click');
  assert.deepEqual(calls.open, ['tickler']);

  const plain = render.appointmentNodes(doc, appointment({badges, links: []}), opts);
  assert.equal(byClass(plain, 'sw-badge-tickler')[0].tagName, 'SPAN');
});

test('the critical and birthday icons say what they mean', () => {
  const nodes = render.appointmentNodes(fakeDocument(), appointment({urgency: 'critical'}), options().opts);
  for (const [name, meaning] of [['sw-urgent', 'Critical appointment'], ['sw-birthday', "Patient's birthday"]]) {
    const icon = byClass(nodes, name)[0];
    assert.deepEqual([icon.getAttribute('role'), icon.getAttribute('aria-label'), icon.title], ['img', meaning, meaning]);
  }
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

test('showReasons hides and shows in place all that the reason setting decides, and gives a dead link no address', async () => {
  const doc = fakeDocument();
  const url = '/carlos/encounter/IncomingEncounter?demographicNo=7&reason=FAKE+reason&reasonCode=17';
  const dto = appointment({reason: 'FAKE reason', badges: [
    {kind: 'prevention', text: '', title: 'FAKE vaccine is overdue'},
    {kind: 'tickler', text: '!', title: 'Tickler Msg: FAKE tickler'},
    {kind: 'notes', text: 'N', title: 'FAKE note'},
    {kind: 'version', text: 'V', title: 'FAKE version'},
    {kind: 'later', text: '?', title: 'FAKE text of a kind added later'}
  ], links: [{kind: 'encounter', label: 'E', url}, {kind: 'billing', label: 'B', url: '/carlos/billing?reason=FAKE+reason'},
    {kind: 'tickler', label: '', url: '/carlos/tickler/ticklerMain?demoview=7'}]});
  const setting = options();
  const read = (nodes) => all(nodes, () => true).map((node) => [node.className, node.title || '', node.alt || '',
    node.href || '', node.hidden, node.getAttribute('aria-label')]);
  const drawnWith = (showReason) => {
    setting.opts.showReason = showReason;
    return render.appointmentNodes(doc, dto, setting.opts);
  };
  const cell = drawnWith(true);
  render.showReasons(cell[0], false);
  assert.deepEqual(read(cell), read(drawnWith(false)), 'as if it had been drawn with the reasons hidden');
  assert.ok(!read(cell).some((part) => /FAKE\+reason|overdue|FAKE tickler|FAKE note|added later/.test(part.join(' '))));

  const encounter = byClass(cell, 'sw-link-encounter')[0];
  encounter.fire('auxclick', {button: 1});
  assert.equal(encounter.href, url, 'still opened whole by hand');
  await new Promise((resolve) => setTimeout(resolve, 5));
  assert.doesNotMatch(encounter.href, /FAKE/);

  const billing = byClass(cell, 'sw-link-billing')[0];
  billing.setAttribute('aria-disabled', 'true');
  billing.href = '';
  render.showReasons(cell[0], true);
  assert.equal(billing.href, '', 'a link that waits for the next reading of the schedule stays dead');
  assert.equal(encounter.href, url);
  assert.equal(byClass(cell, 'sw-appt-reason')[0].hidden, false);
  assert.equal(byClass(cell, 'sw-prevention-icon')[0].alt, 'FAKE vaccine is overdue');
});

test('a link the page holds back opens neither by hand nor from the menu, and one it lets go does', () => {
  const doc = fakeDocument();
  let held = true;
  const setting = options({held: (link) => held && link.kind === 'encounter'});
  const cell = render.appointmentNodes(doc, appointment({links: [
    {kind: 'encounter', label: 'E', url: '/carlos/encounter/IncomingEncounter?demographicNo=7'},
    {kind: 'rx', label: 'Rx', url: '/carlos/oscarRx/choosePatient?demographicNo=7'}]}), setting.opts);
  const opens = (kind, type) => {
    let kept = true;
    byClass(cell, 'sw-link-' + kind)[0].fire(type, {button: 1, preventDefault: () => { kept = false; }});
    return kept;
  };
  for (const type of ['auxclick', 'contextmenu']) {
    held = true;
    const before = setting.calls.open.length;
    assert.equal(opens('encounter', type), false, type);
    assert.equal(setting.calls.open.length, before + 1, 'and it says why, as its click does');
    assert.equal(opens('rx', type), true, 'a link to the patient does not name the time');
    held = false;
    assert.equal(opens('encounter', type), true);
    assert.equal(setting.calls.open.length, before + 1);
  }
});

test('reversing a bill is a button with no address to open by hand', () => {
  const doc = fakeDocument();
  const setting = options();
  const cell = render.appointmentNodes(doc, appointment({links: [
    {kind: 'unbill', label: '-B', title: 'FAKE unbill', url: '/carlos/billing/CA/ON/BillingDeleteWithoutNo?appointment_no=1'},
    {kind: 'rx', label: 'Rx', url: '/carlos/oscarRx/choosePatient?demographicNo=7'}]}), setting.opts);
  const unbill = byClass(cell, 'sw-link-unbill')[0];
  assert.equal(unbill.tagName.toLowerCase(), 'button', 'the server takes it only as a POST, after the question');
  assert.equal(unbill.type, 'button');
  assert.equal(unbill.href, undefined);
  assert.equal(unbill.textContent, '-B');
  assert.equal(unbill.title, 'FAKE unbill');
  assert.equal(unbill.getAttribute('data-sw-control'), 'unbill -B');
  assert.equal(unbill.fire('click'), true, 'the visit under it does not open');
  assert.equal(setting.calls.open.length, 1);
  assert.equal(byClass(cell, 'sw-link-rx')[0].tagName.toLowerCase(), 'a');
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
  const nodes = render.appointmentNodes(doc, appointment({restricted: true, start: '2026-12-21T09:00:00',
    end: '2026-12-21T09:15:00'}), options().opts);
  assert.equal(nodes.map(node => node.textContent).join(''), '09:00-09:15 Occupied (Restricted)');
  assert.equal(byClass(nodes, 'sw-appt')[0].getAttribute('data-sw-appointment'), null, 'a restricted block names no appointment');
  assert.deepEqual(render.tooltipLines(appointment({restricted: true, tooltip: [{kind: 'name', text: 'FAKE'}]}), true), []);
});

test('a screen reader hears the time and the whole name, where the cell shows a cut one', () => {
  const nodes = render.appointmentNodes(fakeDocument(), appointment({name: 'FAKE-Montgo', age: '40 years', tooltip: [
    {kind: 'name', text: 'FAKE-Montgomery, Alice - 40 years'}, {kind: 'time', text: '09:00 - 09:15'}]}), options().opts);
  assert.equal(byClass(nodes, 'sw-spoken')[0].textContent, '09:00 - 09:15 FAKE-Montgomery, Alice - 40 years ');
  for (const name of ['sw-appt-name', 'sw-appt-age']) {
    assert.equal(byClass(nodes, name)[0].getAttribute('aria-hidden'), 'true', name + ' would be heard twice');
  }
});

test('a link pointed at shows neither a hidden reason nor a health number, and opens with both', async () => {
  const links = [
    {kind: 'encounter', label: 'E', url: '/carlos/encounter/IncomingEncounter?demographicNo=7&reason=FAKE+reason&reasonCode=17&status=t'},
    {kind: 'quickLink', label: 'Q', url: 'https://quick.example/?hin=FAKE-HIN', warning: 'FAKE warning'},
    {kind: 'rx', label: 'Rx', url: '/carlos/oscarRx/choosePatient?demographicNo=7'}
  ];
  const address = (nodes, kind) => byClass(nodes, 'sw-link-' + kind)[0];
  const draw = (showReason) => {
    const drawn = options();
    drawn.opts.showReason = showReason;
    return render.appointmentNodes(fakeDocument(), appointment({links}), drawn.opts);
  };
  const hidden = draw(false);
  assert.equal(address(hidden, 'encounter').href, '/carlos/encounter/IncomingEncounter?demographicNo=7&reason=&reasonCode=&status=t');
  assert.equal(address(hidden, 'rx').href, links[2].url);
  const shown = draw(true);
  assert.equal(address(shown, 'encounter').href, links[0].url, 'it is on the screen already');
  for (const nodes of [hidden, shown]) assert.equal(address(nodes, 'quickLink').href, '#');

  for (const [kind, url] of [['encounter', links[0].url], ['quickLink', links[1].url]]) {
    for (const type of ['auxclick', 'contextmenu']) {
      const anchor = address(hidden, kind);
      const before = anchor.href;
      anchor.fire(type, {button: 1});
      assert.equal(anchor.href, url, 'a new tab opened by hand gets the whole address');
      await new Promise((resolve) => setTimeout(resolve, 5));
      assert.equal(anchor.href, before);
    }
  }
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
  assert.deepEqual(byClass(nodes, 'sw-header-button').map((button) => button.getAttribute('aria-label')),
    ['Week view', 'Day sheet', 'Flip view', 'Expand Reason'].map((title) => title + ' \u2014 FAKE-DOCTOR, SAM'),
    'each says whose it is: every column has the same ones');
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
  const day = {start: '2026-12-21T09:00:00', end: '2026-12-21T09:15:00'};
  const grid = {slotMinutes: 15, slotMinTime: '08:00:00', slotMaxTime: '19:00:00'};
  const [code] = render.templateNodes(doc, {...day, code: '<', description: 'FAKE <template>', colour: 'url(x)'}, grid)[0].childNodes;
  assert.equal(code.textContent, '<');
  assert.equal(code.title, 'FAKE <template>, 09:00am - 09:14am');
  assert.equal(code.style.backgroundColor, '#486ebd', 'an unsafe colour is dropped');
  const shift = render.shiftNodes(doc, {title: 'FAKE-DOCTOR', template: 'AM', siteShort: 'N', site: 'FAKE North',
    siteColour: 'url(javascript:alert(1))'})[0];
  assert.equal(shift.textContent, 'FAKE-DOCTORAMN');
  assert.equal(byClass([shift], 'sw-shift-site')[0].style.backgroundColor, undefined);
  assert.equal(byClass([shift], 'sw-shift-site')[0].title, 'FAKE North');
});

test('the template strip has the code on every slot it covers, sized by the minutes of each', () => {
  const doc = fakeDocument();
  const cells = (template, grid, row) => render.templateNodes(doc, Object.assign({code: 'V', colour: '#FFF68F'}, template), grid, row)[0];
  const grid = {slotMinutes: 15, slotMinTime: '08:00:00', slotMaxTime: '19:00:00'};
  const hour = cells({start: '2026-12-21T09:00:00', end: '2026-12-21T10:00:00'}, grid);
  assert.deepEqual(hour.childNodes.map((cell) => [cell.textContent, cell.style.backgroundColor, cell.style.flexGrow]),
    Array(4).fill(['V', '#FFF68F', '15']));
  const clipped = cells({start: '2026-12-21T07:30:00', end: '2026-12-21T09:15:00'}, Object.assign({}, grid, {slotMinutes: 30}));
  assert.deepEqual(clipped.childNodes.map((cell) => cell.style.flexGrow), ['30', '30', '15'], 'from the first slot shown');
  const midnight = cells({start: '2026-12-21T23:30:00', end: '2026-12-22T00:00:00'}, {slotMinutes: 30, slotMinTime: '08:00:00', slotMaxTime: '24:00:00'});
  assert.deepEqual(midnight.childNodes.map((cell) => cell.title), ['11:30pm - 11:59pm']);
  const plain = cells({start: '2026-12-21T09:00:00', end: '2026-12-21T09:15:00', colour: null}, grid, true);
  assert.equal(byClass([plain], 'sw-template-plain').length, 1, 'a code without a colour still has a band');
  assert.equal(byClass([cells({start: '2026-12-21T09:00:00', end: '2026-12-21T09:15:00', colour: '#486EBD'}, grid)],
    'sw-template-plain').length, 1, 'the server names the default colour too');
  assert.equal(byClass([hour], 'sw-template-plain').length, 0);
  assert.ok(plain.classList.contains('sw-template-row'));
});

test('a column\'s own slots are lines with their times, the last cut at the end of the day', () => {
  const rows = render.slotNodes(fakeDocument(), 25, {slotMinTime: '08:00:00', slotMaxTime: '09:00:00'})[0].childNodes;
  assert.deepEqual(rows.map((row) => [row.textContent, row.style.flexGrow]), [['08:00', '25'], ['08:25', '25'], ['08:50', '10']]);
  assert.deepEqual(rows.map((row) => byClass([row], 'sw-time-00').length), [1, 0, 0]);
});

test('slotRangeTitle prints the legacy time column hover text', () => {
  assert.equal(render.slotRangeTitle(9 * 60, 15), '09:00am - 09:14am');
  assert.equal(render.slotRangeTitle(12 * 60 + 30, 30), '12:30pm - 12:59pm');
  assert.equal(render.slotRangeTitle(13 * 60 + 45, 15), '01:45pm - 01:59pm');
  assert.equal(render.slotRangeTitle(0, 60), '00:00am - 00:59am');
  assert.equal(render.slotRangeTitle(23 * 60 + 50, 15), '11:50pm - 11:59pm', 'a slot ends with its day');
  assert.equal(render.slotRangeTitle(9 * 60, 0), '09:00am - 09:00am');
});

test('the month strip lays a month out by week, with week and day links only when they may open', () => {
  const doc = fakeDocument();
  const weeks = [];
  const days = [];
  const weekdays = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
  // December 2026 starts on a Tuesday and has 31 days: five rows.
  const table = render.miniMonthGrid(doc, 2026, 11, {weekdays, weekLabel: 'Week', weekTitle: 'Week view',
    highlightDay: 21, onWeek: (date) => weeks.push(date), onDay: (date) => days.push(date),
    weekName: (date, number) => 'FAKE week ' + number + ' of ' + render.isoDate(date), dayName: (date) => 'FAKE ' + render.isoDate(date)});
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
  assert.equal(weekLinks[1].getAttribute('aria-label'), 'FAKE week 2 of 2026-12-06');
  assert.equal(byClass([table], 'sw-mini-day')[0].childNodes[0].getAttribute('aria-label'), 'FAKE 2026-12-01');
  weekLinks.forEach(link => link.fire('click'));
  assert.deepEqual(weeks.map(date => date.getUTCDate()), [1, 6, 13, 20, 27], 'each row opens its own week');

  const current = byClass([table], 'sw-mini-current');
  assert.equal(current.length, 1);
  assert.equal(current[0].textContent, '21');
  byClass([table], 'sw-mini-day')[14].childNodes[0].fire('click');
  assert.deepEqual([days[0].getUTCFullYear(), days[0].getUTCMonth(), days[0].getUTCDate()], [2026, 11, 15]);

  const plain = render.miniMonthGrid(doc, 2026, 11, {weekdays, weekLabel: 'Week', highlightDay: 21});
  assert.equal(byClass([plain], 'sw-mini-link').length, 0, 'a login that may not open them sees plain numbers');
  assert.equal(byClass([plain], 'sw-mini-text').length, 5 + 31);
});

test('every control names itself, so that the focus can find it again, and the "..." is for the mouse alone', () => {
  const opts = {contextPath: '/carlos', canEdit: true, showReason: true, label: (key, fallback) => fallback, open() {}, changeStatus() {}};
  const nodes = render.appointmentNodes(fakeDocument(), {id: 'a-1', status: 't', nextStatus: 'H', statusIcon: 'images/starbill.gif',
    name: 'FAKE-PATIENT', badges: [], links: [{kind: 'encounter', label: 'E', url: '/carlos/e'},
      {kind: 'form', label: 'F1', url: '/carlos/f1'}, {kind: 'form', label: 'F2', url: '/carlos/f2'}]}, opts);
  const controls = all(nodes, node => ['A', 'BUTTON'].includes(node.tagName));
  assert.deepEqual(controls.map(node => node.getAttribute('data-sw-control')), ['status', 'encounter E', 'form F1', 'form F2', null]);
  const more = controls.at(-1);
  assert.equal(more.getAttribute('data-sw-more'), 'true');
  assert.equal(more.tabIndex, -1, 'the keyboard opens the line by coming to the visit');
  assert.equal(more.getAttribute('aria-hidden'), 'true', 'a screen reader reads the whole line in any case');
});

/** The paper's rows as text: the time, then each column's cell. */
function paperRows(columns, grid = {slotMinTime: '09:00:00', slotMaxTime: '10:00:00', slotMinutes: 15}) {
  const doc = fakeDocument();
  const table = render.paperTable(doc, grid, columns.map(column => Object.assign({heading: [], scheduled: true, templates: [],
    visits: []}, column, {visits: (column.visits || []).map(visit => Object.assign({name: visit.text, nodes: [doc.createTextNode(visit.text)]}, visit))})));
  const rows = all([table], node => node.tagName === 'TR');
  assert.equal(table.childNodes[0].tagName, 'THEAD', 'only a table head is repeated on every sheet');
  return rows.slice(1).map(row => row.childNodes.map(cell => cell.textContent).join(' | '));
}

test('on paper every slot is a row, and a visit is in the row it starts in', () => {
  const at = (start, end, text) => ({start: '2026-12-21T' + start + ':00', end: '2026-12-21T' + end + ':00', text});
  assert.deepEqual(paperRows([
    {visits: [at('09:00', '09:15', 'FAKE-A'), at('09:00', '09:15', 'FAKE-B')]},
    {visits: [at('09:15', '09:45', 'FAKE-C'), at('09:35', '09:40', 'FAKE-D')]}
  ]), [
    '09:00 | FAKE-AFAKE-B | ',
    '09:15 |  | 09:15\u201309:45FAKE-C',
    // The rest of a long visit is not free, and one that is not on a slot's line says when it is.
    '09:30 |  | \u2193 FAKE-C09:35\u201309:40FAKE-D',
    '09:45 |  | '
  ]);
});

test('on paper a visit outside the hours shown is in the row nearest it, with its own time', () => {
  assert.deepEqual(paperRows([{visits: [
    {start: '2026-12-21T07:30:00', end: '2026-12-21T07:45:00', text: 'FAKE-EARLY'},
    {start: '2026-12-21T23:45:00', end: '2026-12-22T00:00:00', text: 'FAKE-LATE'}
  ]}]), ['09:00 | 07:30\u201307:45FAKE-EARLY', '09:15 | ', '09:30 | ', '09:45 | 23:45\u201324:00FAKE-LATE']);
});

test('on paper each slot of a template interval has its code, and a last slot that is cut short its row', () => {
  assert.deepEqual(paperRows([{templates: [{code: '1', start: '2026-12-21T09:15:00', end: '2026-12-21T09:45:00'},
    {code: 'L', start: '2026-12-21T09:45:00', end: '2026-12-22T00:00:00'}]}],
  {slotMinTime: '09:00:00', slotMaxTime: '10:05:00', slotMinutes: 15}),
  ['09:00 | ', '09:15 | 1', '09:30 | 1', '09:45 | L', '10:00 | L']);
  assert.equal(paperRows([{}], {slotMinTime: '09:00:00', slotMaxTime: '10:00:00', slotMinutes: 0}).length, 4,
    'a slot length that is missing does not hang the page');
});

test('a blocked quick link shows its explanation without opening a destination or the appointment', () => {
  const {opts, calls} = options();
  const links = [{kind: 'blockedQuickLink', label: 'FAKE', title: 'Requires HTTPS'}];
  const nodes = render.appointmentNodes(fakeDocument(), appointment({links}), opts);
  const [blocked] = byClass(nodes, 'sw-blocked-quick-link');
  assert.equal(blocked.textContent, 'FAKE');
  assert.equal(blocked.title, 'Requires HTTPS');
  assert.equal(blocked.getAttribute('aria-disabled'), 'true');
  assert.equal(blocked.href, undefined);
  let stopped = false;
  blocked.fire('click', {stopPropagation() {stopped = true;}});
  assert.equal(stopped, true);
  assert.deepEqual(calls.open, []);
});
