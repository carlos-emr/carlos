/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');

const { fetchBlocks, fetchBlock, setChartContext, setWidgetKeys, BATCH_TIMEOUT_MS } = require('../src/main/webapp/js/chartspace/chartspace-block-fetch.js');

const answer = (json) => Promise.resolve({ ok: true, headers: { get: () => 'application/json;charset=UTF-8' }, json: () => Promise.resolve(json) });

test('fetchBlocks asks for every block in one request and answers each by id', async () => {
  const urls = [];
  const out = await fetchBlocks('/carlos', ['allergies', 'w1', 'labs'], '2', (url) => {
    urls.push(url);
    return answer({ blocks: { allergies: { status: 'OK', items: [] }, w1: { status: 'EMPTY', items: [] } } });
  });
  assert.deepEqual(urls, ['/carlos/encounter/chartspace/blocks?ids=allergies,w1,labs&demographicNo=2']);
  assert.deepEqual(out, { allergies: { status: 'OK', items: [] }, w1: { status: 'EMPTY', items: [] }, labs: { status: 'ERROR' } },
    'a block the answer leaves out is an error, as a failed single request');
});

test('fetchBlocks answers every block with an error when the request fails or does not answer JSON', async () => {
  const failed = await fetchBlocks('', ['a', 'b'], '2', () => Promise.reject(new Error('down')));
  assert.deepEqual(failed, { a: { status: 'ERROR' }, b: { status: 'ERROR' } });
  const html = await fetchBlocks('', ['a'], '2', () => Promise.resolve({ ok: true, headers: { get: () => 'text/html' } }));
  assert.deepEqual(html, { a: { status: 'ERROR' } });
});

test('fetchBlocks gives a batch longer than a single request before it times out', async () => {
  let waited = null;
  await fetchBlocks('', ['a'], '2', () => answer({ blocks: {} }), {
    setTimeoutImpl: (fn, ms) => { waited = ms; return 1; }, clearTimeoutImpl: () => {}
  });
  assert.equal(waited, BATCH_TIMEOUT_MS);
  const single = await fetchBlock('/carlos', 'allergies', '2', (url) => answer({ status: 'OK', url }));
  assert.equal(single.url, '/carlos/encounter/chartspace/block?id=allergies&demographicNo=2', 'a single block as before');
});

test('every block request carries the window\'s chart context once the page has set one', async () => {
  const urls = [];
  const record = (url) => {
    urls.push(url);
    return answer({ status: 'OK', blocks: {} });
  };
  const context = 'FAKE_ctx-1.' + 'c'.repeat(43);
  try {
    setChartContext(context, '17');
    await fetchBlock('/carlos', 'allergies', '2', record);
    await fetchBlocks('/carlos', ['allergies', 'w1'], '2', record);
  } finally {
    setChartContext(null);
  }
  await fetchBlock('/carlos', 'allergies', '2', record);
  assert.deepEqual(urls, [
    '/carlos/encounter/chartspace/block?id=allergies&demographicNo=2&chartContext=' + context + '&appointmentNo=17',
    '/carlos/encounter/chartspace/blocks?ids=allergies,w1&demographicNo=2&chartContext=' + context + '&appointmentNo=17',
    '/carlos/encounter/chartspace/block?id=allergies&demographicNo=2'
  ], 'and none once it is cleared (the template editor\'s sample page)');
});

test('a widget box\'s request names the key of the widget it was built from, and a block\'s names none', async () => {
  const urls = [];
  const record = (url) => {
    urls.push(url);
    return answer({ status: 'OK', blocks: {} });
  };
  const w1 = 'b'.repeat(64);
  const w2 = '0123456789abcdef'.repeat(4);
  try {
    // Only keys of the issued form are kept: anything else would be refused by the server anyway.
    setWidgetKeys({ w1, w2, w3: 'not-a-key', w4: 'B'.repeat(64), w5: 7 });
    await fetchBlock('/carlos', 'w1', '2', record);
    await fetchBlock('/carlos', 'allergies', '2', record);
    await fetchBlocks('/carlos', ['allergies', 'w1', 'w3', 'w2'], '2', record);
  } finally {
    setWidgetKeys(null);
  }
  await fetchBlock('/carlos', 'w1', '2', record);
  assert.deepEqual(urls, [
    '/carlos/encounter/chartspace/block?id=w1&demographicNo=2&keys=w1%3A' + w1,
    '/carlos/encounter/chartspace/block?id=allergies&demographicNo=2',
    '/carlos/encounter/chartspace/blocks?ids=allergies,w1,w3,w2&demographicNo=2&keys=w1%3A' + w1 + ',w2%3A' + w2,
    '/carlos/encounter/chartspace/block?id=w1&demographicNo=2'
  ], 'and none once they are cleared');
});

test('a header update requests only the added fields and carries the chart context', async () => {
  const { fetchHeader } = require('../src/main/webapp/js/chartspace/chartspace-block-fetch.js');
  setChartContext('FAKE');
  try {
    const values = await fetchHeader('/carlos', ['cellPhone'], 2, url => answer({ url }));
    assert.equal(values.url, '/carlos/encounter/chartspaceHeaderItems?demographicNo=2&headerItems=cellPhone&chartContext=FAKE');
  } finally {
    setChartContext(null);
  }
});
