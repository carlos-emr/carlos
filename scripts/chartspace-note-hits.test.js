/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const path = require('node:path');
const test = require('node:test');

const { FakeDocument, byClass, make } = require('./chartspace-fake-dom.js');

const MODULE = path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'chartspace', 'chartspace-note-hits.js');
const I18N = {
  notesFound: 'Notes that match: {0}',
  notesFoundSome: 'Notes that match: {0} (the {1} newest are listed)',
  notesNone: 'No encounter notes match.',
  notesFailed: 'The notes could not be searched.',
  notesLoading: 'Loading every note…',
  notesNotShown: 'That note is not shown in the notes.'
};

/** Loads the module on a fake window whose fetch answers from a queue the test controls. */
function setUp(extra = {}) {
  const doc = new FakeDocument();
  const host = make(doc, doc.body, 'div', { id: 'cs-note-hits', hidden: true });
  const token = make(doc, doc.body, 'input', { name: 'CSRF-TOKEN' });
  token.value = 'FAKE-TOKEN';
  doc.querySelector = (selector) => (selector === 'input[name="CSRF-TOKEN"]' ? token : null);
  const requests = [];
  const timers = [];
  global.window = {
    document: doc,
    URLSearchParams,
    setTimeout: (fn) => timers.push(fn),
    clearTimeout: (n) => { if (n) { timers[n - 1] = null; } },
    fetch: (url, init) => new Promise((resolve) => requests.push({ url, init, resolve }))
  };
  delete require.cache[require.resolve(MODULE)];
  // Under node the module exports its API; its window (fetch, timers) is the fake one above.
  const api = require(MODULE);
  const results = [];
  const search = api.attach(Object.assign({ doc, contextPath: '/carlos', demographicNo: '2', i18n: I18N, onResult: (t) => results.push(t) }, extra));
  delete global.window;
  return {
    doc, host, requests, results, search,
    flush() {
      timers.splice(0).filter(Boolean).forEach((fn) => fn());
    }
  };
}

const answer = (json) => ({ ok: true, headers: { get: () => 'application/json;charset=UTF-8' }, json: () => Promise.resolve(json) });
const settle = async () => {
  for (let i = 0; i < 6; i++) {
    await new Promise((resolve) => setImmediate(resolve));
  }
};

test('marked wraps every match in a mark and keeps the rest as text', () => {
  const doc = new FakeDocument();
  const { marked } = require(MODULE);
  const span = marked(doc, doc.createElement('span'), 'Chest pain, chest <b>', 'chest');
  assert.deepEqual(byClass(span, 'cs-hit').map((m) => m.textContent), ['Chest', 'chest']);
  assert.equal(span.textContent, 'Chest pain, chest <b>');
});

test('the words go in the POST body with the CSRF token, never in the URL', async () => {
  const page = setUp();
  page.search.search('chest pain');
  page.flush();
  await settle();
  assert.equal(page.requests.length, 1);
  const { url, init } = page.requests[0];
  assert.equal(url, '/carlos/encounter/chartspace/noteSearch');
  assert.equal(init.method, 'POST');
  assert.equal(init.headers['CSRF-TOKEN'], 'FAKE-TOKEN');
  assert.equal(init.body.get('q'), 'chest pain');
  assert.equal(init.body.get('demographicNo'), '2');
  assert.equal(init.body.get('chartContext'), null, 'no chart context on a page without one');
});

test('the search sends the window\'s chart context, so the notes found are its program\'s', async () => {
  const context = 'FAKE_ctx-1.' + 'c'.repeat(43);
  const page = setUp({ chartContext: context });
  page.search.search('chest');
  page.flush();
  await settle();
  assert.equal(page.requests[0].init.body.get('chartContext'), context);
  assert.equal(page.requests[0].init.body.get('fresh'), '1', 'a new search still asks for fresh notes');
});

test('matching notes are listed with date, author and marked text, and the total is reported', async () => {
  const page = setUp();
  page.search.search('pain');
  page.flush();
  await settle();
  page.requests[0].resolve(answer({ total: 60, hits: [{ anchor: '11', date: '2025-06-09', provider: 'FAKE-doctor', snippet: 'FAKE pain resolved' }] }));
  await settle();
  assert.equal(page.host.hidden, false);
  assert.equal(byClass(page.host, 'cs-note-hits-head')[0].textContent, 'Notes that match: 60 (the 1 newest are listed)');
  const hit = byClass(page.host, 'cs-note-hit')[0];
  assert.equal(hit.getAttribute('type'), 'button');
  assert.equal(byClass(hit, 'cs-hit')[0].textContent, 'pain');
  assert.deepEqual(page.results, [null, 60]);
});

test('an answer to an older search is dropped, and an empty query clears the list', async () => {
  const page = setUp();
  page.search.search('pain');
  page.flush();
  await settle();
  page.search.search('');
  page.requests[0].resolve(answer({ total: 1, hits: [{ anchor: '11', date: '', provider: '', snippet: 'pain' }] }));
  await settle();
  assert.equal(page.host.hidden, true);
  assert.equal(byClass(page.host, 'cs-note-hit').length, 0);
  assert.equal(page.results[page.results.length - 1], null);
});

test('a failed search says so and reports no total', async () => {
  const page = setUp();
  page.search.search('pain');
  page.flush();
  await settle();
  page.requests[0].resolve({ ok: false, headers: { get: () => 'text/html' } });
  await settle();
  assert.equal(byClass(page.host, 'cs-note-hits-msg')[0].textContent, 'The notes could not be searched.');
  assert.equal(page.results[page.results.length - 1], 'failed');
});

test('no matches says so', async () => {
  const page = setUp();
  page.search.search('zz');
  page.flush();
  await settle();
  page.requests[0].resolve(answer({ total: 0, hits: [] }));
  await settle();
  assert.equal(page.host.textContent, 'No encounter notes match.');
});

test('words splits at anything not a letter or digit, and marked marks each word wherever it is', () => {
  const doc = new FakeDocument();
  const { words, marked } = require(MODULE);
  assert.deepEqual(words('Tel-Progress  note, tel'), ['tel', 'progress', 'note']);
  const span = marked(doc, doc.createElement('span'), 'Tel-Progress Note', 'progress tel');
  assert.deepEqual(byClass(span, 'cs-hit').map((m) => m.textContent), ['Tel', 'Progress']);
  assert.equal(span.textContent, 'Tel-Progress Note');
});

test('a new search asks for fresh notes; refining it does not, until the box is emptied', async () => {
  const page = setUp();
  page.search.search('pain');
  page.flush();
  await settle();
  page.search.search('pain chest');
  page.flush();
  await settle();
  page.search.search('');
  page.search.search('cough');
  page.flush();
  await settle();
  assert.deepEqual(page.requests.map((r) => r.init.body.get('fresh')), ['1', null, '1']);
});

/**
 * The notes frame, with the notes it shows by anchor ('n' + id). notesLoadAll adds those in later;
 * each note records its scrolls into view, and one the frame hides has no client rects.
 */
function notesFrame(page, shown, later) {
  const scrolled = [];
  const notes = {};
  const add = (ids, drawn) => ids.forEach((id) => {
    const card = { className: 'note', style: {}, scrollIntoView: () => scrolled.push(id), getClientRects: () => (drawn ? [{}] : []) };
    notes['n' + id] = { parentNode: card };
  });
  add(shown.drawn || [], true);
  add(shown.hidden || [], false);
  // The fake host has no querySelector; note() asks it for its message line.
  page.host.querySelector = (selector) => (selector === '.cs-note-hits-msg' ? byClass(page.host, 'cs-note-hits-msg')[0] || null : null);
  const frame = make(page.doc, page.doc.body, 'iframe', { id: 'cs-notes-frame' });
  frame.contentWindow = { notesLoadAll: () => add(later || [], true) };
  frame.contentDocument = { getElementById: (id) => notes[id] || null };
  return scrolled;
}

async function listed(page, anchors) {
  page.search.search('pain');
  page.flush();
  await settle();
  page.requests[0].resolve(answer({ total: anchors.length, hits: anchors.map((anchor) => ({ anchor, date: '', provider: '', snippet: 'pain' })) }));
  await settle();
  return byClass(page.host, 'cs-note-hit');
}

test('a jump still waiting for the notes to load gives way to a newer one, and to a new search', async () => {
  const page = setUp();
  const scrolled = notesFrame(page, { drawn: ['12'] }, ['11']);
  const [older, newer] = await listed(page, ['11', '12']);
  older.dispatch('click');
  newer.dispatch('click');
  assert.deepEqual(scrolled, ['12']);
  page.flush();
  assert.deepEqual(scrolled, ['12'], 'the first hit, loaded since, does not scroll the notes back');

  const again = setUp();
  const scrolledAgain = notesFrame(again, {}, ['11']);
  const [hit] = await listed(again, ['11']);
  hit.dispatch('click');
  again.search.search('');
  again.flush();
  assert.deepEqual(scrolledAgain, [], 'the search was cleared: the notes stay where they are');
});

test('a note the frame does not draw is reported as not shown, not scrolled to', async () => {
  const page = setUp();
  const scrolled = notesFrame(page, { hidden: ['11'] });
  const [hit] = await listed(page, ['11']);
  hit.dispatch('click');
  assert.deepEqual(scrolled, []);
  assert.equal(byClass(page.host, 'cs-note-hits-msg')[0].textContent, I18N.notesNotShown);
});

test('a new query immediately removes the previous hits before fetching', async () => {
  const page = setUp();
  await listed(page, ['11']);
  page.search.search('diet');
  assert.equal(page.host.hidden, true);
  assert.equal(byClass(page.host, 'cs-note-hit').length, 0);
  // Still nothing of the first query's while the second one's answer is held.
  page.flush();
  await settle();
  assert.equal(page.requests.length, 2);
  assert.equal(page.requests[1].init.body.get('q'), 'diet');
  assert.equal(page.host.hidden, true);
  assert.equal(page.host.textContent, '', 'no "pain" count or buttons beside the "diet" search');
  assert.equal(page.results[page.results.length - 1], null, 'the total is unknown until the answer');
});

test('note matches use original offsets after an expanding lowercase conversion', () => {
  const doc = new FakeDocument();
  const span = require(MODULE).marked(doc, doc.createElement('span'), 'İ 10 mg', '10');
  assert.equal(byClass(span, 'cs-hit')[0].textContent, '10');
  assert.equal(span.textContent, 'İ 10 mg');
});

test('missing result fields are a failed search, never zero matches', async () => {
  const page = setUp();
  page.search.search('pain');
  page.flush();
  await settle();
  page.requests[0].resolve(answer({ status: 'ERROR' }));
  await settle();
  assert.deepEqual(page.results, [null, 'failed']);
  assert.equal(page.host.textContent, I18N.notesFailed);
});

test('a stalled JSON body ends the search and a late match cannot undo the failure', async () => {
  const page = setUp();
  page.search.search('pain');
  page.flush();
  await settle();
  let finish;
  page.requests[0].resolve({ ...answer({}), json: () => new Promise(resolve => { finish = resolve; }) });
  await settle();
  page.flush();
  await settle();
  assert.deepEqual(page.results, [null, 'failed']);
  finish({ total: 1, hits: [{ anchor: '11', snippet: 'FAKE pain' }] });
  await settle();
  assert.equal(page.host.textContent, I18N.notesFailed);
  assert.equal(byClass(page.host, 'cs-note-hit').length, 0);
});
