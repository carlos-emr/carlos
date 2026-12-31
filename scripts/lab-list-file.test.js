/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * The button "File" of the list of laboratory reports (lab/DemographicLab.jsp) with the filing of the inbox
 * (share/javascript/oscarMDSIndex.js): /oscarMDS/FileLabs takes the selection as JSON, each row with its kind.
 *
 * Run with:
 *   node --test scripts/lab-list-file.test.js
 */

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const WEBAPP = path.join(__dirname, '..', 'src', 'main', 'webapp');
const PAGE = fs.readFileSync(path.join(WEBAPP, 'WEB-INF', 'jsp', 'lab', 'DemographicLab.jsp'), 'utf8');
const INBOX = fs.readFileSync(path.join(WEBAPP, 'share', 'javascript', 'oscarMDSIndex.js'), 'utf8');

function between(source, start, end) {
  const from = source.indexOf(start);
  const to = source.indexOf(end, from);
  assert.ok(from > 0 && to > from, `no ${start} before ${end}`);
  return source.slice(from, to);
}

/** Presses "File" with these rows ticked; returns what was sent and what the user saw. */
function pressFile(ticked, reply) {
  const seen = { sent: [], alerts: [], reloads: 0 };
  function jQuery(selector) {
    if (selector === "input[name='checkA']") return { prop() {} };
    // The page has none of these, and loads no script that could open a dialog.
    if (["input[name='isListView']", '#btnViewMode', '#dialog'].includes(selector)) return { length: 0 };
    throw new Error(`unexpected selector ${selector}`);
  }
  jQuery.ajax = (options) => {
    seen.sent.push({ type: options.type, url: options.url, data: { ...options.data } });
    if (reply.status === 200) options.success(reply.body);
    else options.error({ status: reply.status, responseJSON: reply.body });
  };
  const context = vm.createContext({
    ctx: '/carlos',
    jQuery,
    alert: (message) => seen.alerts.push(message),
    location: { reload() { seen.reloads += 1; } },
    labDocumentRows: () => ({ find: () => ({ prop() {} }), remove() {} }),
    document: {
      querySelectorAll(selector) {
        assert.equal(selector, 'input[name="flaggedLabs"]:checked');
        return ticked.map(([value, labType]) => ({ value, dataset: { labType } }));
      },
    },
  });
  vm.runInContext(between(INBOX, 'function FileSelectedRows(', 'function submitFile('), context);
  vm.runInContext(between(INBOX, 'function bulkInboxAction(', 'function isRowShown('), context);
  vm.runInContext(between(PAGE, 'function submitFile(', 'function checkAll('), context);
  context.submitFile();
  return seen;
}

test('shouldSendEachRowWithItsKind_whenSeveralAreTicked', () => {
  const seen = pressFile([['801', 'HL7'], ['42', 'DOC']],
    { status: 200, body: { success: true, files: ['801:HL7', '42:DOC'] } });

  assert.deepEqual(seen.sent, [{
    type: 'POST', url: '/carlos/oscarMDS/FileLabs', data: { flaggedLabs: '{"files" : ["801:HL7","42:DOC"]}' },
  }]);
  assert.equal(seen.reloads, 1);
  assert.deepEqual(seen.alerts, []);
});

test('shouldTellTheUser_whenTheFilingIsRefused', () => {
  const seen = pressFile([['801', 'HL7']], { status: 403, body: { success: false, accepted: false } });

  assert.equal(seen.alerts.length, 1);
  assert.match(seen.alerts[0], /were not filed/);
  assert.equal(seen.reloads, 0);
});

test('shouldSendNothing_whenNoRowIsTicked', () => {
  assert.deepEqual(pressFile([], { status: 200 }).sent, []);
});

test('shouldLoadTheFilingOfTheInbox_beforeTheScriptOfThePage', () => {
  const inbox = PAGE.indexOf('src="${ctx}/share/javascript/oscarMDSIndex.js"');
  assert.ok(inbox > 0 && inbox < PAGE.indexOf('function submitFile('));
});
