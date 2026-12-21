#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * You may redistribute it and/or modify it under version 3 of the License,
 * or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * Are the OAuth web-service surfaces published on a deployed system, do they keep
 * their authentication boundaries, and is the session REST surface unchanged?
 *
 * WHY A DEPLOYED CHECK. Issue #3446: /ws/oauth and /ws/services answered CXF's
 * "No service was found." 404 on every packaged install, while every resource
 * unit test passed. OscarSpringContextLoader never read applicationContextREST.xml,
 * so the two JAX-RS servers were never created. Only a running deployment can show
 * that a server is published.
 *
 * WHAT IT DRIVES, in the order a third-party integrator meets it:
 *   1. Unauthenticated probes. /ws/oauth/initiate, /authorize and /token answer
 *      OAuth protocol errors (400), not 404, and /initiate refuses an unregistered
 *      consumer (401 invalid_consumer). /ws/services refuses a call without
 *      credentials and one with an unknown access token (401), and returns no
 *      patient data either way.
 *   2. The OAuth 1.0a handshake. A signed /initiate with an out-of-band callback
 *      returns a request token. The logged-in provider opens the consent page at
 *      /ws/oauth/authorize, as the integrator would send them there, and clicks
 *      Authorize, which shows the verifier. /token refuses a wrong verifier
 *      (401 token_request_rejected, the one body every refused exchange gets),
 *      exchanges the right one for an access token, and
 *      refuses a second exchange of the same request token.
 *   3. Signed data calls. /ws/services/oauth/info names the provider who
 *      authorized, and /ws/services/demographics/{id} returns that record. The same
 *      signed request sent again (same nonce) is refused, and so is the real access
 *      token signed with the wrong consumer secret (401).
 *   4. Neither surface takes the other's credential. A logged-in browser session
 *      alone is refused by /ws/services, and a signed access token alone by /ws/rs
 *      (401, no patient data).
 *   3a. The access mode (#4419). By default (EXPECT_OAUTH_MODE=legacy-restricted)
 *      /initiate accepts a request with no scope, the consent page says the
 *      permissions are not checked, and the scopeless token is refused
 *      (403 restricted_endpoint) a read in another domain and a write outside the
 *      legacy list (DELETE of a demographic that does not exist, so a regression
 *      answers 404, never deletes). With EXPECT_OAUTH_MODE=scoped (the server's
 *      oauth.scope.enforcement.enabled=true) /initiate refuses a request with no
 *      scope or an unknown one (400 invalid_scope), the token granted
 *      demographic.read is refused the same probes as insufficient_scope, and the
 *      consent page shows no warning. With legacy-full (oauth.scope.legacy.access=
 *      full) the same probes go through to the service and the full-access
 *      warning is shown.
 *   3b. In every mode the always-blocked endpoints answer 403 blocked_endpoint, and
 *      the legacy integration calls (PUT /demographics, POST
 *      /document/saveDocumentToDemographic, GET /demographics/{id}) reach their
 *      service: with an empty body the first two answer the service's own 400, so
 *      nothing is created. Under enforcement that takes a second token granted
 *      demographic.write and document.write; in the legacy modes a scopeless one.
 *   5. The session surface is unaffected. /ws/rs refuses an anonymous call and
 *      serves the logged-in browser. Its JSON dates stay epoch milliseconds: before
 *      the fix, loading applicationContextREST.xml as it was replaced the /ws/rs
 *      mapper (a shared bean id) and turned them into "yyyy-MM-dd" strings. SOAP
 *      still publishes its WSDL and still rejects an unauthenticated operation.
 *   6. Anonymous floods are bounded (#4429, #4438). Anonymous /ws/services
 *      refusals are a plain-text reason, not a CXF XMLFault naming a Java exception
 *      (which the sanitizing filter logged at ERROR). A burst of anonymous calls
 *      writes a bounded number of OAUTH_LOGIN_* audit rows, not one per call, and
 *      behind the packaged front door (EXPECT_FRONT_DOOR=true) some are answered 429.
 *
 * FIXTURE. The check inserts one ServiceClient row with a unique name, key and
 * secret, because the Administration > REST Clients page never shows a client's
 * secret. Through runCheck's cleanup hook, keyed by that client's unique consumer
 * key, it deletes the client and every request token, access token and consumed
 * nonce issued to it, whether the check passes or fails. The
 * OAUTH_LOGIN_* audit rows the interceptor writes are kept: they are the audit
 * trail. It needs MYSQL_* (assertsDatabase).
 *
 * PHI HANDLING. The demographic it reads is chosen by number from the demo
 * dataset. Its surname is used only as a needle that must NOT appear in refused
 * responses, and it is never printed. Failure messages carry statuses, never
 * response bodies from data routes.
 *
 * Defaults are for the local devcontainer:
 *   npm run test:oauth-rest-surfaces-playwright
 *
 * Optional environment (the common contract is in lib/playwright-harness.js):
 *   OAUTH_DEMOGRAPHIC_NO=1   demographic to read through both surfaces. Default:
 *                            the lowest-numbered one with a patient status date.
 *   EXPECT_OAUTH_MODE=legacy-restricted
 *                            the mode the server is configured for: legacy-restricted
 *                            (the shipped default), scoped or legacy-full. The check
 *                            fails if the server behaves as another mode.
 */
const crypto = require('crypto');
const {
  SkipCheck, appUrl, assert, assertNotErrorPage, assertStrictPage, createRecorder, createSqlRunner, insertId,
  launchBrowser, login, newContext, readConfig, sqlString, wireStrictPage, withoutQueryStrings,
} = require('./lib/playwright-harness');
const legacyHarness = require('./lib/legacy-check');
// The signer lives in lib/ so other checks can use it without loading this check (and its
// load-time EXPECT_OAUTH_MODE assertion); re-exported below for existing callers.
const { oauthHeader, oauthSignature, pct, signatureBaseUri } = require('./lib/oauth1-signing');

const CXF_NOT_PUBLISHED = 'No service was found';
// OAuthInterceptor.FailureAuditBudget.PER_ADDRESS_LIMIT plus its one suppression notice, for
// each of the (at most two) one-minute windows a burst can straddle.
const MAX_FLOOD_AUDIT_ROWS = 2 * (10 + 1);
const FLOOD_REQUESTS = 120;
// A demographic number the demo dataset does not use: the scope-refused DELETE probe targets it,
// so even a regression that let the call through could only answer 404.
const ABSENT_DEMOGRAPHIC_NO = 2147483646;
// Scopes the signed calls below need. Enforcement is on by default (#4419), so the token is
// limited to these; /ws/services/oauth/info is scope-exempt.
const REQUESTED_SCOPES = 'demographic.read provider.read';
// What the legacy integration needs under enforcement (OAuthScopes' legacy allowlist, scoped).
const LEGACY_INTEGRATION_SCOPES = 'demographic.write document.write';
const OAUTH_MODES = ['scoped', 'legacy-restricted', 'legacy-full'];
const OAUTH_MODE = process.env.EXPECT_OAUTH_MODE || 'legacy-restricted';
assert(OAUTH_MODES.includes(OAUTH_MODE), `EXPECT_OAUTH_MODE must be one of ${OAUTH_MODES.join(', ')}`);
const SCOPED = OAUTH_MODE === 'scoped';

function formFields(body) {
  return Object.fromEntries(new URLSearchParams(body.trim()));
}

function responsePathname(rawUrl) {
  try {
    return new URL(String(rawUrl)).pathname;
  } catch {
    return '';
  }
}

async function readJson(response, label) {
  const raw = await response.text();
  try {
    return JSON.parse(raw);
  } catch {
    throw new Error(`${label} returned invalid JSON (HTTP ${response.status()})`);
  }
}

/**
 * Redacts Playwright transport/call-log details so signed Authorization headers and handshake
 * tokens/verifiers never reach stdout or RESULT_JSON.
 */
function requestFailure(label, error) {
  const text = String((error && error.message) || '');
  let category = 'request failed';
  if (/timeout|timed out/i.test(text)) category = 'timed out';
  else if (/ERR_CERT_|ERR_SSL_|SELF[_ ]SIGNED|certificate/i.test(text)) category = 'TLS certificate verification failed';
  else if (/ECONNREFUSED|ECONNRESET|EHOSTUNREACH|ENOTFOUND|EAI_AGAIN|socket hang up/i.test(text)) category = 'connection failed';
  else if (/has been closed|Target (page|context|browser).*closed/i.test(text)) category = 'browser closed';
  return new Error(`${label}: ${category}`);
}

async function sendRedacted(label, operation) {
  try {
    return await operation();
  } catch (error) {
    throw requestFailure(label, error);
  }
}

/** Fails with a message that names a missing JAX-RS server rather than a generic status. */
async function expectStatus(response, expected, label) {
  const status = response.status();
  const allowed = Array.isArray(expected) ? expected : [expected];
  if (allowed.includes(status)) return;
  const body = await response.text().catch(() => '');
  assert(!(status === 404 && body.includes(CXF_NOT_PUBLISHED)),
    `${label}: CXF answered 404 "${CXF_NOT_PUBLISHED}." The JAX-RS server for this path is not `
    + 'published, so applicationContextREST.xml was not loaded into the root context (issue #3446)');
  assert(false, `${label}: expected HTTP ${allowed.join(' or ')}, got ${status}`);
}

/**
 * Removes the check's client and everything issued to it, keyed by the unique consumer key so
 * the cleanup also runs when the fixture insert succeeded but its id was never read back. Runs
 * through runCheck's cleanup hook: a cleanup failure is reported alongside the original failure
 * instead of replacing it.
 */
async function cleanup(state) {
  const errors = [];
  try {
    if (state.browser) await state.browser.close();
  } catch (error) {
    errors.push(error);
  }
  const { sql, consumerKey } = state;
  if (sql) {
    try {
      if (consumerKey) {
        const key = sqlString(consumerKey);
        const owned = `(SELECT id FROM ServiceClient WHERE clientKey=${key})`;
        sql.execute(`DELETE FROM ServiceAccessToken WHERE clientId IN ${owned};
          DELETE FROM ServiceRequestToken WHERE clientId IN ${owned};
          DELETE FROM ServiceOAuthNonce WHERE consumerKey=${key};
          DELETE FROM ServiceClient WHERE clientKey=${key}`);
        assert(sql.value(`SELECT (SELECT COUNT(*) FROM ServiceClient WHERE clientKey=${key})
            + (SELECT COUNT(*) FROM ServiceOAuthNonce WHERE consumerKey=${key})`) === '0',
        'the OAuth client fixture or its nonces were not removed');
      }
    } catch (error) {
      errors.push(error);
    } finally {
      try {
        sql.dispose();
      } catch (error) {
        errors.push(error);
      }
    }
  }
  if (errors.length === 1) throw errors[0];
  if (errors.length > 1) {
    throw new AggregateError(errors, `Multiple cleanup failures: ${errors.map((e) => e.message).join('; ')}`);
  }
}

async function main(state = {}, cancellation) {
  const checkCancellation = cancellation || (state && state.cancellation) || null;
  const config = readConfig();
  const sql = createSqlRunner(config.mysql);
  state.sql = sql;
  const app = (p) => appUrl(config.baseUrl, p);
  const clientName = `PW OAuth surfaces ${crypto.randomUUID()}`;
  const consumerKey = crypto.randomBytes(12).toString('hex');
  const consumerSecret = crypto.randomBytes(12).toString('hex');

  const providerNo = sql.value(
    `SELECT provider_no FROM security WHERE user_name=${sqlString(config.testUser)} LIMIT 1`);
  assert(providerNo, `${config.testUser} has no security row; the check needs the login account's provider`);
  const demographicNo = process.env.OAUTH_DEMOGRAPHIC_NO || sql.value(
    `SELECT demographic_no FROM demographic WHERE patient_status_date > '1900-01-01'
      ORDER BY demographic_no LIMIT 1`);
  if (!/^\d+$/.test(String(demographicNo))) {
    throw new SkipCheck('no demographic with a patient status date; load the demo dataset or set OAUTH_DEMOGRAPHIC_NO');
  }
  const surname = (sql.value(`SELECT last_name FROM demographic WHERE demographic_no=${demographicNo}`) || '').trim();
  if (!surname) throw new SkipCheck('selected demographic does not exist or has no non-empty surname');
  const noPatientData = async (response, label) => {
    assert(!(await response.text()).includes(surname), `${label} returned the patient's surname`);
  };

  if (checkCancellation) await checkCancellation.throwIfCancelled();
  // uri='oob': OscarOAuthDataProvider allows an out-of-band callback only for a client
  // registered as out-of-band, and the verifier is then shown instead of redirected.
  state.consumerKey = consumerKey;
  insertId(sql, `INSERT INTO ServiceClient(name,clientKey,clientSecret,uri,lifetime)
      VALUES(${sqlString(clientName)},${sqlString(consumerKey)},${sqlString(consumerSecret)},'oob',3600)`,
  'ServiceClient');

  const recorder = createRecorder();
  state.browser = await launchBrowser(config);
  // A cookie-less context: what an integrator's server, or a stranger, sends.
  const anon = (await newContext(state.browser, config)).request;
  const demoUrl = app(`/ws/services/demographics/${demographicNo}`);
  const json = { Accept: 'application/json' };

  // 1. Published, and fail-closed without credentials.
  let r = await sendRedacted('POST /ws/oauth/initiate without OAuth parameters',
    () => anon.post(app('/ws/oauth/initiate'), { form: {}, maxRedirects: 0 }));
  await expectStatus(r, 400, 'POST /ws/oauth/initiate without OAuth parameters');
  assert((await r.text()).includes('invalid_oauth_parameters'),
    'POST /ws/oauth/initiate without OAuth parameters did not name the missing parameters');
  r = await sendRedacted('GET /ws/oauth/authorize without a request token',
    () => anon.get(app('/ws/oauth/authorize'), { maxRedirects: 0 }));
  await expectStatus(r, 400, 'GET /ws/oauth/authorize without a request token');
  r = await sendRedacted('POST /ws/oauth/token without OAuth parameters',
    () => anon.post(app('/ws/oauth/token'), { form: {}, maxRedirects: 0 }));
  await expectStatus(r, 400, 'POST /ws/oauth/token without OAuth parameters');
  const strangerUrl = app('/ws/oauth/initiate');
  r = await sendRedacted('signed POST /ws/oauth/initiate from an unregistered consumer', () => anon.post(strangerUrl, {
    maxRedirects: 0,
    headers: {
      Authorization: oauthHeader({
        method: 'POST', url: strangerUrl, consumerKey: crypto.randomBytes(12).toString('hex'),
        consumerSecret: crypto.randomBytes(12).toString('hex'), extra: { oauth_callback: 'oob' },
      }),
    },
  }));
  await expectStatus(r, 401, 'signed POST /ws/oauth/initiate from an unregistered consumer');
  assert((await r.text()).includes('invalid_consumer'),
    '/ws/oauth/initiate did not name an unregistered consumer as invalid_consumer');

  const anonymousProbes = [
    { route: '/ws/services/oauth/info', label: 'anonymous GET /ws/services/oauth/info' },
    { route: `/ws/services/demographics/${demographicNo}`, label: 'anonymous GET /ws/services/demographics/{id}' },
  ];
  for (const { route, label } of anonymousProbes) {
    r = await sendRedacted(label, () => anon.get(app(route), { headers: json, maxRedirects: 0 }));
    await expectStatus(r, 401, label);
    // #4438: OAuth1ExceptionMapper answers with the reason. Without it CXF wrote an XMLFault naming
    // the Java exception, which ResponseSanitizationFilter replaced and logged at ERROR every time.
    const refusal = await r.text();
    assert(refusal.trim() === 'authentication_required',
      `${label} did not answer the plain reason authentication_required (got ${refusal.length} chars`
      + `${/Exception|XMLFault/.test(refusal) ? ' naming a Java exception or an XMLFault' : ''})`);
    await noPatientData(r, label);
  }
  r = await sendRedacted('GET /ws/services/demographics/{id} with an unknown access token', () => anon.get(demoUrl, {
    maxRedirects: 0,
    headers: {
      ...json,
      Authorization: oauthHeader({
        method: 'GET', url: demoUrl, consumerKey, consumerSecret,
        token: crypto.randomBytes(12).toString('hex'), tokenSecret: 'not-a-token-secret',
      }),
    },
  }));
  await expectStatus(r, 401, 'GET /ws/services/demographics/{id} with an unknown access token');
  await noPatientData(r, 'an OAuth call with an unknown access token');

  // 2. Handshake. Under enforcement (#4419) /initiate refuses a request token with no scope
  // or an unknown one before it persists anything. In a legacy mode, the default, it accepts a
  // request with no scope, as the legacy integration sends.
  if (SCOPED) {
    for (const [label, query] of [['no scope', ''], ['an unknown scope', `?scope=${pct('everything.write')}`]]) {
      const refusedUrl = app(`/ws/oauth/initiate${query}`);
      r = await sendRedacted(`signed POST /ws/oauth/initiate with ${label}`, () => anon.post(refusedUrl, {
        maxRedirects: 0,
        headers: {
          Authorization: oauthHeader({
            method: 'POST', url: refusedUrl, consumerKey, consumerSecret, extra: { oauth_callback: 'oob' },
          }),
        },
      }));
      await expectStatus(r, 400, `signed POST /ws/oauth/initiate with ${label}`);
      assert((await r.text()).includes('invalid_scope'),
        `/ws/oauth/initiate with ${label} did not answer invalid_scope: is oauth.scope.enforcement.enabled off?`);
    }
    assert(sql.value(`SELECT COUNT(*) FROM ServiceRequestToken WHERE clientId=
        (SELECT id FROM ServiceClient WHERE clientKey=${sqlString(consumerKey)})`) === '0',
    'a refused /ws/oauth/initiate still stored a request token');
  }

  if (checkCancellation) await checkCancellation.throwIfCancelled();
  const context = await newContext(state.browser, config);
  await login(context, config, recorder);

  /**
   * Request token, consent in the browser, access token. The consent page must name the client,
   * list the requested scopes, and carry exactly the warning the server's mode calls for.
   */
  const authorize = async (scopes, { probeExchange = false } = {}) => {
    if (checkCancellation) await checkCancellation.throwIfCancelled();
    const initiateUrl = app(`/ws/oauth/initiate${scopes ? `?scope=${pct(scopes)}` : ''}`);
    r = await sendRedacted(`signed POST /ws/oauth/initiate${scopes ? '' : ' with no scope'}`, () => anon.post(initiateUrl, {
      maxRedirects: 0,
      headers: {
        Authorization: oauthHeader({
          method: 'POST', url: initiateUrl, consumerKey, consumerSecret, extra: { oauth_callback: 'oob' },
        }),
      },
    }));
    await expectStatus(r, 200, `signed POST /ws/oauth/initiate${scopes ? '' : ' with no scope'}`);
    const requestToken = formFields(await r.text());
    assert(requestToken.oauth_token && requestToken.oauth_token_secret
      && requestToken.oauth_callback_confirmed === 'true',
    '/ws/oauth/initiate did not return oauth_token, oauth_token_secret and oauth_callback_confirmed=true');

    if (checkCancellation) await checkCancellation.throwIfCancelled();
    const consent = await context.newPage();
    let verifier;
    try {
      wireStrictPage(consent, 'oauth-consent', recorder);
      const consentResponse = await sendRedacted('GET /ws/oauth/authorize', () => consent.goto(
        app(`/ws/oauth/authorize?oauth_token=${pct(requestToken.oauth_token)}`), { waitUntil: 'load' }));
      assert(consentResponse && consentResponse.status() === 200,
        `the consent page answered HTTP ${consentResponse && consentResponse.status()}`);
      try {
        await assertNotErrorPage(consent, 'OAuth consent page');
        const consentText = await consent.locator('body').innerText();
        assert(consentText.includes(clientName), 'the consent page does not name the requesting application');
        for (const scope of (scopes || '').split(' ').filter(Boolean)) {
          assert(consentText.includes(scope), `the consent page does not list the requested scope ${scope}`);
        }
        const warnings = {
          scoped: null, 'legacy-restricted': '#legacyRestrictedWarning', 'legacy-full': '#fullAccessWarning',
        };
        for (const [mode, selector] of Object.entries(warnings)) {
          if (!selector) continue;
          const shown = await consent.locator(selector).count() > 0;
          assert(shown === (mode === OAUTH_MODE),
            shown ? `the consent page shows the ${mode} warning (${selector}); the server is not in ${OAUTH_MODE} mode`
              : `the consent page lacks the ${mode} warning (${selector}) the server's mode calls for`);
        }
      } catch (error) {
        if (checkCancellation && checkCancellation.isCancellation(error)) throw error;
        throw new Error(withoutQueryStrings(error && error.message ? error.message : 'OAuth consent page check failed'));
      }
      if (checkCancellation) await checkCancellation.throwIfCancelled();
      const approval = await sendRedacted('POST /ws/oauth/authorize', async () => {
        const settled = await Promise.allSettled([
          consent.waitForResponse((resp) => resp.request().method() === 'POST'
            && responsePathname(resp.url()).endsWith('/ws/oauth/authorize'), { timeout: 30000 }),
          consent.locator('#scopeForm button[type="submit"]').click(),
        ]);
        const rejected = settled.find((item) => item.status === 'rejected');
        if (rejected) throw rejected.reason;
        return settled[0].value;
      });
      assert(approval.status() === 200, `approving the request token answered HTTP ${approval.status()}`);
      verifier = formFields(await approval.text()).oauth_verifier;
      assert(verifier, 'approving the request token did not show an oauth_verifier');
    } finally {
      await consent.close().catch(() => {});
    }

    if (checkCancellation) await checkCancellation.throwIfCancelled();
    const tokenUrl = app('/ws/oauth/token');
    const exchange = (oauthVerifier, label) => sendRedacted(label, () => anon.post(tokenUrl, {
      maxRedirects: 0,
      headers: {
        Authorization: oauthHeader({
          method: 'POST', url: tokenUrl, consumerKey, consumerSecret,
          token: requestToken.oauth_token, tokenSecret: requestToken.oauth_token_secret,
          extra: { oauth_verifier: oauthVerifier },
        }),
      },
    }));
    if (probeExchange) {
      r = await exchange(`${verifier}x`, 'signed POST /ws/oauth/token with the wrong verifier');
      await expectStatus(r, 401, 'signed POST /ws/oauth/token with the wrong verifier');
      // Every refused exchange answers the same body, so a wrong verifier is not told apart
      // from a bad signature or another consumer's request token.
      assert((await r.text()).trim() === 'token_request_rejected',
        '/ws/oauth/token did not refuse a wrong verifier with the uniform token_request_rejected body');
    }
    r = await exchange(verifier, 'signed POST /ws/oauth/token');
    await expectStatus(r, 200, 'signed POST /ws/oauth/token');
    const accessToken = formFields(await r.text());
    assert(accessToken.oauth_token && accessToken.oauth_token_secret,
      '/ws/oauth/token did not return oauth_token and oauth_token_secret');
    if (probeExchange) {
      // Request tokens are single-use (OscarOAuthDataProvider.createAccessToken deletes it).
      r = await exchange(verifier, 'a second /ws/oauth/token exchange of the same request token (fresh nonce)');
      await expectStatus(r, 401, 'a second /ws/oauth/token exchange of the same request token (fresh nonce)');
    }
    return accessToken;
  };

  // In the legacy modes the token is requested the way the legacy integration does: no scope.
  const accessToken = await authorize(SCOPED ? REQUESTED_SCOPES : '', { probeExchange: true });

  if (checkCancellation) await checkCancellation.throwIfCancelled();
  // 3. Signed calls on the OAuth-guarded data API.
  const signed = (method, url, token = accessToken, secret = consumerSecret) => oauthHeader({
    method, url, consumerKey, consumerSecret: secret,
    token: token.oauth_token, tokenSecret: token.oauth_token_secret,
  });
  const signedGet = (url, secret = consumerSecret) => signed('GET', url, accessToken, secret);
  const infoUrl = app('/ws/services/oauth/info');
  const infoAuthorization = signedGet(infoUrl);
  r = await sendRedacted('signed GET /ws/services/oauth/info',
    () => anon.get(infoUrl, { maxRedirects: 0, headers: { ...json, Authorization: infoAuthorization } }));
  await expectStatus(r, 200, 'signed GET /ws/services/oauth/info');
  const oauthInfo = await readJson(r, 'signed GET /ws/services/oauth/info');
  assert(String(oauthInfo.login) === String(providerNo),
    '/ws/services/oauth/info does not name the provider who authorized the token');

  r = await sendRedacted('signed GET /ws/services/demographics/{id}',
    () => anon.get(demoUrl, { maxRedirects: 0, headers: { ...json, Authorization: signedGet(demoUrl) } }));
  await expectStatus(r, 200, 'signed GET /ws/services/demographics/{id}');
  const oauthDemo = await readJson(r, 'signed GET /ws/services/demographics/{id}');
  assert(String(oauthDemo.demographicNo) === String(demographicNo),
    '/ws/services/demographics/{id} returned a different record than the one requested');

  // 3a. Under enforcement the token holds demographic.read and provider.read only (#4419); in
  // legacy-restricted mode it holds nothing and may call only the legacy integration endpoints; in
  // legacy-full mode it may call anything the provider can.
  const refusedAs = async (response, reason, label) => {
    await expectStatus(response, 403, label);
    assert((await response.text()).trim() === reason, `${label} was not refused as ${reason}`);
  };
  const outsideGrant = { scoped: 'insufficient_scope', 'legacy-restricted': 'restricted_endpoint' }[OAUTH_MODE];
  const ticklerUrl = app('/ws/services/tickler/mine');
  r = await sendRedacted('signed GET /ws/services/tickler/mine',
    () => anon.get(ticklerUrl, { maxRedirects: 0, headers: { ...json, Authorization: signedGet(ticklerUrl) } }));
  if (outsideGrant) {
    await refusedAs(r, outsideGrant, 'signed GET /ws/services/tickler/mine with a token granted no tickler scope');
  } else {
    await expectStatus(r, 200, 'signed GET /ws/services/tickler/mine under full legacy access');
  }
  const deleteUrl = app(`/ws/services/demographics/${ABSENT_DEMOGRAPHIC_NO}`);
  r = await sendRedacted('signed DELETE /ws/services/demographics/{id}',
    () => anon.delete(deleteUrl, { maxRedirects: 0, headers: { ...json, Authorization: signed('DELETE', deleteUrl) } }));
  if (outsideGrant) {
    await refusedAs(r, outsideGrant, 'signed DELETE /ws/services/demographics/{id} with only demographic.read');
  } else {
    await expectStatus(r, 404, 'signed DELETE of an absent demographic under full legacy access');
  }
  // The same write through the .json extension mapping CXF strips before routing: before #4419 its
  // root read as "demographics.json", which needed no scope at all.
  const deleteJsonUrl = `${deleteUrl}.json`;
  r = await sendRedacted('signed DELETE /ws/services/demographics/{id}.json',
    () => anon.delete(deleteJsonUrl, { maxRedirects: 0, headers: { ...json, Authorization: signed('DELETE', deleteJsonUrl) } }));
  await expectStatus(r, outsideGrant ? 403 : 404, 'signed DELETE /ws/services/demographics/{id}.json');

  // 3b. Closed to every OAuth client in every mode: server administration and account reconnaissance.
  for (const route of ['/ws/services/jobs/all', '/ws/services/persona/rights']) {
    const blockedUrl = app(route);
    r = await sendRedacted(`signed GET ${route}`,
      () => anon.get(blockedUrl, { maxRedirects: 0, headers: { ...json, Authorization: signedGet(blockedUrl) } }));
    await refusedAs(r, 'blocked_endpoint', `signed GET ${route} (${OAUTH_MODE})`);
  }
  // The legacy integration calls reach their service. An empty JSON body is refused by the service itself
  // (400: a demographicNo, or a title and file, is required), so nothing is created; the status
  // proves the call got past the OAuth gate. Under enforcement the first token's demographic.read
  // cannot, and a second token granted what the legacy integration needs can.
  const legacyCalls = [
    ['PUT', app('/ws/services/demographics/'), 'PUT /ws/services/demographics/'],
    ['POST', app('/ws/services/document/saveDocumentToDemographic/'), 'POST /ws/services/document/saveDocumentToDemographic/'],
  ];
  const legacyCall = async (method, url, token, label) => sendRedacted(label, () => anon.fetch(url, {
    method,
    maxRedirects: 0,
    headers: { ...json, 'Content-Type': 'application/json', Authorization: signed(method, url, token) },
    data: '{}',
  }));
  if (SCOPED) {
    for (const [method, url, label] of legacyCalls) {
      await refusedAs(await legacyCall(method, url, accessToken, label), 'insufficient_scope',
        `${label} with only demographic.read`);
    }
  }
  const legacyToken = SCOPED ? await authorize(LEGACY_INTEGRATION_SCOPES) : accessToken;
  for (const [method, url, label] of legacyCalls) {
    await expectStatus(await legacyCall(method, url, legacyToken, label), 400,
      `${label} with an empty body${SCOPED ? ' and the legacy integration scopes' : ` (${OAUTH_MODE})`}`);
  }
  r = await sendRedacted('GET /ws/services/demographics/{id}',
    () => anon.get(demoUrl, { maxRedirects: 0, headers: { ...json, Authorization: signed('GET', demoUrl, legacyToken) } }));
  await expectStatus(r, 200, `GET /ws/services/demographics/{id}${SCOPED ? ' with the legacy integration scopes' : ''}`);

  r = await sendRedacted('a replayed signed request (same nonce)',
    () => anon.get(infoUrl, { maxRedirects: 0, headers: { ...json, Authorization: infoAuthorization } }));
  await expectStatus(r, 401, 'a replayed signed request (same nonce)');
  // The real access token, signed with the wrong consumer secret: only the HMAC is wrong.
  r = await sendRedacted('GET /ws/services/demographics/{id} with a forged signature',
    () => anon.get(demoUrl, { maxRedirects: 0, headers: { ...json, Authorization: signedGet(demoUrl, 'not-the-secret') } }));
  await expectStatus(r, 401, 'GET /ws/services/demographics/{id} with a forged signature');
  await noPatientData(r, 'an OAuth call with a forged signature');

  if (checkCancellation) await checkCancellation.throwIfCancelled();
  // 4. Neither surface accepts the other's credential.
  r = await sendRedacted('GET /ws/services/demographics/{id} with only a browser session',
    () => context.request.get(demoUrl, { maxRedirects: 0, headers: json }));
  await expectStatus(r, 401, 'GET /ws/services/demographics/{id} with only a browser session');
  await noPatientData(r, 'a session-only call to /ws/services');
  const sessionDemoUrl = app(`/ws/rs/demographics/${demographicNo}`);
  r = await sendRedacted('GET /ws/rs/demographics/{id} with only a signed OAuth access token',
    () => anon.get(sessionDemoUrl, { maxRedirects: 0, headers: { ...json, Authorization: signedGet(sessionDemoUrl) } }));
  await expectStatus(r, 401, 'GET /ws/rs/demographics/{id} with only a signed OAuth access token');
  await noPatientData(r, 'an OAuth-only call to /ws/rs');

  // 5. The session surface and SOAP are unaffected.
  r = await sendRedacted('anonymous GET /ws/rs/status/checkIfAuthed',
    () => anon.get(app('/ws/rs/status/checkIfAuthed'), { maxRedirects: 0 }));
  await expectStatus(r, 401, 'anonymous GET /ws/rs/status/checkIfAuthed');
  r = await sendRedacted('session GET /ws/rs/status/checkIfAuthed',
    () => context.request.get(app('/ws/rs/status/checkIfAuthed'), { maxRedirects: 0 }));
  await expectStatus(r, 200, 'session GET /ws/rs/status/checkIfAuthed');
  r = await sendRedacted('session GET /ws/rs/demographics/{id}',
    () => context.request.get(sessionDemoUrl, { maxRedirects: 0, headers: json }));
  await expectStatus(r, 200, 'session GET /ws/rs/demographics/{id}');
  const sessionRecord = await readJson(r, 'session GET /ws/rs/demographics/{id}');
  assert(typeof sessionRecord.patientStatusDate === 'number',
    `session /ws/rs serialized patientStatusDate as a ${typeof sessionRecord.patientStatusDate}, not epoch `
    + 'milliseconds: the OAuth context has replaced the /ws/rs JSON mapper (shared bean id, issue #3446)');

  r = await sendRedacted('GET /ws/LoginService?wsdl', () => anon.get(app('/ws/LoginService?wsdl'), { maxRedirects: 0 }));
  await expectStatus(r, 200, 'GET /ws/LoginService?wsdl');
  assert((await r.text()).includes('wsdl:definitions'), '/ws/LoginService?wsdl did not return a WSDL');
  // A real operation, not an empty envelope: WS-Security rejects it before unmarshalling,
  // so an ungated endpoint would answer 200 rather than fail somewhere later.
  r = await sendRedacted('unauthenticated SOAP getDemographic', () => anon.post(app('/ws/DemographicService'), {
    maxRedirects: 0,
    headers: { 'Content-Type': 'text/xml' },
    data: '<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body>'
      + `<getDemographic xmlns="http://ws.oscarehr.org/"><arg0>${demographicNo}</arg0></getDemographic>`
      + '</s:Body></s:Envelope>',
  }));
  await expectStatus(r, [400, 401], 'unauthenticated SOAP getDemographic');

  if (checkCancellation) await checkCancellation.throwIfCancelled();
  // 6. An anonymous burst (#4429). Rows are counted by id, not time, so the app's and the
  // database's clocks cannot disagree. Last, because behind the front door it uses up this
  // address's API request budget for a few seconds.
  const lastLogId = Number(sql.value('SELECT COALESCE(MAX(id), 0) FROM log'));
  const floodUrl = app('/ws/services/oauth/info');
  const statuses = await Promise.all(Array.from({ length: FLOOD_REQUESTS },
    () => sendRedacted('anonymous flood GET /ws/services/oauth/info',
      () => anon.get(floodUrl, { maxRedirects: 0, headers: json }).then((resp) => resp.status()))));
  const unexpected = statuses.filter((status) => status !== 401 && status !== 429);
  assert(unexpected.length === 0,
    `an anonymous burst on /ws/services answered statuses other than 401 and 429: ${[...new Set(unexpected)].join(', ')}`);
  const throttled = statuses.filter((status) => status === 429).length;
  if (config.expectFrontDoor) {
    assert(throttled > 0,
      `${FLOOD_REQUESTS} concurrent anonymous /ws/services calls through the front door drew no 429: `
      + 'the carlos_wsapi limit_req zone is not applied (#4429)');
  }
  const auditRows = Number(sql.value(`SELECT COUNT(*) FROM log WHERE id > ${lastLogId}
      AND action IN ('OAUTH_LOGIN_FAILURE', 'OAUTH_LOGIN_FAILURES_SUPPRESSED')`));
  assert(auditRows <= MAX_FLOOD_AUDIT_ROWS,
    `${FLOOD_REQUESTS - throttled} anonymous /ws/services refusals wrote ${auditRows} audit rows; `
    + `the failure audit budget allows at most ${MAX_FLOOD_AUDIT_ROWS} (#4429)`);

  if (checkCancellation) await checkCancellation.throwIfCancelled();
  assertStrictPage(recorder);
  return { surfaces: 4, handshake: 'oob', mode: OAUTH_MODE, flood: { requests: FLOOD_REQUESTS, throttled, auditRows } };
}

if (require.main === module) {
  const state = {};
  legacyHarness.runLegacyCheck('oauth-rest-surfaces', async ({ cancellation }) => {
    state.cancellation = cancellation;
    try {
      return await main(state, cancellation);
    } catch (error) {
      throw legacyHarness.sanitizedError(error, cancellation && cancellation.isCancellation);
    }
  }, {
    realSignalCheckpoints: true,
    cleanup: async () => {
      try {
        await cleanup(state);
      } catch (error) {
        throw legacyHarness.sanitizedError(error, state.cancellation && state.cancellation.isCancellation);
      }
    },
  });
}
module.exports = { main, cleanup, readJson, oauthHeader, oauthSignature, pct, signatureBaseUri };
