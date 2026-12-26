/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * Source tests for what the Inbox does when a bulk File or Forward is refused or fails
 * (share/javascript/oscarMDSIndex.js, issue #6990).
 *
 * bulkInboxAction() had a success handler only. A refusal (a hospital report the user may not
 * change answers 403) or a server failure left the list as it was and said nothing, which looked
 * exactly like the defect the issue reports: a click that does nothing.
 *
 * Run with:
 *   node --test scripts/inbox-bulk-action-failure.test.js
 */

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const SOURCE = fs.readFileSync(
  path.join(__dirname, '..', 'src', 'main', 'webapp', 'share', 'javascript', 'oscarMDSIndex.js'), 'utf8');

/** bulkInboxAction() and its failure message, taken from the page script unchanged. */
function bulkActionSource() {
  const start = SOURCE.indexOf('function bulkInboxAction(');
  const end = SOURCE.indexOf('function isRowShown(');
  assert.ok(start > 0 && end > start, 'oscarMDSIndex.js no longer has bulkInboxAction() before isRowShown()');
  return SOURCE.slice(start, end);
}

/** Runs one bulk action against a server that answers with `reply`, and returns what the user saw. */
function run(url, reply) {
  const seen = { alerts: [], removed: [], refreshed: 0 };
  function jQuery(selector) {
    if (selector === "input[name='checkA']") return { prop() {} };
    if (selector === "input[name='isListView']") return { length: 0 };
    if (selector === '#btnViewMode') return { length: 1 };
    if (selector === '#dialog') return { dialog() {} };
    throw new Error(`unexpected selector ${selector}`);
  }
  jQuery.ajax = (options) => {
    assert.equal(options.type, 'POST');
    if (reply.status === 200) options.success(reply.body);
    else options.error({ status: reply.status, responseJSON: reply.body });
  };
  const context = vm.createContext({
    jQuery,
    alert: (message) => seen.alerts.push(message),
    fetchInboxhubData: () => { seen.refreshed += 1; },
    labDocumentRows: (id, type) => ({
      find: () => ({ prop() {} }),
      remove: () => seen.removed.push(`${id}:${type}`),
    }),
  });
  vm.runInContext(bulkActionSource(), context);
  context.bulkInboxAction(url, {});
  return seen;
}

test('shouldTellTheUser_whenABulkFileIsRefused', () => {
  const seen = run('/carlos/oscarMDS/FileLabs',
    { status: 403, body: { success: false, accepted: false, error: 'Filing was refused' } });

  assert.equal(seen.alerts.length, 1);
  assert.match(seen.alerts[0], /were not filed/);
  assert.match(seen.alerts[0], /HRM write access/);
  assert.deepEqual(seen.removed, [], 'a refused selection must stay on the list');
  assert.equal(seen.refreshed, 0);
});

test('shouldTellTheUser_whenABulkForwardIsRefused', () => {
  const seen = run('/carlos/oscarMDS/ReportReassign', { status: 403, body: { success: false } });

  assert.equal(seen.alerts.length, 1);
  assert.match(seen.alerts[0], /were not forwarded/);
});

test('shouldSendTheUserToTheInbox_whenTheRequestIsRefusedBeforeTheAction', () => {
  // An expired security token, an ended session and a proxy also answer 403, with a page and not with
  // the action's JSON. A refresh or a new sign-in helps there; more access rights do not.
  for (const [url, body] of [['/carlos/oscarMDS/FileLabs', undefined], ['/carlos/oscarMDS/ReportReassign', undefined],
    ['/carlos/oscarMDS/FileLabs', { error: 'FAKE proxy answer' }]]) {
    const seen = run(url, { status: 403, body });

    assert.equal(seen.alerts.length, 1);
    assert.match(seen.alerts[0], /were not (filed|forwarded)\./);
    assert.match(seen.alerts[0], /Refresh the inbox/);
    assert.doesNotMatch(seen.alerts[0], /access/);
    assert.deepEqual(seen.removed, []);
  }
});

test('shouldWarnAgainstFilingAgain_whenTheServerMayHaveFiledPartOfTheSelection', () => {
  // "accepted" means a commit may have happened: the list has to be looked at before a retry.
  const seen = run('/carlos/oscarMDS/FileLabs',
    { status: 500, body: { success: false, accepted: true, error: 'Filing outcome is unconfirmed; do not submit again' } });

  assert.equal(seen.alerts.length, 1);
  assert.match(seen.alerts[0], /may have been filed/);
  assert.match(seen.alerts[0], /Refresh the inbox/);
  assert.doesNotMatch(seen.alerts[0], /try again\.$/);
});

test('shouldAskTheUserToTryAgain_whenTheApplicationSaysNothingWasForwarded', () => {
  // The forward is one transaction: its own "success: false" answer, without "accepted", means
  // it was rolled back.
  const seen = run('/carlos/oscarMDS/ReportReassign', { status: 500, body: { success: false } });

  assert.equal(seen.alerts.length, 1);
  assert.match(seen.alerts[0], /were not forwarded\. Please try again\.$/);
});

test('shouldWarnAgainstForwardingAgain_whenTheForwardCommitWasNotConfirmed', () => {
  // "accepted": every write was made and the commit's answer was lost, so it may be stored.
  const seen = run('/carlos/oscarMDS/ReportReassign', { status: 500, body: { success: false, accepted: true } });

  assert.equal(seen.alerts.length, 1);
  assert.match(seen.alerts[0], /may have been forwarded/);
  assert.match(seen.alerts[0], /Refresh the inbox/);
  assert.doesNotMatch(seen.alerts[0], /were not forwarded/);
});

test('shouldAskTheUserToTryAgain_whenTheSelectionIsRefusedBeforeAnyWrite', () => {
  // A 4xx is given before anything is written, with or without a JSON body.
  for (const reply of [{ status: 400, body: { success: false } }, { status: 409, body: undefined }]) {
    const seen = run('/carlos/oscarMDS/FileLabs', reply);

    assert.equal(seen.alerts.length, 1);
    assert.match(seen.alerts[0], /were not filed\. Please try again\.$/);
  }
});

test('shouldSendTheUserToTheInbox_whenNoAnswerArrived', () => {
  // A dropped connection or a timeout: the work may have been done before the answer was lost.
  for (const url of ['/carlos/oscarMDS/FileLabs', '/carlos/oscarMDS/ReportReassign']) {
    const seen = run(url, { status: 0, body: undefined });

    assert.equal(seen.alerts.length, 1);
    assert.match(seen.alerts[0], /could not be confirmed whether the selected items were (filed|forwarded)/);
    assert.match(seen.alerts[0], /Refresh the inbox before trying again\.$/);
    assert.doesNotMatch(seen.alerts[0], /were not/);
    assert.deepEqual(seen.removed, [], 'nothing is taken off the list on an unknown outcome');
  }
});

test('shouldSendTheUserToTheInbox_whenTheServerFailsWithoutABody', () => {
  // An HTML error page, from the application or a proxy in front of it, has no JSON body to read
  // and does not say whether anything was written.
  for (const status of [500, 502, 504]) {
    const seen = run('/carlos/oscarMDS/ReportReassign', { status, body: undefined });

    assert.equal(seen.alerts.length, 1);
    assert.match(seen.alerts[0], /could not be confirmed whether the selected items were forwarded/);
    assert.doesNotMatch(seen.alerts[0], /were not/);
  }
});

test('shouldSayNothing_whenTheBulkActionSucceeds', () => {
  const seen = run('/carlos/oscarMDS/FileLabs', { status: 200, body: { success: true, files: ['77:HRM'] } });

  assert.deepEqual(seen.alerts, []);
  assert.deepEqual(seen.removed, ['77:HRM']);
  assert.equal(seen.refreshed, 1);
});
