/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * Schedule Workspace (#7452): the legacy popup features, the window paths that never open as a
 * tab, and the copy of the inbox count fragment into the top menu. The fragment is the server's
 * own HTML, but the page copies only counts, the alert class and the scratch pad icon from it, so
 * it can never add a link, a handler or a script.
 */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const sync = require('../src/main/webapp/js/schedule-workspace/workspace-sync');

test('features are the legacy popup window features', () => {
  assert.equal(sync.features(600, 860),
    'height=600,width=860,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=0,left=0');
});

test('normalizeMode keeps the three navigation modes and defaults to popups', () => {
  assert.equal(sync.normalizeMode('tab'), 'tab');
  assert.equal(sync.normalizeMode('focused'), 'focused');
  for (const mode of ['popup', undefined, null, 'TAB', 'window']) {
    assert.equal(sync.normalizeMode(mode), 'popup', String(mode));
  }
});

test('forcedWindow keeps the legacy always-a-window pages out of tabs', () => {
  for (const url of ['/carlos/share/CalendarPopup?urlfrom=x', '/carlos/share/CalendarPopup.jsp',
    '/carlos/scratch/Scratch', '/carlos/tickler/ViewAddTickler',
    '/carlos/tickler/ForwardDemographicTickler?demographic_no=1', '/carlos/provider/ViewProviderPreference#x',
    '/carlos/appointment/addappointment?provider_no=999998', '/carlos/appointment/editappointment?appointment_no=1',
    '/carlos/appointment/appointmentsearch', '/carlos/provider/ViewReceptionistFindProvider?pyear=2026']) {
    assert.equal(sync.forcedWindow(url), true, url);
  }
  for (const url of ['/carlos/encounter/IncomingEncounter?x=Scratch', '/carlos/appointment/FAKEaddappointment',
    '/carlos/tickler/ticklerMain', '/carlos/appointment/addappointment/x']) {
    assert.equal(sync.forcedWindow(url), false, url);
  }
});

test('forcedWindow adds the shared isForceWindowUrl list to its own when the page has it', () => {
  const saved = globalThis.isForceWindowUrl;
  try {
    globalThis.isForceWindowUrl = url => url === '/carlos/only-this';
    assert.equal(sync.forcedWindow('/carlos/only-this'), true);
    assert.equal(sync.forcedWindow('/carlos/share/CalendarPopup'), true, 'its own list still applies');
    assert.equal(sync.forcedWindow('/carlos/tickler/ticklerMain'), false);
    globalThis.isForceWindowUrl = () => {throw new Error('broken');};
    assert.equal(sync.forcedWindow('/carlos/share/CalendarPopup'), true);
    assert.equal(sync.forcedWindow('/carlos/tickler/ticklerMain'), false);
  } finally {
    if (saved === undefined) delete globalThis.isForceWindowUrl;
    else globalThis.isForceWindowUrl = saved;
  }
});

// Parsed fragment nodes: what DOMParser would hand copyAllowed.
const text = value => ({nodeType: 3, nodeValue: value, textContent: value, childNodes: []});
const comment = value => ({nodeType: 8, nodeValue: value, textContent: value, childNodes: []});
function element(tag, attributes, children = []) {
  return {
    nodeType: 1, tagName: tag.toUpperCase(), childNodes: children,
    getAttribute: name => (Object.prototype.hasOwnProperty.call(attributes, name) ? attributes[name] : null),
    get textContent() {return children.map(child => child.textContent).join('');}
  };
}

/** The page the copy goes into: createElement/createTextNode and the ids already on it. */
function target(existingIds = []) {
  const make = tag => ({nodeType: 1, tagName: tag.toUpperCase(), childNodes: [], className: '', id: '', title: '',
    appendChild(child) {this.childNodes.push(child); return child;}});
  return {
    createElement: make,
    createTextNode: value => ({nodeType: 3, nodeValue: value}),
    getElementById: id => (existingIds.includes(id) ? {} : null),
    root: make('div')
  };
}

function describe(node) {
  if (node.nodeType === 3) return node.nodeValue;
  const parts = [node.tagName.toLowerCase()];
  for (const name of ['id', 'className', 'title', 'src', 'alt']) {
    if (node[name]) parts.push(name + '=' + node[name]);
  }
  return '<' + parts.join(' ') + '>' + node.childNodes.map(describe).join('') + '</>';
}

test('copyAllowed keeps the counts, the alert class and the scratch pad icon', () => {
  const doc = target();
  const fragment = element('body', {}, [
    element('span', {'class': 'tabalert other', id: 'totalMessageCount', title: 'FAKE unread', onclick: 'steal()'},
      [text('Msg'), element('sup', {}, [text('3')])]),
    element('img', {src: '../images/notepad.gif', title: 'Scratch pad', onerror: 'steal()'})
  ]);
  sync.copyAllowed(doc, fragment, doc.root, '/carlos');
  assert.deepEqual(doc.root.childNodes.map(describe), [
    '<span id=totalMessageCount className=tabalert title=FAKE unread>Msg<sup>3</></>',
    '<img title=Scratch pad src=/carlos/images/notepad.gif alt=Scratch pad></>'
  ]);
});

test('copyAllowed turns every other element into its text and drops comments', () => {
  const doc = target();
  const fragment = element('body', {}, [
    element('a', {href: 'javascript:steal()'}, [text('Lab')]),
    element('script', {}, [text('steal()')]),
    element('span', {'class': 'tabalertx', id: 'elsewhere'}, [element('b', {}, [text('!')])]),
    comment('hidden'),
    element('img', {src: 'https://evil.example/pixel.gif'}),
    element('img', {src: '/carlos/images/../../x.gif'}),
    element('img', {src: '/carlos/images/ok-1.png'})
  ]);
  sync.copyAllowed(doc, fragment, doc.root, '/carlos');
  assert.deepEqual(doc.root.childNodes.map(describe), [
    'Lab', 'steal()', '<span>!</>', '<img src=/carlos/images/ok-1.png></>'
  ]);
});

test('copyAllowed never gives a copy an id another element on the page already has', () => {
  const doc = target(['totalMessageCount']);
  sync.copyAllowed(doc, element('body', {}, [element('span', {id: 'totalMessageCount'}, [text('2')])]), doc.root, '/carlos');
  assert.equal(doc.root.childNodes[0].id, '');
});

test('replaceSlot empties the slot first so a refreshed count keeps its id', () => {
  const saved = globalThis.DOMParser;
  const parsedBody = element('body', {}, [element('span', {'class': 'tabalert', id: 'totalMessageCount'}, [text('5')])]);
  const removed = [];
  const slotChildren = [{id: 'totalMessageCount'}];
  const doc = {
    createElement: tag => ({nodeType: 1, tagName: tag.toUpperCase(), childNodes: [], className: '', id: '', title: '',
      appendChild(child) {this.childNodes.push(child); return child;}}),
    createTextNode: value => ({nodeType: 3, nodeValue: value}),
    createDocumentFragment() {return this.createElement('#fragment');},
    getElementById: id => slotChildren.find(child => child.id === id) || null
  };
  const slot = {
    get firstChild() {return slotChildren[0] || null;},
    removeChild(child) {removed.push(child); slotChildren.splice(slotChildren.indexOf(child), 1);},
    appendChild(fragment) {fragment.childNodes.forEach(child => slotChildren.push(child));}
  };
  try {
    globalThis.DOMParser = class {
      parseFromString(html, type) {
        assert.equal(type, 'text/html');
        assert.equal(html, '<body><span class="tabalert" id="totalMessageCount">5</span></body>');
        return {body: parsedBody};
      }
    };
    sync.replaceSlot(doc, slot, '<span class="tabalert" id="totalMessageCount">5</span>', '/carlos');
  } finally {
    if (saved === undefined) delete globalThis.DOMParser;
    else globalThis.DOMParser = saved;
  }
  assert.equal(removed.length, 1);
  assert.equal(slotChildren.length, 1);
  assert.equal(slotChildren[0].id, 'totalMessageCount');
  assert.equal(slotChildren[0].className, 'tabalert');
});

test('external tells a page on another site from one of CARLOS', () => {
  const base = 'https://emr.fake.example/carlos/schedule/workspace?mode=day';
  for (const url of ['/carlos/provider/x', 'ViewThing?a=1', 'https://emr.fake.example/carlos/x']) {
    assert.equal(sync.external(url, base), false, url);
  }
  for (const url of ['https://help.fake.example/', '//other.fake.example/x', '/\\other.fake.example/x',
    'http://emr.fake.example/carlos/x', 'https://emr.fake.example:8443/carlos/x', 'http://[bad']) {
    assert.equal(sync.external(url, base), true, url);
  }
});

test('a page on another site opens with noopener and no opener; a CARLOS page keeps its opener', (t) => {
  const opened = [];
  const saved = {open: globalThis.open, location: globalThis.location, document: globalThis.document,
    BroadcastChannel: globalThis.BroadcastChannel};
  const names = ['popupPage', 'popupPage2', 'popup', 'popUpEncounter', 'popupOscarRx', 'popupInboxManager',
    'newWindow', 'refresh', 'refresh1', 'applyScheduleNavigationPreference', 'refreshTabAlerts',
    'callRefreshTabAlerts', 'refreshAllTabAlerts'];
  const before = Object.fromEntries(names.map(name => [name, globalThis[name]]));
  t.after(() => {
    for (const [name, value] of Object.entries(Object.assign({}, saved, before))) {
      if (value === undefined) delete globalThis[name];
      else globalThis[name] = value;
    }
  });
  globalThis.location = {href: 'https://emr.fake.example/carlos/schedule/workspace'};
  globalThis.document = {};
  globalThis.BroadcastChannel = class {};
  globalThis.open = (url, name, features) => {
    const handle = {opener: null, focused: false, focus() {this.focused = true;}};
    opened.push({url, name, features, handle});
    return /noopener/.test(features || '') ? null : handle;
  };
  const popups = sync.install({config: {contextPath: '/carlos', navigationMode: 'popup'},
    refresh() {}, reloadPage() {}, notify() {}});

  assert.equal(popups.openWindow(700, 1024, 'https://help.fake.example/FAKE', 'apptProvider'), null);
  assert.match(opened[0].features, /^height=700,width=1024,.*,noopener$/);

  const own = popups.openWindow(700, 1024, '/carlos/provider/FAKE', 'apptProvider');
  assert.equal(opened[1].features, sync.features(700, 1024));
  assert.equal(own.opener, globalThis, 'a CARLOS popup can call refresh() on this page');
  assert.equal(own.focused, true);

  globalThis.applyScheduleNavigationPreference('tab');
  assert.equal(popups.openTab('https://help.fake.example/FAKE'), null);
  assert.deepEqual([opened[2].name, opened[2].features], ['_blank', 'noopener']);
});

/** A menu with a message and a lab count, whose requests the test answers one by one. */
function alertMenu(t) {
  const saved = {location: globalThis.location, document: globalThis.document, fetch: globalThis.fetch,
    DOMParser: globalThis.DOMParser, BroadcastChannel: globalThis.BroadcastChannel};
  const names = ['popupPage', 'popupPage2', 'popup', 'popUpEncounter', 'popupOscarRx', 'popupInboxManager',
    'newWindow', 'refresh', 'refresh1', 'applyScheduleNavigationPreference', 'refreshTabAlerts',
    'callRefreshTabAlerts', 'refreshAllTabAlerts'];
  const before = Object.fromEntries(names.map(name => [name, globalThis[name]]));
  t.after(() => {
    for (const [name, value] of Object.entries(Object.assign({}, saved, before))) {
      if (value === undefined) delete globalThis[name];
      else globalThis[name] = value;
    }
  });
  const slot = () => ({shown: '', get firstChild() {return null;},
    appendChild(fragment) {this.shown = fragment.childNodes.map(node => node.nodeValue).join('');}});
  const slots = {oscar_new_msg: slot(), oscar_new_lab: slot()};
  globalThis.location = {href: 'https://emr.fake.example/carlos/schedule/workspace'};
  globalThis.document = {
    getElementById: id => slots[id] || null,
    createTextNode: value => ({nodeType: 3, nodeValue: value}),
    createDocumentFragment: () => ({childNodes: [], appendChild(child) {this.childNodes.push(child);}})
  };
  globalThis.BroadcastChannel = class {};
  globalThis.DOMParser = class {
    parseFromString(html) {
      return {body: element('body', {}, [text(html.replace(/<\/?body>/g, ''))])};
    }
  };
  const requests = [];
  globalThis.fetch = (url, init) => new Promise((resolve, reject) => {
    // An aborted request fails, as the browser's own does.
    init.signal.addEventListener('abort', () => reject(new Error('FAKE abort')), {once: true});
    requests.push({url, signal: init.signal, reject, answer: body => resolve({ok: true, redirected: false,
      headers: {get: () => 'text/html;charset=UTF-8'}, text: async () => body})});
  });
  const notices = [];
  sync.install({config: {contextPath: '/carlos', navigationMode: 'popup'},
    refresh() {}, reloadPage() {}, notify: kind => notices.push(kind), clear: kind => notices.push('-' + kind)});
  return {slots, requests, notices};
}

test('an alert count overtaken by a newer one for the same slot is dropped', async (t) => {
  const {slots, requests, notices} = alertMenu(t);

  const older = globalThis.refreshTabAlerts('oscar_new_msg');
  const newer = globalThis.refreshTabAlerts('oscar_new_msg');
  const other = globalThis.refreshTabAlerts('oscar_new_lab');
  requests[1].answer('0');
  await newer;
  requests[0].answer('1');
  await older;
  requests[2].answer('4');
  await other;
  assert.equal(slots.oscar_new_msg.shown, '0', 'the older answer does not replace the newer count');
  assert.equal(slots.oscar_new_lab.shown, '4', 'another slot counts its own requests');

  const failing = globalThis.refreshTabAlerts('oscar_new_msg');
  const last = globalThis.refreshTabAlerts('oscar_new_msg');
  requests[4].answer('3');
  await last;
  requests[3].reject(new Error('FAKE network failure'));
  await failing;
  assert.equal(slots.oscar_new_msg.shown, '3');
  assert.deepEqual(notices, [], 'a failure already made good by a newer answer is not reported');

  const refreshed = async (id, body) => {
    const done = globalThis.refreshTabAlerts(id);
    if (body === undefined) requests.at(-1).reject(new Error('FAKE network failure'));
    else requests.at(-1).answer(body);
    await done;
  };
  await refreshed('oscar_new_msg');
  await refreshed('oscar_new_msg');
  await refreshed('oscar_new_lab');
  assert.deepEqual(notices, ['tabAlertsFailed'], 'one outage is said once, however many counts it stops');
  await refreshed('oscar_new_msg', '5');
  assert.deepEqual(notices, ['tabAlertsFailed'], 'the labs count is still an old one');
  await refreshed('oscar_new_lab', '6');
  assert.deepEqual(notices, ['tabAlertsFailed', '-tabAlertsFailed'], 'every count is current again');
  await refreshed('oscar_new_lab');
  assert.deepEqual(notices, ['tabAlertsFailed', '-tabAlertsFailed', 'tabAlertsFailed'], 'a second outage is said too');
});

test('an alert count slower than the refresh interval is still shown', async (t) => {
  const {slots, requests, notices} = alertMenu(t);
  const waiting = [1, 2, 3].map(() => globalThis.refreshTabAlerts('oscar_new_msg'));

  requests[0].answer('1');
  await waiting[0];
  assert.equal(slots.oscar_new_msg.shown, '1', 'later requests are on their way, and none has been answered');
  requests[2].answer('3');
  await waiting[2];
  requests[1].answer('2');
  await waiting[1];
  assert.equal(slots.oscar_new_msg.shown, '3', 'the newest answer stays');

  const older = globalThis.refreshTabAlerts('oscar_new_msg');
  const failing = globalThis.refreshTabAlerts('oscar_new_msg');
  requests[4].reject(new Error('FAKE network failure'));
  await failing;
  requests[3].answer('4');
  await older;
  assert.equal(slots.oscar_new_msg.shown, '4');
  assert.deepEqual(notices, ['tabAlertsFailed'], 'the latest request failed all the same');
});

test('a menu count that never answers is given up and said, even while a newer one waits', async (t) => {
  t.mock.timers.enable({apis: ['setTimeout']});
  const {slots, requests, notices} = alertMenu(t);

  const stalled = globalThis.refreshTabAlerts('oscar_new_msg');
  t.mock.timers.tick(30000);
  const newer = globalThis.refreshTabAlerts('oscar_new_msg');
  t.mock.timers.tick(30000);
  await stalled;
  assert.equal(requests[0].signal.aborted, true);
  assert.deepEqual(notices, ['tabAlertsFailed'], 'the count on the menu is an old one');
  assert.equal(requests[1].signal.aborted, false, 'the newer request has its own time');
  requests[1].answer('2');
  await newer;
  assert.equal(slots.oscar_new_msg.shown, '2');
  assert.deepEqual(notices, ['tabAlertsFailed', '-tabAlertsFailed'], 'its answer makes the count current again');
  t.mock.timers.tick(60000);
  assert.equal(requests[1].signal.aborted, false, 'an answered request has no time limit left');
});

test('the time limit of a menu count covers an answer that stops halfway', async (t) => {
  t.mock.timers.enable({apis: ['setTimeout']});
  const {requests, notices} = alertMenu(t);
  globalThis.fetch = async (url, init) => {
    requests.push({url});
    return {ok: true, redirected: false, headers: {get: () => 'text/html'},
      text: () => new Promise((resolve, reject) => {
        init.signal.addEventListener('abort', () => reject(new Error('FAKE abort')), {once: true});
      })};
  };

  const halfway = globalThis.refreshTabAlerts('oscar_new_lab');
  await new Promise(setImmediate);
  t.mock.timers.tick(60000);
  await halfway;
  assert.deepEqual(notices, ['tabAlertsFailed']);
});

test('install gives the top menu the saved mode and keeps it in step with later changes', (t) => {
  const saved = {location: globalThis.location, document: globalThis.document, BroadcastChannel: globalThis.BroadcastChannel};
  const names = ['popupPage', 'popupPage2', 'popup', 'popUpEncounter', 'popupOscarRx', 'popupInboxManager',
    'newWindow', 'refresh', 'refresh1', 'applyScheduleNavigationPreference', 'refreshTabAlerts',
    'callRefreshTabAlerts', 'refreshAllTabAlerts'];
  const before = Object.fromEntries(names.map(name => [name, globalThis[name]]));
  t.after(() => {
    for (const [name, value] of Object.entries(Object.assign({}, saved, before))) {
      if (value === undefined) delete globalThis[name];
      else globalThis[name] = value;
    }
  });
  globalThis.location = {href: 'https://emr.fake.example/carlos/schedule/workspace'};
  globalThis.document = {};
  globalThis.BroadcastChannel = class {};
  const menu = [];
  globalThis.applyScheduleNavigationPreference = mode => menu.push(mode);
  const popups = sync.install({config: {contextPath: '/carlos', navigationMode: 'focused'},
    refresh() {}, reloadPage() {}, notify() {}});

  assert.deepEqual(menu, ['focused'], 'the menu learns the mode the page was drawn with');
  globalThis.applyScheduleNavigationPreference('tab');
  assert.deepEqual(menu, ['focused', 'tab']);
  assert.equal(popups.mode(), 'tab', 'the page follows too');
});
