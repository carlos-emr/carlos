/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
// Add Comment on the lab viewer: fetch() resolves on an HTTP error, so a refused or failed save
// must not reload the page and discard the clinician's text (#1408 follow-up). The handlers are
// loaded from js/lab/labDisplay.js and run with js/carlosPage.js against stubbed browser objects.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');

const jsp = fs.readFileSync('src/main/webapp/WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp', 'utf8');
assert.match(jsp, /<carlos:script src="\/js\/lab\/labDisplay\.js"/);
const carlosPageJs = fs.readFileSync('src/main/webapp/js/carlosPage.js', 'utf8');
const labDisplayJs = fs.readFileSync('src/main/webapp/js/lab/labDisplay.js', 'utf8');

function fixture(outcome) {
  let currentOutcome = outcome;
  const prompts = [], answers = [], alerts = [], posts = [], headers = [];
  let reloads = 0;
  const form = {comment: {value: ''}};
  const settings = {
    contextPath: '/carlos',
    providerNo: '101',
    segmentId: '7',
    demographicNo: '42',
    inWindow: false,
    confirmAck: false,
    matchOnLoad: false,
    labPatientCheckUrl: '/carlos/documentManager/InboxManageLabPatient',
    addCommentUrl: '/carlos/oscarMDS/AddReportComment',
    labConfigs: [],
    messages: {comment: 'Comment'}
  };
  const elements = {
    'lab-display-root': {dataset: {settings: JSON.stringify(settings)}},
    'acknowledgeForm_7': form,
    'labStatus_7': {value: ''},
    '101_7commentText': {textContent: 'SAVED SYNTHETIC COMMENT'}
  };
  const actions = new Map();
  const win = {
    URL,
    URLSearchParams,
    FormData: function (target) { return [['comment', target.comment.value]]; },
    File: class {},
    Blob: class {},
    Element: class {},
    performance: {getEntriesByType: () => []},
    CarlosCsrf: {token: async () => 'synthetic token'},
    document: {
      readyState: 'loading',
      addEventListener() {},
      forms: {'acknowledgeForm_7': form},
      getElementById: id => elements[id] || null
    },
    prompt(message, initial) { prompts.push(initial); return answers.shift(); },
    alert(message) { alerts.push(message); },
    console: {log() {}, error() {}},
    location: {origin: 'https://example.test', reload() { reloads++; }},
    fetch(url, options) {
      if (url === settings.labPatientCheckUrl) {
        return Promise.resolve({
          ok: true, status: 200, redirected: false, url: `https://example.test${url}`,
          json: async () => ({isLinkedToDemographic: true, demoId: '42'})
        });
      }
      posts.push(new URLSearchParams(options.body));
      headers.push(options.headers);
      if (currentOutcome instanceof Error) return Promise.reject(currentOutcome);
      return Promise.resolve({
        ...currentOutcome,
        redirected: false,
        url: `https://example.test${url}`
      });
    }
  };
  win.parent = win;
  win.window = win;
  vm.createContext(win);
  vm.runInContext(carlosPageJs, win);
  const realCarlosPage = win.carlosPage;
  win.carlosPage = {
    ...realCarlosPage,
    start() {},
    on(type, handlers) {
      for (const [name, fn] of Object.entries(handlers)) actions.set(`${type}:${name}`, fn);
    }
  };
  vm.runInContext(labDisplayJs, win);
  const flush = async () => {
    for (let i = 0; i < 6; i++) await new Promise(setImmediate);
  };
  return {
    prompts, alerts, posts, headers, form,
    setOutcome(next) { currentOutcome = next; },
    resetCounters() { reloads = 0; prompts.length = 0; alerts.length = 0; posts.length = 0; headers.length = 0; },
    reloads: () => reloads,
    async comment(answer) {
      answers.push(answer);
      actions.get('click:lab.comment')({dataset: {segmentId: '7'}});
      await flush();
    }
  };
}

test('an HTTP error keeps the page and the unsaved comment, and the retry offers it again', async () => {
  for (const status of [500, 403]) {
    const f = fixture({ok: false, status});
    await f.comment('SYNTHETIC DRAFT COMMENT');

    assert.equal(f.reloads(), 0, `HTTP ${status} must not reload the viewer`);
    assert.equal(f.alerts.length, 1);
    assert.match(f.alerts[0], /not saved/);
    assert.match(f.alerts[0], /Refreshing will clear it/);
    assert.equal(f.posts[0].get('comment'), 'SYNTHETIC DRAFT COMMENT');

    await f.comment(null);
    assert.deepEqual(f.prompts, ['SAVED SYNTHETIC COMMENT', 'SYNTHETIC DRAFT COMMENT'],
      'the second prompt offers the unsaved text, not the saved comment');
  }
});

test('a transport failure keeps the unsaved comment as well', async () => {
  const f = fixture(new Error('synthetic transport failure'));
  await f.comment('SYNTHETIC DRAFT COMMENT');

  assert.equal(f.reloads(), 0);
  assert.equal(f.alerts.length, 1);
  await f.comment(null);
  assert.deepEqual(f.prompts, ['SAVED SYNTHETIC COMMENT', 'SYNTHETIC DRAFT COMMENT']);
});

test('a saved comment reloads the viewer once and forgets the draft', async () => {
  const f = fixture({ok: false, status: 500});
  await f.comment('EARLIER SYNTHETIC DRAFT');
  f.resetCounters();
  f.setOutcome({ok: true, status: 200});
  await f.comment('SYNTHETIC FINAL COMMENT');

  assert.deepEqual(f.prompts, ['EARLIER SYNTHETIC DRAFT']);
  assert.equal(f.reloads(), 1);
  assert.deepEqual(f.alerts, []);
  assert.equal(f.posts[0].get('comment'), 'SYNTHETIC FINAL COMMENT');
  assert.equal(f.headers[0]['CSRF-TOKEN'], 'synthetic token');
  await f.comment(null);
  assert.equal(f.prompts[1], 'SAVED SYNTHETIC COMMENT');
});
