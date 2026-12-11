/* SPDX-License-Identifier: GPL-2.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');

const { fetchBlocks, fetchBlock, BATCH_TIMEOUT_MS } = require('../src/main/webapp/js/chartspace/chartspace-block-fetch.js');

const answer = (json) => Promise.resolve({ ok: true, headers: { get: () => 'application/json;charset=UTF-8' }, json: () => Promise.resolve(json) });

test('fetchBlocks asks for every block in one request and answers each by id', async () => {
  const urls = [];
  const out = await fetchBlocks('/carlos', ['allergies', 'w1', 'labs'], '2', (url) => {
    urls.push(url);
    return answer({ blocks: { allergies: { status: 'OK', items: [] }, w1: { status: 'EMPTY', items: [] } } });
  });
  assert.deepEqual(urls, ['/carlos/encounter/chartspace/block?ids=allergies,w1,labs&demographicNo=2']);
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

test('a widget of the page layout travels with its definition, so an unsaved one loads', async () => {
  const fetcher = require('../src/main/webapp/js/chartspace/chartspace-block-fetch.js');
  const w2 = { type: 'latestResult', title: 'FAKE Holter', settings: { mtype: 'HOLT' } };
  fetcher.setWidgetDefinitions({ w2 });
  try {
    const urls = [];
    await fetcher.fetchBlocks('', ['allergies', 'w2', 'w9'], '2', (url) => { urls.push(url); return answer({ blocks: {} }); });
    const sent = new URL('http://x' + urls[0]).searchParams;
    assert.deepEqual(JSON.parse(sent.get('widgets')), { w2 }, 'only the widgets asked for, and only those defined');
    const single = await fetcher.fetchBlock('', 'allergies', '2', (url) => answer({ status: 'OK', url }));
    assert.equal(single.url, '/encounter/chartspace/block?id=allergies&demographicNo=2', 'a block sends no widgets');
  } finally {
    fetcher.setWidgetDefinitions({});
  }
});
