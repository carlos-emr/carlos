/* SPDX-License-Identifier: GPL-2.0-or-later */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');

const JS_DIR = path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'chartspace');
const DOCS_PATH = path.join(JS_DIR, 'chartspace-documents.js');
const LABS_PATH = path.join(JS_DIR, 'chartspace-labs.js');
const { FakeDocument, byTag, byClass } = require('./chartspace-fake-dom.js');

function withDom(sourcePath, fn) {
  const doc = new FakeDocument();
  global.window = { document: doc };
  delete require.cache[require.resolve(sourcePath)];
  try {
    return fn(require(sourcePath), doc);
  } finally {
    delete global.window;
    delete require.cache[require.resolve(sourcePath)];
  }
}

const I18N = {
  msgEmpty: 'No records',
  msgNoAccess: 'You do not have access to this section',
  msgError: 'This section could not be loaded',
  document: { urgent: 'Urgent', abnormal: 'Abnormal' },
  lab: { unread: 'Unread', abnormal: 'Abnormal' }
};

for (const [label, sourcePath, blockId] of [['documents', DOCS_PATH, 'documents'], ['labs', LABS_PATH, 'labs']]) {
  test(`${label}: load asks the shared block endpoint for its block`, async () => {
    const block = require(sourcePath);
    const calls = [];
    await block.load('/carlos', '2', (url) => {
      calls.push(url);
      return Promise.resolve({ ok: true, headers: { get: () => 'application/json' }, json: async () => ({ status: 'EMPTY', items: [] }) });
    });
    assert.deepEqual(calls, [`/carlos/encounter/chartspace/block?id=${blockId}&demographicNo=2`]);
  });

  test(`${label}: only an application-relative path becomes a link`, () => {
    const block = require(sourcePath);
    const rows = ['/viewer?id=1', '//evil.example/x', '/\\evil.example', 'javascript:alert(1)', 'https://x', 42]
      .map((p) => ({ description: 'd', name: 'n', path: p }));
    const vm = block.toViewModel({ status: 'OK', items: rows });
    assert.deepEqual(vm.items.map((i) => i.path), ['/viewer?id=1', '', '', '', '', '']);
  });

  test(`${label}: render source uses no innerHTML-style sinks`, () => {
    const source = fs.readFileSync(sourcePath, 'utf8');
    ['innerHTML', 'outerHTML', 'insertAdjacentHTML', 'document.write'].forEach((sink) => {
      assert.ok(!source.includes(sink), `source must not use ${sink}`);
    });
  });
}

test('documents: render links each description to its viewer under the context path, in a new window', () => {
  withDom(DOCS_PATH, (block, doc) => {
    const body = doc.createElement('div');
    block.render(body, block.toViewModel({
      status: 'OK',
      items: [
        { description: '<b>FAKE x-ray</b>', type: 'radiology', date: '2025-06-01', urgent: true, abnormal: true, path: '/documentManager/ViewShowDocument?segmentID=10' },
        { description: 'FAKE no viewer', type: '', date: '', urgent: false, abnormal: false, path: '' }
      ]
    }), I18N, { contextPath: '/carlos' });
    const rows = byTag(body, 'li');
    const link = byTag(rows[0], 'a')[0];
    assert.equal(link.getAttribute('href'), '/carlos/documentManager/ViewShowDocument?segmentID=10');
    assert.equal(link.getAttribute('target'), '_blank');
    assert.equal(link.getAttribute('rel'), 'noopener');
    assert.equal(link.textContent, '<b>FAKE x-ray</b>');
    assert.equal(byTag(body, 'b').length, 0);
    assert.deepEqual(byClass(rows[0], 'cs-tag').map((t) => t.textContent), ['Urgent', 'Abnormal']);
    assert.equal(byClass(rows[0], 'cs-row-date')[0].textContent, '2025-06-01');
    assert.equal(byTag(rows[1], 'a').length, 0, 'a row without a viewer is plain text');
    assert.equal(byClass(rows[1], 'cs-row-date').length, 0);
  });
});

test('labs: render marks unread in bold with hidden text and abnormal with a text tag', () => {
  withDom(LABS_PATH, (block, doc) => {
    const body = doc.createElement('div');
    block.render(body, block.toViewModel({
      status: 'OK',
      items: [
        { name: 'FAKE CBC', date: '2025-06-01', abnormal: true, unread: true, path: '/lab/CA/ALL/ViewLabDisplay?segmentID=9' },
        { name: 'CHEM', date: '2020-03-04', abnormal: false, unread: false, path: '/lab/CA/ALL/ViewLabDisplay?segmentID=5' }
      ]
    }), I18N, { contextPath: '/carlos' });
    const rows = byTag(body, 'li');
    assert.ok(rows[0].className.split(' ').includes('cs-row-unread'));
    assert.ok(rows[0].className.split(' ').includes('cs-row-abnormal'));
    assert.equal(byClass(rows[0], 'visually-hidden')[0].textContent, 'Unread');
    assert.deepEqual(byClass(rows[0], 'cs-tag').map((t) => t.textContent), ['Abnormal']);
    assert.equal(byClass(rows[1], 'cs-tag').length, 0);
    assert.equal(byTag(rows[1], 'a')[0].getAttribute('href'), '/carlos/lab/CA/ALL/ViewLabDisplay?segmentID=5');
  });
});

test('labs: an ERROR status from the server renders the error state', () => {
  withDom(LABS_PATH, (block, doc) => {
    const body = doc.createElement('div');
    block.render(body, block.toViewModel({ status: 'ERROR', items: [] }), I18N, { contextPath: '/carlos' });
    assert.equal(body.textContent, I18N.msgError);
  });
});
