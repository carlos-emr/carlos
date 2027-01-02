/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * Unit tests for src/main/webapp/share/javascript/csrfTokenFetch.js.
 *
 * The helper runs in a browser, so it is loaded into a vm context with just
 * enough of window/document/fetch/console to exercise it. Run with:
 *   node --test scripts/csrf-token-fetch.test.js
 *
 * What these pin: a navigation cancels an in-flight fetch and the rejection
 * arrives as a bare "TypeError: Failed to fetch" — the same message a real
 * network failure produces. The helper must stay quiet for the first and warn
 * for the second, and must reject either way, because callers (efmformmanager's
 * csrfToken(), the csrf-token.jspf bootstrap) branch on the rejection.
 */

const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const SOURCE = fs.readFileSync(
  path.join(__dirname, '..', 'src', 'main', 'webapp', 'share', 'javascript', 'csrfTokenFetch.js'),
  'utf8',
);

const TOKEN_SCRIPT = 'var masterTokenValue = "TOKEN-VALUE-1234";';

/** Builds a fresh browser-ish context around the helper for one test. */
function loadHelper({ fetchImpl, inputCount = 1 }) {
  const warnings = [];
  const unloadListeners = { pagehide: [], beforeunload: [], pageshow: [] };
  const inputs = Array.from({ length: inputCount }, () => ({ value: '' }));

  const context = {
    fetch: fetchImpl,
    setTimeout,
    clearTimeout,
    console: { warn: (...args) => warnings.push(args.map(String).join(' ')) },
    document: {
      // Answer only the selector the helper is meant to use, so a wrong selector finds nothing.
      querySelectorAll: (selector) => (selector === 'input[name="CSRF-TOKEN"]' ? inputs : []),
    },
  };
  context.window = {
    addEventListener: (type, handler) => {
      if (unloadListeners[type]) {
        unloadListeners[type].push(handler);
      }
    },
  };
  vm.createContext(context);
  vm.runInContext(SOURCE, context);

  return {
    context,
    warnings,
    inputs,
    fetchCsrfToken: (ctxPath) => vm.runInContext('fetchCsrfToken', context)(ctxPath),
    /** Simulates the document starting to go away. */
    fireUnload: () => unloadListeners.pagehide.forEach((handler) => handler()),
    /** Simulates the document being restored from the back/forward cache. */
    fireRestore: () => unloadListeners.pageshow.forEach((handler) => handler()),
    /** How many listeners the helper registered for each lifecycle event. */
    listenerCounts: () => ({
      pagehide: unloadListeners.pagehide.length,
      beforeunload: unloadListeners.beforeunload.length,
      pageshow: unloadListeners.pageshow.length,
    }),
  };
}

/** Lets any setTimeout(..., 0) the helper queued actually run. */
function drainTimers() {
  return new Promise((resolve) => setTimeout(resolve, 5));
}

test('populates every CSRF-TOKEN input and stays silent on success', async () => {
  const helper = loadHelper({
    fetchImpl: async () => ({ ok: true, text: async () => TOKEN_SCRIPT }),
    inputCount: 2,
  });

  await helper.fetchCsrfToken('/carlos');
  await drainTimers();

  assert.deepEqual(helper.inputs.map((input) => input.value), ['TOKEN-VALUE-1234', 'TOKEN-VALUE-1234']);
  assert.deepEqual(helper.warnings, []);
});

test('warns and rejects when the server rejects the token request', async () => {
  const helper = loadHelper({ fetchImpl: async () => ({ ok: false, status: 500 }) });

  await assert.rejects(helper.fetchCsrfToken('/carlos'), /status 500/);
  await drainTimers();

  assert.equal(helper.warnings.length, 1);
  assert.match(helper.warnings[0], /CSRF token fetch failed/);
});

test('warns and rejects on a genuine network failure', async () => {
  // Same message a cancelled request produces, so the helper cannot tell these
  // apart by the error alone — only by whether the page is going away.
  const helper = loadHelper({
    fetchImpl: async () => { throw new TypeError('Failed to fetch'); },
  });

  await assert.rejects(helper.fetchCsrfToken('/carlos'), /Failed to fetch/);
  await drainTimers();

  assert.equal(helper.warnings.length, 1);
});

test('rejects without warning when the page unloads before the request fails', async () => {
  let helper;
  helper = loadHelper({
    fetchImpl: async () => {
      helper.fireUnload();
      throw new TypeError('Failed to fetch');
    },
  });

  await assert.rejects(helper.fetchCsrfToken('/carlos'), /Failed to fetch/);
  await drainTimers();

  assert.deepEqual(helper.warnings, []);
});

test('rejects without warning when the unload event arrives after the rejection', async () => {
  // The rejection can be delivered before pagehide runs, which is why the
  // warning is deferred and the flag re-checked rather than read once.
  const helper = loadHelper({
    fetchImpl: async () => { throw new TypeError('Failed to fetch'); },
  });

  await assert.rejects(helper.fetchCsrfToken('/carlos'), /Failed to fetch/);
  helper.fireUnload();
  await drainTimers();

  assert.deepEqual(helper.warnings, []);
});

test('warns again on a real failure after a back/forward-cache restore', async () => {
  // Entering the bfcache fires pagehide without destroying the document, and
  // coming back does not re-run this script. Without the pageshow reset the
  // flag would stay set and silence every genuine failure on the restored page.
  const helper = loadHelper({
    fetchImpl: async () => { throw new TypeError('Failed to fetch'); },
  });

  helper.fireUnload();
  await assert.rejects(helper.fetchCsrfToken('/carlos'), /Failed to fetch/);
  await drainTimers();
  assert.deepEqual(helper.warnings, [], 'suppressed while the page is away');

  helper.fireRestore();
  await assert.rejects(helper.fetchCsrfToken('/carlos'), /Failed to fetch/);
  await drainTimers();
  assert.equal(helper.warnings.length, 1, 'reported again once the page is back');
});

test('does not register a beforeunload listener', () => {
  // beforeunload makes a page ineligible for the back/forward cache in some
  // browsers, and this script loads on every JSP that bootstraps a token.
  // pagehide covers every teardown case the flag is for.
  const helper = loadHelper({ fetchImpl: async () => ({ ok: true, text: async () => TOKEN_SCRIPT }) });

  assert.equal(helper.listenerCounts().beforeunload, 0);
  assert.ok(helper.listenerCounts().pagehide > 0, 'pagehide is still observed');
  assert.ok(helper.listenerCounts().pageshow > 0, 'pageshow is still observed');
});

// #1408: fetch() POST bodies built from a form carry its CSRF-TOKEN input even while it is
// empty, so a params.has() fallback never ran and an early click posted an empty token.
const ensureParam = (helper, params) =>
  vm.runInContext('carlosEnsureCsrfParam', helper.context)(params, '/carlos');

test('keeps a token the request body already carries and fetches nothing', async () => {
  let fetches = 0;
  const helper = loadHelper({ fetchImpl: async () => { fetches += 1; return { ok: true, text: async () => TOKEN_SCRIPT }; } });
  const params = new URLSearchParams('a=1&CSRF-TOKEN=BODY-TOKEN');

  await ensureParam(helper, params);

  assert.equal(params.get('CSRF-TOKEN'), 'BODY-TOKEN');
  assert.equal(fetches, 0);
});

test('replaces an empty body token with the first non-empty token on the page', async () => {
  let fetches = 0;
  const helper = loadHelper({ fetchImpl: async () => { fetches += 1; return { ok: true, text: async () => TOKEN_SCRIPT }; }, inputCount: 3 });
  helper.inputs[1].value = 'PAGE-TOKEN';
  const params = new URLSearchParams('a=1&CSRF-TOKEN=');

  await ensureParam(helper, params);

  assert.deepEqual(params.getAll('CSRF-TOKEN'), ['PAGE-TOKEN'], 'one token, not an empty one beside it');
  assert.equal(fetches, 0);
});

test('fetches the token before posting when no input carries one yet', async () => {
  let fetches = 0;
  const helper = loadHelper({ fetchImpl: async () => { fetches += 1; return { ok: true, text: async () => TOKEN_SCRIPT }; } });
  const params = new URLSearchParams('a=1&CSRF-TOKEN=');

  await ensureParam(helper, params);

  assert.equal(fetches, 1);
  assert.deepEqual(params.getAll('CSRF-TOKEN'), ['TOKEN-VALUE-1234']);
});

test('rejects instead of posting when no token can be obtained', async () => {
  const helper = loadHelper({ fetchImpl: async () => ({ ok: false, status: 500, text: async () => '' }) });
  const params = new URLSearchParams('a=1');

  await assert.rejects(ensureParam(helper, params), /status 500/);
  assert.equal(params.get('CSRF-TOKEN'), null, 'no empty token is written into the body');
  await drainTimers();
});

test('the lab and document macro and comment POSTs ensure a token before fetch', () => {
  const webapp = path.join(__dirname, '..', 'src', 'main', 'webapp');
  const root = path.join(webapp, 'WEB-INF', 'jsp');
  const lab = fs.readFileSync(path.join(root, 'lab', 'CA', 'ALL', 'labDisplay.jsp'), 'utf8');
  const labJs = fs.readFileSync(path.join(webapp, 'js', 'lab', 'labDisplay.js'), 'utf8');
  const doc = fs.readFileSync(path.join(root, 'documentManager', 'showDocument.jsp'), 'utf8');
  const docJs = fs.readFileSync(path.join(webapp, 'js', 'documentManager', 'showDocumentViewer.js'), 'utf8');
  const carlosPageJs = fs.readFileSync(path.join(webapp, 'js', 'carlosPage.js'), 'utf8');
  const carlosCsrfJs = fs.readFileSync(path.join(webapp, 'share', 'javascript', 'carlosCsrfForm.js'), 'utf8');
  // The fetch must be issued inside the helper's .then(), so it waits for the token.
  const chained = /carlosEnsureCsrfParam\(params,[^\n]*?\)\.then\(function \(\) \{\s*return fetch\(url, \{/g;

  // showDocument: the macro link check and Run Macro moved to showDocumentViewer.js.
  assert.doesNotMatch(doc + docJs, /params\.has\(\s*['"]CSRF-TOKEN['"]\s*\)/, 'showDocument still treats an empty token as present');
  assert.equal((docJs.match(/carlosEnsureCsrfParam\(params,/g) || []).length, 2, 'showDocumentViewer.js token-ensured POSTs');
  assert.equal((docJs.match(chained) || []).length, 2, 'showDocumentViewer.js POSTs wait for the token before fetch');
  assert.match(doc, /WEB-INF\/jspf\/csrf-token\.jspf/, 'standalone showDocument.jsp bootstraps the token');
  assert.match(doc, /share\/javascript\/csrfTokenFetch\.js/, 'embedded showDocument.jsp loads the helper');
  assert.match(doc, /\/js\/documentManager\/showDocumentViewer\.js/, 'showDocument.jsp loads showDocumentViewer.js');

  // labDisplay: Acknowledge/Comment link check, Add Comment, macro link check and Run Macro moved to labDisplay.js
  // and send through carlosPage.send(), which awaits CarlosCsrf.token() before fetch().
  assert.match(lab, /share\/javascript\/csrfTokenFetch\.js/, 'labDisplay.jsp loads csrfTokenFetch.js');
  assert.match(lab, /share\/javascript\/carlosCsrfForm\.js/, 'labDisplay.jsp loads carlosCsrfForm.js');
  assert.match(lab, /\/js\/carlosPage\.js/, 'labDisplay.jsp loads carlosPage.js');
  assert.match(lab, /\/js\/lab\/labDisplay\.js/, 'labDisplay.jsp loads labDisplay.js');
  assert.doesNotMatch(lab + labJs, /params\.has\(\s*['"]CSRF-TOKEN['"]\s*\)/, 'labDisplay still treats an empty token as present');
  assert.doesNotMatch(labJs, /\bfetch\s*\(/, 'labDisplay.js must not bypass carlosPage.send with a raw fetch');
  for (const fn of ['addComment', 'handleLab', 'runMacroInternal', 'runMacro']) {
    const start = labJs.indexOf(`function ${fn}(`);
    assert.ok(start >= 0, `labDisplay.js defines ${fn}()`);
    const next = labJs.indexOf('\n    function ', start + 1);
    const body = labJs.slice(start, next > start ? next : labJs.length);
    assert.match(body, /carlosPage\.send\(/, `labDisplay.js ${fn}() must send via carlosPage.send()`);
  }
  assert.match(carlosPageJs, /async function send\([\s\S]*?const token = await window\.CarlosCsrf\.token\(\);\s*return ask\(address, \{method: 'POST', headers: \{'CSRF-TOKEN': token\}/,
    'carlosPage.send() must await a token before sending POST');
  assert.match(carlosCsrfJs, /if \(inputs\[i\]\.value\)\s*\{\s*return inputs\[i\]\.value;/,
    'CarlosCsrf.currentToken() must skip empty token inputs');
  assert.match(carlosCsrfJs, /if \(!value\)\s*\{\s*throw new Error\('Empty CSRF token'\);/,
    'CarlosCsrf.token() must reject instead of resolving an empty token');
});

test('ignores inputs the CSRF-TOKEN selector does not match', async () => {
  let fetches = 0;
  const helper = loadHelper({ fetchImpl: async () => { fetches += 1; return { ok: true, text: async () => TOKEN_SCRIPT }; } });
  const first = vm.runInContext('carlosFirstCsrfToken', helper.context);

  // Any other selector would read 'WRONG'; only the CSRF-TOKEN selector yields the page token.
  helper.context.document.querySelectorAll = (selector) =>
    (selector === 'input[name="CSRF-TOKEN"]' ? [{ value: '' }, { value: 'PAGE-TOKEN' }] : [{ value: 'WRONG' }]);
  assert.equal(first(), 'PAGE-TOKEN');
  assert.equal(fetches, 0);
});

test('rejects when the token request never answers', async () => {
  const helper = loadHelper({ fetchImpl: () => new Promise(() => {}) });
  const params = new URLSearchParams('a=1');

  await assert.rejects(
    vm.runInContext('carlosEnsureCsrfParam', helper.context)(params, '/carlos', 20),
    /timed out/,
  );
  assert.equal(params.get('CSRF-TOKEN'), null);
});
