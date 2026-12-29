/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * Classification rules of the get-reject ledger: unchanged rows alone never prove the
 * application refused a GET/HEAD. Only a 405 or a 403 carrying the application's own header (or, for
 * a 405, its error page) counts; a WAF page, a 5xx and an unmarked 403 or 405 are inconclusive and
 * fail the ledger.
 */
const test = require('node:test');
const assert = require('node:assert/strict');
const { createLedger } = require('./lib/get-reject-probe');

const APP = { 'x-permitted-cross-domain-policies': 'none' };
const APP_ERROR_PAGE = '<html><head><title>Error Page</title></head><body>Method Not Allowed</body></html>';

function session(responses) {
  const queue = [...responses];
  return {
    config: { baseUrl: new URL('https://localhost/carlos/') },
    context: {
      cookies: async () => [{ name: 'JSESSIONID', value: 'synthetic', domain: 'localhost', path: '/carlos', expires: -1 }],
      request: {
        fetch: async (url) => {
          if(new URL(url).pathname.endsWith('/status/SessionHeartbeat'))return {status:()=>200,json:async()=>({valid:true}),dispose:async()=>{}};
          const next = queue.shift();
          return { status: () => next.status, headers: () => next.headers || {}, text: async () => next.body || '' };
        },
      },
    },
  };
}

async function run(responses, options = {}) {
  const ledger = createLedger('unit');
  await ledger.probe(session(responses), {
    label: 'route', path: '/carlos/x', params: new URLSearchParams('a=1'), snapshot: () => 'same', ...options,
  });
  return ledger;
}

test('shouldAcceptRefusal_whenBothVerbsAre405CarryingTheApplicationHeader', async () => {
  const ledger = await run([{ status: 405, headers: APP }, { status: 405, headers: APP }]);
  assert.equal(ledger.assertAllRefused(), 1);
});

test('shouldAcceptRefusal_whenTheGetIs405WithTheApplicationErrorPage', async () => {
  const ledger = await run([{ status: 405, body: APP_ERROR_PAGE }, { status: 405, headers: APP }]);
  assert.equal(ledger.assertAllRefused(), 1);
});

test('shouldReject_whenA405HasNoApplicationHeaderOrErrorPage', async () => {
  const ledger = await run([{ status: 405, body: '<html>nope</html>' }, { status: 405 }]);
  assert.throws(() => ledger.assertAllRefused(), /could not be attributed to the application/);
});

test('shouldAcceptRefusal_whenBothVerbs403CarryTheApplicationHeader', async () => {
  const ledger = await run([{ status: 403, headers: APP, body: '<html>denied</html>' }, { status: 403, headers: APP }]);
  assert.equal(ledger.assertAllRefused(), 1);
});

for (const [getStatus, headStatus] of [[403, 403], [403, 405], [405, 403]]) {
  test(`shouldRejectPrivilegeRefusal_when405IsRequiredAndVerbsAnswer${getStatus}And${headStatus}`, async () => {
    // A billing role failure must not hide a missing GET or HEAD method guard.
    const ledger = await run([{ status: getStatus, headers: APP }, { status: headStatus, headers: APP }],
      { expect405: true });
    assert.equal(ledger.entries[0].open, true);
    assert.throws(() => ledger.assertAllRefused(), /state-changing route\(s\) did not refuse GET\/HEAD/);
  });
}

test('shouldAcceptMethodRefusal_when405IsRequiredAndBothVerbsHaveApplicationEvidence', async () => {
  const ledger = await run([{ status: 405, body: APP_ERROR_PAGE }, { status: 405, headers: APP }],
    { expect405: true });
  assert.equal(ledger.assertAllRefused(), 1);
});

test('shouldAcceptMethodRefusal_whenBothVerbsAdvertiseTheRequiredPostMethod', async () => {
  const headers = { ...APP, allow: 'POST' };
  const ledger = await run([{ status: 405, headers }, { status: 405, headers }],
    { expect405: true, expectAllow: 'POST' });
  assert.equal(ledger.assertAllRefused(), 1);
});

for (const verb of [0, 1]) {
  for (const allow of [undefined, 'GET', 'GET, POST']) {
    test(`shouldRejectMethodRefusal_when${verb === 0 ? 'Get' : 'Head'}Advertises${allow ?? 'NoAllowHeader'}`, async () => {
      const responses = [0, 1].map(() => ({ status: 405, headers: { ...APP, allow: 'POST' } }));
      responses[verb].headers.allow = allow;
      const ledger = await run(responses, { expect405: true, expectAllow: 'POST' });
      assert.throws(() => ledger.assertAllRefused(), /Allow: .*; expected POST/);
    });
  }
}

test('shouldRejectChangedRows_evenWhenBothVerbsAnswerTheRequired405', async () => {
  let reads = 0;
  const ledger = await run([{ status: 405, headers: APP }, { status: 405, headers: APP }],
    { expect405: true, snapshot: () => (++reads > 1 ? 'changed' : 'same') });
  assert.throws(() => ledger.assertAllRefused(), /CHANGED the owned rows/);
});

test('shouldReject_whenA403HasNoApplicationHeader', async () => {
  const ledger = await run([{ status: 403, body: '' }, { status: 403 }]);
  assert.throws(() => ledger.assertAllRefused(), /could not be attributed to the application/);
});

test('shouldReject_whenHeadIs403WithoutTheApplicationHeader', async () => {
  const ledger = await run([{ status: 405, headers: APP }, { status: 403 }]);
  assert.throws(() => ledger.assertAllRefused(), /could not be attributed to the application/);
});

test('shouldReject_whenTheGetIsAWafPage', async () => {
  const ledger = await run([{ status: 403, body: '<center>nginx</center>' }, { status: 403, headers: APP }]);
  assert.throws(() => ledger.assertAllRefused(), /blocked by the WAF/);
});

test('shouldReject_whenTheAnswerIsA5xxEvenWithoutAStatusRequirement', async () => {
  const ledger = await run([{ status: 500 }, { status: 500 }], { requireStatus: false });
  assert.throws(() => ledger.assertAllRefused(), /server error/);
});

test('shouldAcceptNoWrite_whenAnIncludeAnswers200WithoutAStatusRequirement', async () => {
  const ledger = await run([{ status: 200 }, { status: 200 }], { requireStatus: false });
  assert.equal(ledger.assertAllRefused(), 1);
});

test('shouldReject_whenTheOwnedRowsChange', async () => {
  let reads = 0;
  const ledger = await run([{ status: 200 }, { status: 200 }], { snapshot: () => (++reads > 1 ? 'changed' : 'same') });
  assert.throws(() => ledger.assertAllRefused(), /CHANGED the owned rows/);
});
