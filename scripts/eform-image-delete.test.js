/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/eform/efmimagemanager.jsp'), 'utf8');
const footerJs = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/eform/eformAdminFooter.js'), 'utf8');
const managerJs = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/eform/eformImageManager.js'), 'utf8');
const assembler = fs.readFileSync(path.join(
  __dirname, '../src/main/java/io/github/carlos_emr/carlos/eform/web/EFormLibraryViewModelAssembler.java'), 'utf8');
assert.match(jsp, /<carlos:script src="\/js\/eform\/eformImageManager\.js"/);
assert.match(jsp, /data-on-click="eform\.deleteImage"/);
function setup({confirm = true, failedBootstrap = false, failedRetry = false, transientFailure = false} = {}) {
  const state = {fetches: 0, posts: [], alerts: []};
  const token = {value: ''};
  let starter;
  const clicks = {};
  const windowObj = {
    csrfTokenReady: failedBootstrap ? Promise.resolve().then(() => { throw new Error('bootstrap'); }) : null,
    confirm() { return confirm; },
    alert(message) { state.alerts.push(message); },
    async fetchCsrfToken() {
      state.fetches++;
      if (failedRetry || (transientFailure && state.fetches === 1)) throw new Error('retry');
      token.value = 'test-token';
    },
    carlosPage: {
      start(_name, fn) { starter = fn; },
      on(type, map) { if (type === 'click') Object.assign(clicks, map); },
    },
  };
  const context = vm.createContext({
    window: windowObj,
    document: {
      addEventListener() {},
      querySelector() { return token; },
      createElement() {
        return {children: [], appendChild(input) { this.children.push(input); },
          submit() { state.posts.push(this); }};
      },
      body: {appendChild() {}},
    },
  });
  vm.runInContext(footerJs, context);
  vm.runInContext(managerJs, context);
  assert.equal(typeof starter, 'function');
  starter({
    dataset: {
      settings: JSON.stringify({
        contextPath: '/carlos',
        deleteUrl: '/carlos/eform/deleteImage?scheduleNav=1',
        confirmDeleteMessage: 'Confirm deletion',
        deleteTokenUnavailableMessage: 'Token unavailable',
      }),
    },
  });
  context.deleteImg = filename => clicks['eform.deleteImage']({dataset: {filename}});
  return {state, context};
}
test('canceling deletion does not request a token or post', async () => {
  const {state, context} = setup({confirm: false});
  await context.deleteImg('fixture.png');
  assert.equal(state.fetches, 0);
  assert.equal(state.posts.length, 0);
});
test('failed bootstrap retries and submits the filename and token once', async () => {
  const {state, context} = setup({failedBootstrap: true});
  await context.deleteImg('fixture.png');
  assert.equal(state.fetches, 1);
  assert.equal(state.posts.length, 1);
  const form = state.posts[0];
  assert.equal(form.method, 'post');
  assert.equal(form.action, '/carlos/eform/deleteImage?scheduleNav=1');
  assert.deepEqual(form.children.map(input => [input.name, input.value]),
    [['filename', 'fixture.png'], ['CSRF-TOKEN', 'test-token']]);
});
test('unavailable token reports failure and never submits the delete', async () => {
  const {state, context} = setup({failedBootstrap: true, failedRetry: true});
  await context.deleteImg('fixture.png');
  assert.equal(state.posts.length, 0);
  assert.deepEqual(state.alerts, ['Token unavailable']);
  assert.equal(state.fetches, 1);
});
test('fragment without a bootstrap retries a transient failure on the same click', async () => {
  const {state, context} = setup({transientFailure: true});
  await context.deleteImg('fixture.png');
  assert.equal(state.fetches, 2);
  assert.equal(state.posts.length, 1);
  assert.deepEqual(state.alerts, []);
});
test('fragment token failure stops after two attempts without submitting', async () => {
  const {state, context} = setup({failedRetry: true});
  await context.deleteImg('fixture.png');
  assert.equal(state.fetches, 2);
  assert.equal(state.posts.length, 0);
  assert.deepEqual(state.alerts, ['Token unavailable']);
});
test('localized delete messages are JSON-encoded into data-settings rather than script literals', () => {
  assert.match(jsp, /data-settings="\$\{carlos:forJsonAttribute\(page\.settings\)\}"/);
  assert.match(managerJs, /window\.confirm\(settings\.confirmDeleteMessage\b/);
  assert.match(managerJs, /settings\.deleteTokenUnavailableMessage\b/);
  assert.match(footerJs, /window\.alert\(unavailableMessage\)/);
  assert.match(assembler, /"eform\.uploadimages\.imgDelete"/);
  assert.match(assembler, /"eform\.uploadimages\.deleteTokenUnavailable"/);
});
test('deletion posts the exact filename when it holds punctuation or markup', async () => {
  for (const filename of ['a b & c.png', "quote'\".png", '<img onerror=alert(1)>.png']) {
    const {state, context} = setup();
    await context.deleteImg(filename);
    assert.deepEqual(state.posts[0].children.map(input => [input.name, input.value]),
      [['filename', filename], ['CSRF-TOKEN', 'test-token']]);
  }
});
