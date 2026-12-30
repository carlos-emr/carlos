/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');

const notes = require('../src/main/webapp/js/chartspace/chartspace-notes.js');

test('a frame page holding the notes is the editor, wherever it was loaded from', () => {
  assert.equal(notes.classify('/carlos/CaseManagementEntry', '/carlos', true), 'notes');
  assert.equal(notes.classify('/carlos/encounter/IncomingEncounter', '/carlos', true), 'notes');
});

test('another legacy chart page (a save error) stays in the frame, to be reloaded', () => {
  assert.equal(notes.classify('/carlos/CaseManagementEntry', '/carlos', false), 'chart');
  assert.equal(notes.classify('/carlos/CaseManagementView', '/carlos', false), 'chart');
  assert.equal(notes.classify('/carlos/casemgmt/ViewForward', '/carlos', false), 'chart');
  assert.equal(notes.classify('/carlos/encounter/IncomingEncounter', '/carlos', false), 'chart');
  assert.equal(notes.classify('blank', '/carlos', false), 'chart', 'about:blank before the first load');
});

test('a page outside the chart (billing, sign-in) takes over the encounter window', () => {
  assert.equal(notes.classify('/carlos/billing', '/carlos', false), 'leave');
  assert.equal(notes.classify('/carlos/index.jsp', '/carlos', false), 'leave');
  assert.equal(notes.classify('/carlos/login', '/carlos', false), 'leave');
  assert.equal(notes.classify('/other/CaseManagementEntry', '/carlos', false), 'leave', 'another application');
  assert.equal(notes.classify('/carlosx/casemgmt/x', '/carlos', false), 'leave', 'a context path prefix is not the context');
  assert.equal(notes.classify('/billing', '', false), 'leave');
  assert.equal(notes.classify('/CaseManagementEntry', '', false), 'chart', 'the root context');
});

test('the frame reaches the bottom of the window but never gets shorter than its minimum', () => {
  assert.equal(notes.frameHeight(1000, 300, 16), 684);
  assert.equal(notes.frameHeight(600, 300, 16), notes.MIN_HEIGHT);
});

const path = require('node:path');
const { FakeDocument, make } = require('./chartspace-fake-dom.js');
const NOTES_PATH = path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'chartspace', 'chartspace-notes.js');

/** Attaches to a page whose notes frame already holds `loaded` (its href, pathname and notes). */
function attachLoaded(loaded) {
  const doc = new FakeDocument();
  const frame = make(doc, doc.body, 'iframe', { id: 'cs-notes-frame', src: '/carlos/CaseManagementView' });
  frame.style = {};
  frame.getBoundingClientRect = () => ({ top: 100 });
  frame.contentWindow = { location: { href: loaded.href, pathname: loaded.pathname } };
  frame.contentDocument = { readyState: loaded.readyState || 'complete', getElementById: (id) => (id === 'notCPP' && loaded.notes ? {} : null) };
  const lost = make(doc, doc.body, 'p', { id: 'cs-notes-lost', hidden: true });
  const assigned = [];
  global.window = { document: doc, innerHeight: 900, scrollY: 0, addEventListener() {}, location: { assign: (url) => assigned.push(url) } };
  delete require.cache[require.resolve(NOTES_PATH)];
  try {
    require(NOTES_PATH).attach({ contextPath: '/carlos' });
  } finally {
    delete global.window;
    delete require.cache[require.resolve(NOTES_PATH)];
  }
  return { lost, assigned };
}

test('a frame page that loaded before the page was wired is looked at all the same', () => {
  const away = attachLoaded({ href: 'https://emr.example/carlos/login', pathname: '/carlos/login' });
  assert.deepEqual(away.assigned, ['https://emr.example/carlos/login'], 'the sign-in page takes over the window');
  const error = attachLoaded({ href: 'https://emr.example/carlos/CaseManagementEntry', pathname: '/carlos/CaseManagementEntry' });
  assert.equal(error.lost.hidden, false, 'a chart page without the notes offers Reload notes');
  const fine = attachLoaded({ href: 'https://emr.example/carlos/CaseManagementView', pathname: '/carlos/CaseManagementView', notes: true });
  assert.equal(fine.lost.hidden, true);
});

test('the frame\'s first about:blank, or a page still loading, waits for its own load event', () => {
  const blank = attachLoaded({ href: 'about:blank', pathname: 'blank' });
  assert.equal(blank.lost.hidden, true);
  const loading = attachLoaded({ href: 'https://emr.example/carlos/login', pathname: '/carlos/login', readyState: 'interactive' });
  assert.deepEqual(loading.assigned, []);
});

function cppFrame() {
  const doc = new FakeDocument();
  make(doc, doc.body, 'div', { id: 'cs-config', 'data-chart-context': 'signed' });
  const frame = make(doc, doc.body, 'iframe', { id: 'cs-notes-frame' });
  const page = frame.contentDocument = new FakeDocument();
  const top = make(page, page.body, 'div', { id: 'topContent', 'data-patient': '42' });
  const editor = make(page, page.body, 'div', { id: 'showEditNote' });
  editor.style = {};
  const events = [];
  const requests = [];
  const win = frame.contentWindow = {
    demographicNo: '42', providerNo: 'a+b', appointmentNo: 27, chartSpaceNotesOnly: true, chartContext: 'signed',
    chartActionUrl: path => '/carlos' + path + '&chartContext=signed',
    loadDiv(id, url, limit, done) {
      const panel = page.getElementById(id);
      assert.equal(panel.hidden, true);
      const request = { panel, url: new URL(url, 'https://emr.example'), done, canAdd: true };
      panel.querySelector = selector => {
        assert.equal(selector, '.nav-menu-add-button a');
        return request.canAdd && { click() { events.push('opened'); editor.style.display = 'table'; } };
      };
      requests.push(request);
    },
    MutationObserver: class {
      constructor(fn) { this.callback = fn; }
      observe(panel) { this.panel = panel; panel.replaceListing = this.callback; }
      disconnect() { delete this.panel.replaceListing; }
    }
  };
  const add = (id = 'socialHistory') => notes.addCpp(doc, 42, id, () => events.push('saved'), () => events.push('failed'));
  return { frame, page, win, editor, top, events, requests, add };
}

test('each CPP add uses the matching legacy panel and refreshes only when the editor replaces its listing', () => {
  for (const [block, code, label] of [
    ['socialHistory', 'SocHistory', 'socHistory'], ['medicalHistory', 'MedHistory', 'medHistory'],
    ['concerns', 'Concerns', 'onGoing'], ['reminders', 'Reminders', 'reminders'],
    ['familyHistory', 'FamHistory', 'famHistory'], ['riskFactors', 'RiskFactors', 'riskFactors'],
    ['otherMeds', 'OMeds', 'oMeds']
  ]) {
    const { add, requests, events, editor } = cppFrame();
    add(block);
    const { panel, url, done } = requests[0];
    assert.equal(url.pathname, '/carlos/CaseManagementView');
    assert.deepEqual(Object.fromEntries(url.searchParams), {
      method: 'listNotes', cmd: panel.id, issue_code: code, title: 'encounter.' + label + '.title',
      demographicNo: '42', appointment_no: '27', providerNo: 'a+b', chartContext: 'signed'
    });
    done(true);
    assert.equal(editor.style.overflow, 'auto');
    assert.deepEqual(events, ['opened']);
    panel.replaceListing();
    assert.deepEqual(events, ['opened', 'saved']);
    assert.equal(panel.parentNode, null);
  }
});

test('CPP rejects the wrong patient, another window context, a missing editor, or a pending save', () => {
  for (const change of [
    f => { f.win.demographicNo = '99'; }, f => f.top.setAttribute('data-patient', '99'),
    f => { f.win.chartContext = 'other'; }, f => { f.frame.contentDocument = null; },
    f => { f.win.issueUpdatesPending = 1; }, f => { f.win.noteSwitchSavePending = true; },
    f => { f.win.lostNoteLock = true; }, f => { f.win.chartSpaceNotesOnly = false; }
  ]) {
    const fixture = cppFrame();
    change(fixture);
    fixture.add();
    assert.deepEqual(fixture.events, ['failed']);
    assert.equal(fixture.requests.length, 0);
  }
});

test('CPP refuses a stale or denied response and preserves an open editor across repeated clicks', () => {
  const { win, requests, editor, add, events } = cppFrame();
  add();
  add('concerns');
  win.issueUpdatesPending = 1;
  requests[0].done(true);
  win.issueUpdatesPending = 0;
  add();
  requests[1].canAdd = false;
  requests[1].done(true);
  add();
  requests[2].done(false);
  add();
  requests[3].done(true);
  add('concerns');
  editor.style.display = 'none'; // Cancel
  add('concerns');
  requests[4].done(true);
  assert.deepEqual(events, ['failed', 'failed', 'failed', 'failed', 'opened', 'failed', 'opened']);
  assert.equal(requests[3].panel.parentNode, null);
});
