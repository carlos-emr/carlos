/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
// Comment and Acknowledge in the preview of the classic inbox. The comment box opens with the stored
// comment, because the text typed replaces it, and the preview shows the new one. The handlers are
// loaded from js/lab/labDisplayAjax.js and run with js/carlosPage.js against stubbed browser objects.
// LabViewerAndPreviewJspIntegrationTest checks the element ids that the page renders.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');

const SIGNED_IN = '999998';
const jsp = fs.readFileSync('src/main/webapp/WEB-INF/jsp/lab/CA/ALL/labDisplayAjax.jsp', 'utf8');
assert.match(jsp, /<carlos:script src="\/js\/lab\/labDisplayAjax\.js"/);
const carlosPageJs = fs.readFileSync('src/main/webapp/js/carlosPage.js', 'utf8');
const labDisplayAjaxJs = fs.readFileSync('src/main/webapp/js/lab/labDisplayAjax.js', 'utf8');

/**
 * A preview opened for the list of provider listOf, with one comment of each provider in stored.
 * The server answers with this status.
 */
function preview(stored, listOf = SIGNED_IN, status = 200) {
  const prompts = [], alerts = [], posts = [];
  const form = {comment: {value: ''}};
  const root = {
    dataset: {
      labAjaxSettings: JSON.stringify({
        contextPath: '/carlos',
        segmentId: '7',
        displayLabVersion: 0,
        labCommentProviderNo: SIGNED_IN,
        skipComment: true,
        confirmAckEnabled: false,
        msgCommentNotSaved: 'msgCommentNotSaved',
        msgReviewNotSaved: 'msgReviewNotSaved'
      })
    }
  };
  const state = {collapsed: false};
  const elements = {
    providerNo: {value: listOf},
    comment_7: form.comment,
    status_7: {value: ''},
    acknowledgeForm_7: form,
    labdoc_7: {classList: {add() { state.collapsed = true; }}}
  };
  for (const [provider, comment] of Object.entries(stored)) {
    // The page writes a space between the two elements.
    elements[`V0commentLabel7${provider}`] = {textContent: comment ? 'comment: ' : 'no comment'};
    elements[`V0commentText7${provider}`] = {textContent: ` ${comment}`};
  }
  let answer = null;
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
    location: {origin: 'https://example.test'},
    document: {
      readyState: 'loading',
      addEventListener() {},
      getElementById: id => elements[id] || null
    },
    prompt(message, initial) { prompts.push(initial); return answer; },
    alert(message) { alerts.push(message); },
    refreshCategoryList() {},
    fetch(url, options) {
      if (url === '/carlos/documentManager/InboxManageLabPatient') {
        return Promise.resolve({
          ok: true, status: 200, redirected: false, url: `https://example.test${url}`,
          json: async () => ({isLinkedToDemographic: true, demoId: '42'})
        });
      }
      posts.push(new URLSearchParams(options.body));
      return Promise.resolve({
        ok: status === 200, status, redirected: false, url: `https://example.test${url}`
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
  vm.runInContext(labDisplayAjaxJs, win);
  const control = {closest: () => root};
  const settled = async () => {
    for (let i = 0; i < 6; i++) await new Promise(setImmediate);
  };
  return {
    prompts, alerts, posts,
    label: provider => elements[`V0commentLabel7${provider}`].textContent,
    text: provider => elements[`V0commentText7${provider}`].textContent.trim(),
    async comment(typed) {
      answer = typed;
      actions.get('click:labAjax.comment')(control);
      await settled();
    },
    async acknowledge() {
      actions.get('click:labAjax.ack')(control);
      await settled();
      return state.collapsed;
    }
  };
}

test('the box opens with the stored comment and the preview shows the new one', async () => {
  const p = preview({[SIGNED_IN]: 'FAKE call patient', 101: 'FAKE colleague'});
  await p.comment('FAKE call patient, done');

  assert.deepEqual(p.prompts, ['FAKE call patient']);
  assert.equal(p.posts[0].get('comment'), 'FAKE call patient, done');
  assert.equal(p.text(SIGNED_IN), 'FAKE call patient, done');
  assert.equal(p.text(101), 'FAKE colleague');
  assert.deepEqual(p.alerts, []);
});

test('on the list of another provider the box opens with the own comment, never with theirs', async () => {
  const p = preview({[SIGNED_IN]: 'FAKE own', 101: 'FAKE colleague'}, '101');
  await p.comment('FAKE own, changed');

  assert.deepEqual(p.prompts, ['FAKE own']);
  assert.equal(p.text(SIGNED_IN), 'FAKE own, changed');
  assert.equal(p.text(101), 'FAKE colleague');
});

test('a first comment starts from an empty box', async () => {
  const p = preview({[SIGNED_IN]: ''});
  await p.comment('FAKE first');

  assert.deepEqual(p.prompts, ['']);
  assert.equal(p.label(SIGNED_IN), 'comment: ');
  assert.equal(p.text(SIGNED_IN), 'FAKE first');
  assert.deepEqual(p.alerts, []);
});

test('only a provider who was not on the list is told that the lab was added to it', async () => {
  const p = preview({101: 'FAKE colleague'}, '101');
  await p.comment('FAKE new');

  assert.deepEqual(p.prompts, ['']);
  assert.equal(p.alerts.length, 1);
  assert.match(p.alerts[0], /forwarded to you/);
  assert.equal(p.text(101), 'FAKE colleague');
});

test('a refused comment is reported and the preview keeps the stored one', async () => {
  const p = preview({[SIGNED_IN]: 'FAKE stored'}, SIGNED_IN, 403);
  await p.comment('FAKE refused');

  assert.deepEqual(p.alerts, ['msgCommentNotSaved']);
  assert.equal(p.text(SIGNED_IN), 'FAKE stored');
});

test('a report leaves the list when its review is stored', async () => {
  const p = preview({});

  assert.equal(await p.acknowledge(), true);
  assert.deepEqual(p.alerts, []);
});

test('a refused review is reported and the report stays in the list', async () => {
  const p = preview({}, SIGNED_IN, 500);

  assert.equal(await p.acknowledge(), false);
  assert.deepEqual(p.alerts, ['msgReviewNotSaved']);
});
