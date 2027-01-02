/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Shared plumbing for the get-reject-* checks: "does a state-changing route refuse
 * the same request when it arrives as a GET?"
 *
 * WHY. CSRFGuard validates tokens on POST/PUT/DELETE/PATCH only, and the session
 * cookie is SameSite=Lax, so a top-level GET navigation from another site (a link
 * in an e-mail, a window.open) or ANY same-origin GET (an <img> or link inside a
 * message, eForm or note) arrives with the clinician's session and no token check.
 * A route that writes on a GET is therefore a one-click CSRF. HttpMethodGuardFilter
 * refuses GET only for action names with a mutator prefix (add/delete/save/...),
 * a short explicit list, or an EXACT `method=` value it knows; everything else
 * relies on a POST check inside the action.
 *
 * HOW A PROBE IS BUILT. The positive request is first produced by the real page
 * (a click), captured with page.waitForRequest, and its parameters (query string
 * plus urlencoded or multipart text body) are replayed as a GET against a row the
 * check owns. CSRF-TOKEN is never replayed (a CSRF attacker does not have it), and
 * empty values are dropped so a long legacy form still fits in a request line.
 *
 * WHAT IS ASSERTED. A probe is "refused" when the app answers 405 (the filter's and
 * the actions' contract) or a 403 that is not the WAF's page; and the caller's
 * snapshot of the rows the request could touch is identical before and after. HEAD
 * is sent after the GET (a container runs doGet for HEAD, so a `"GET".equals` check
 * would let it through). Results go into a ledger and are asserted together in
 * the check's LAST step, so one open route does not hide the others. A WAF block, a 5xx,
 * or a 403 whose origin cannot be shown to be the application is INCONCLUSIVE and fails
 * the ledger: unchanged rows alone never prove the application refused the request.
 */
const h = require('./playwright-harness');
const { authenticatedProbe } = require('./authenticated-probe');

/** Parse the text fields of a multipart/form-data body (file parts are skipped). */
function multipartFields(buffer, contentType) {
  const match = /boundary=(?:"([^"]+)"|([^;]+))/i.exec(contentType || '');
  if (!match || !buffer) return [];
  const boundary = `--${match[1] || match[2]}`;
  const text = buffer.toString('latin1');
  const fields = [];
  for (const part of text.split(boundary)) {
    const split = part.indexOf('\r\n\r\n');
    if (split < 0) continue;
    const head = part.slice(0, split);
    const name = /name="([^"]*)"/i.exec(head);
    if (!name || /filename="/i.test(head)) continue;
    const value = part.slice(split + 4).replace(/\r\n$/, '');
    fields.push([name[1], Buffer.from(value, 'latin1').toString('utf8')]);
  }
  return fields;
}

/**
 * Run `act` and capture the first POST (or, with method:null, any request) it sends whose
 * URL satisfies `match`. Returns {path, params, method, status}; params = query + body.
 *
 * For a check that replays the request as a POST (lib/mutation-replay.js) the capture also
 * carries what a faithful replay needs and a GET replay does not: `query` and `body` kept apart
 * (body = the urlencoded or multipart text fields), the request `headers` (lower-case names, so
 * whether the page sent the CSRF-TOKEN as a header is known), its `contentType` and its raw
 * `postData` (a JSON body, which has no fields).
 *
 * `frameUrl` is the address of the page that sent the request, read as it was sent. A check that
 * must reload that page uses it, never the Referer header: the packaged front door answers every
 * page with Referrer-Policy: no-referrer, so a browser behind it sends no Referer at all.
 */
async function captureRequest(page, match, act, { timeout = 20000, method = 'POST', acceptRequest = () => true } = {}) {
  // method: null captures whatever verb the page used (to prove a page that WRITES by GET).
  let frameUrl = '';
  const requested = page.waitForRequest((r) => {
    if (!((!method || r.method() === method) && match(new URL(r.url())) && acceptRequest(r))) return false;
    // Read now: once a form post's response commits, the frame shows the save's URL, and a popup
    // that closes itself after saving has no frame left to ask.
    try { frameUrl = r.frame().url(); } catch { frameUrl = ''; }
    return true;
  }, { timeout });
  requested.catch(() => {});
  await act();
  const request = await requested;
  const url = new URL(request.url());
  const params = new URLSearchParams(url.search);
  const body = new URLSearchParams();
  const headers = await request.allHeaders();
  const type = headers['content-type'] || '';
  if (/application\/x-www-form-urlencoded/i.test(type)) {
    for (const [k, v] of new URLSearchParams(request.postData() || '')) body.append(k, v);
  } else if (/multipart\/form-data/i.test(type)) {
    for (const [k, v] of multipartFields(request.postDataBuffer(), type)) body.append(k, v);
  }
  for (const [k, v] of body) params.append(k, v);
  const response = await request.response().catch(() => null);
  if(response?.finished)await response.finished();
  const captured={
    path: url.pathname, params, method: request.method(), status: response ? response.status() : 0,
    query: new URLSearchParams(url.search), body, headers, contentType: type, postData: request.postData() || '',
    frameUrl,
  };
  Object.defineProperty(captured,'response',{value:response});
  return captured;
}

/**
 * Copy captured params for a GET replay: CSRF-TOKEN and empty values are dropped,
 * `overrides` (object; null deletes a key, an array sets repeated values) applied.
 * keepEmpty: true keeps empty values, for a POST replay whose action treats an absent field
 * differently from an empty one (the request line length is no concern there).
 */
function replayParams(params, overrides = {}, { keepEmpty = false } = {}) {
  const out = new URLSearchParams();
  for (const [k, v] of params) {
    if (k === 'CSRF-TOKEN' || (v === '' && !keepEmpty) || Object.prototype.hasOwnProperty.call(overrides, k)) continue;
    out.append(k, v);
  }
  for (const [k, v] of Object.entries(overrides)) {
    if (v === null || v === undefined) continue;
    for (const one of Array.isArray(v) ? v : [v]) out.append(k, String(one));
  }
  return out;
}

// One definition of the application header and of the WAF's block page, shared with
// h.assertRefused() so the GET-reject ledger and the single-request refusal assertion cannot
// disagree about what a WAF page looks like. isWafPage stays exported from here for callers.
const { APPLICATION_HEADER, isWafPage } = h;

/**
 * Ledger of probes. Each probe snapshots, sends GET then HEAD, re-snapshots, and
 * records the outcome without throwing; assertAllRefused() throws with every open
 * route named. `snapshot` must read ONLY rows the check owns.
 */
function createLedger(name) {
  const entries = [];
  return {
    entries,
    async probe(s, { label, path, params, snapshot, methods = ['GET', 'HEAD'], requireStatus = true, expect405 = false, expectAllow }) {
      const url = new URL(`${path}?${params.toString()}`, s.config.baseUrl.origin).toString();
      const entry = { label, path: path.replace(/^\/[^/]+/, ''), answers: [], changed: false, changedBy: [],
        blocked: false, errored: false, unverified: false };
      h.assert(url.length < 7000, `${label}: the replayed GET is too long for a request line (${url.length})`);
      for (const method of methods) {
        const before = snapshot();
        const response = await authenticatedProbe(s, url, { method });
        const status = response.status();
        const body = method === 'GET' ? await response.text().catch(() => '') : '';
        const after = snapshot();
        const waf = isWafPage(status, body);
        // A 403 only counts as the application's refusal on POSITIVE evidence that CARLOS wrote the
        // response: its own filters add X-Permitted-Cross-Domain-Policies to every response, which
        // the WAF's nginx error page (and any blank or custom proxy answer) does not carry. This
        // works for HEAD too, where there is no body to recognise a WAF page by. An unmarked 403 is
        // inconclusive. A 405 needs the same evidence (h.assertRefused() judges both alike): the nginx front door
        // and the container's default servlet answer 405 too, and neither says anything about the route.
        const fromApplication = Object.prototype.hasOwnProperty.call(response.headers(), APPLICATION_HEADER);
        const unverified403 = status === 403 && !waf && !fromApplication;
        const unverified405 = status === 405 && !fromApplication && !(body && h.isApplicationErrorPage(body));
        // expect405: the route's GET guard answers 405 (HttpMethodGuardFilter or the controller's own requirePost), so a
        // 403 there is a privilege refusal that would hide a missing method guard.
        const refused = (status === 405 && !unverified405) || (!expect405 && status === 403 && !waf && fromApplication);
        const allow = response.headers().allow;
        const wrongAllow = expectAllow !== undefined && allow !== expectAllow;
        entry.answers.push(`${method} ${status}${waf ? ' (WAF page)' : ''}${unverified403 || unverified405 ? ' (unverified origin)' : ''}`
          + `${wrongAllow ? ` (Allow: ${allow ?? '<missing>'}; expected ${expectAllow})` : ''}`);
        if (before !== after) { entry.changed = true; entry.changedBy.push(method); }
        // Whatever the include rules allow, a WAF block or a 5xx means the application never
        // answered the question: it must not read as "refused" just because the rows are unchanged.
        if (waf) entry.blocked = true;
        if (status >= 500) entry.errored = true;
        if (unverified403 || unverified405) entry.unverified = true;
        // requireStatus=false: an include()d gate cannot set a status (the container ignores
        // sendError inside an include), so only the absence of a write can be asserted.
        if ((!refused && requireStatus) || wrongAllow) entry.open = true;
      }
      entries.push(entry);
      const flaws = [entry.blocked && 'WAF block', entry.errored && 'server error', entry.unverified && '403 or 405 of unverified origin']
        .filter(Boolean).join(', ');
      const verdict = entry.changed ? `WROTE (${entry.changedBy.join('/')})`
        : flaws ? `INCONCLUSIVE (${flaws})`
          : entry.open ? 'answered (no write seen)'
            : requireStatus ? 'refused' : 'no write (status not assertable through include)';
      console.log(`  probe ${name}: ${label} -> ${entry.answers.join(', ')}; ${verdict}`);
      return entry;
    },
    assertAllRefused() {
      const failed = entries.filter(e => e.changed || e.open || e.blocked || e.errored || e.unverified);
      h.assert(entries.length > 0, 'No GET probe was recorded');
      h.assert(!failed.length, `${failed.length} of ${entries.length} state-changing route(s) did not refuse GET/HEAD: `
        + failed.map(e => `${e.label} [${e.path}] ${e.answers.join(', ')}${e.changed ? ` and the ${e.changedBy.join('/')} CHANGED the owned rows` : ''}`
          + `${e.blocked ? ' (blocked by the WAF before the application saw it)' : ''}${e.errored ? ' (server error, not a refusal)' : ''}`
          + `${e.unverified ? ' (a 403 could not be attributed to the application)' : ''}`)
          .join('; '));
      return entries.length;
    },
  };
}

/**
 * Move recorder entries that match `needle` (a known, separately tracked defect such as the
 * missing /styles.css, finding L87) out of the strict recorder and return them, so the caller
 * can REPORT them in its final assertion instead of failing an unrelated step on them.
 */
function takeKnownNoise(recorder, needle) {
  const taken = [];
  for (const key of ['consoleIssues', 'requestFailures', 'badResponses']) {
    const list = recorder[key] || [];
    for (let i = list.length - 1; i >= 0; i--) {
      if (JSON.stringify(list[i]).includes(needle)) taken.push(...list.splice(i, 1));
    }
  }
  return taken;
}

module.exports = { captureRequest, replayParams, createLedger, multipartFields, isWafPage, takeKnownNoise };
