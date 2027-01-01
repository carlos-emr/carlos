/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * The button "File" of the list of laboratory reports (lab/DemographicLab.jsp) with js/lab/demographicLab.js:
 * /oscarMDS/FileLabs takes the selection as JSON, each row with its kind.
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
const CARLOS_PAGE = fs.readFileSync(path.join(WEBAPP, 'js', 'carlosPage.js'), 'utf8');
const DEMOGRAPHIC_LAB = fs.readFileSync(path.join(WEBAPP, 'js', 'lab', 'demographicLab.js'), 'utf8');

/** Presses "File" with these rows ticked; returns what was sent and what the user saw. */
async function pressFile(ticked, reply) {
  const seen = { sent: [], reloads: 0, removed: 0 };
  const statusOutput = { textContent: '' };
  const checkAll = { checked: true };
  const boxes = ticked.map(([value, labType]) => ({
    value,
    checked: true,
    dataset: { labType },
    closest(selector) {
      assert.equal(selector, 'tr');
      return { remove() { seen.removed += 1; } };
    },
  }));
  const starters = new Map();
  const actions = new Map();
  const context = {
    URL,
    URLSearchParams,
    FormData: class {},
    File: class {},
    Blob: class {},
    Element: class {},
    performance: { getEntriesByType: () => [] },
    CarlosCsrf: { token: async () => 'synthetic-csrf-token' },
    location: { reload() { seen.reloads += 1; } },
    alert(message) { throw new Error(`unexpected alert: ${message}`); },
    fetch: async (url, options) => {
      seen.sent.push({
        type: options.method,
        url,
        csrf: options.headers['CSRF-TOKEN'],
        data: Object.fromEntries(new URLSearchParams(options.body)),
      });
      return {
        ok: reply.status >= 200 && reply.status < 300,
        status: reply.status,
        redirected: false,
        url: `https://example.test${url}`,
        json: async () => reply.body,
      };
    },
    document: {
      readyState: 'loading',
      addEventListener() {},
      getElementById(id) {
        if (id === 'labListStatus') return statusOutput;
        if (id === 'checkA') return checkAll;
        return null;
      },
      querySelectorAll(selector) {
        assert.equal(selector, 'input[name="flaggedLabs"]:checked');
        return boxes;
      },
    },
  };
  context.window = context;
  vm.createContext(context);
  vm.runInContext(CARLOS_PAGE, context);
  const realCarlosPage = context.window.carlosPage;
  context.carlosPage = {
    ...realCarlosPage,
    start(name, fn) { starters.set(name, fn); },
    on(type, handlers) {
      for (const [name, fn] of Object.entries(handlers)) actions.set(`${type}:${name}`, fn);
    },
  };
  vm.runInContext(DEMOGRAPHIC_LAB, context);
  starters.get('lab.demographicLab')({
    dataset: {
      settings: JSON.stringify({
        fileAddress: '/carlos/oscarMDS/FileLabs',
      }),
    },
  });
  await actions.get('click:lab.demographicLab.file')();
  return { ...seen, status: statusOutput.textContent, boxes, checkAll };
}

test('shouldSendEachRowWithItsKind_whenSeveralAreTicked', async () => {
  const seen = await pressFile([['801', 'HL7'], ['42', 'DOC']],
    { status: 200, body: { success: true, files: ['801:HL7', '42:DOC'] } });

  assert.deepEqual(seen.sent, [{
    type: 'POST',
    url: '/carlos/oscarMDS/FileLabs',
    csrf: 'synthetic-csrf-token',
    data: { flaggedLabs: '{"files":["801:HL7","42:DOC"]}' },
  }]);
  assert.equal(seen.removed, 2);
  assert.equal(seen.boxes.every((box) => box.checked === false), true);
  assert.equal(seen.checkAll.checked, false);
  assert.equal(seen.reloads, 1);
  assert.equal(seen.status, '');
});

test('shouldTellTheUser_whenTheFilingIsRefused', async () => {
  const seen = await pressFile([['801', 'HL7']], { status: 403, body: { success: false, accepted: false } });

  assert.match(seen.status, /were not filed/);
  assert.equal(seen.reloads, 0);
  assert.equal(seen.removed, 0);
});

test('shouldSendNothing_whenNoRowIsTicked', async () => {
  assert.deepEqual((await pressFile([], { status: 200 })).sent, []);
});

test('shouldLoadTheFilingOfTheInbox_beforeTheScriptOfThePage', () => {
  const carlosPage = PAGE.indexOf('src="/js/carlosPage.js"');
  const demographicLab = PAGE.indexOf('src="/js/lab/demographicLab.js"');
  assert.ok(carlosPage > 0 && demographicLab > carlosPage);
  assert.match(PAGE, /data-start="lab\.demographicLab"/);
  assert.match(PAGE, /data-on-click="lab\.demographicLab\.file"/);
  assert.match(PAGE, /<output id="labListStatus" role="status"><\/output>/);
});
