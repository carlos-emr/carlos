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
