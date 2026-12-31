/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');
const {chartActionUrlSource} = require('./lib/chart-action-url-source');
const {NOTES_ROUTE, NOTE_SAVE_ROUTE, paginationParams} = require('./echart-notes-pagination-retry-playwright-checks');

const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/newCaseManagementView.js'), 'utf8');

test('pagination fault injection and save waits match real chart action URLs', () => {
  for (const chartContext of ['', 'chart context/5356']) {
    const context = vm.createContext({ctx: '/carlos', chartContext});
    vm.runInContext(chartActionUrlSource(source), context);
    for (const [action, matcher] of [['CaseManagementViewNotesPage', NOTES_ROUTE], ['CaseManagementEntrySave', NOTE_SAVE_ROUTE]]) {
      const url = `https://127.0.0.1${context.chartActionUrl(`/${action}`)}`;
      assert.ok(matcher(new URL(url)), `${action} must match with chartContext=${chartContext}`);
      assert.ok(matcher(new URL(`${url}${chartContext ? '&' : '?'}demographicNo=101`)));
      assert.ok(!matcher(new URL(`https://127.0.0.1/carlos/${action}Other`)), 'a different action must not match');
      assert.ok(!matcher(new URL(`https://127.0.0.1/carlos/${action}/other`)), 'a child path must not match');
      assert.ok(!matcher(new URL(`https://127.0.0.1/carlos/other?returnTo=/${action}?chartContext=one`)),
        'an action name inside query data must not match');
      assert.ok(!matcher(new URL(`https://127.0.0.1/carlos/other#/${action}`)),
        'an action name inside a fragment must not match');
    }
  }
});

test('fault injection selects only notes pagination POSTs', () => {
  const request = (method, body, action = 'CaseManagementViewNotesPage') => ({
    method: () => method, postData: () => body, url: () => `https://127.0.0.1/carlos/${action}?chartContext=one`,
  });
  assert.deepEqual(paginationParams(request('POST', 'offset=20&numToReturn=20&demographicNo=1')),
    {offset: 20, numToReturn: 20});
  assert.equal(paginationParams(request('GET', 'offset=20')), null);
  assert.equal(paginationParams(request('POST', 'offset=20', 'CaseManagementViewListNotes')), null);
  assert.equal(paginationParams(request('POST', null)), null);
});
