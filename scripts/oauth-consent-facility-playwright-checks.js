#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later. */
// #6861: a consent-page (/ws/oauth/authorize) sign-in by a provider assigned to two facilities.
// The consent flow must hold the OAuth request token until a facility is chosen: the page offers
// the facility choices itself, an approval while the choice is pending is refused without binding
// the token or spending the consent nonce (LoginFilter's pending-facility gate redirects it to
// /select_facility; AuthorizeResource's own 409 is a second line, pinned by unit tests), and
// choosing one resumes the original consent form. Only approval binds the provider. Uses a throwaway login (never the shared test account), an
// owned cloned facility and an owned OAuth client; credentials are never logged.
const crypto = require('node:crypto');
const h = require('./lib/playwright-harness');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { throwawayLoginFixture } = require('./lib/throwaway-login-fixture');
const { oauthHeader } = require('./oauth-rest-surfaces-playwright-checks');
const { cleanupClients } = require('./oauth-token-lifecycle-playwright-checks');

const q = h.sqlString;
const TIMEOUT = 30000;
const fields = text => Object.fromEntries(new URLSearchParams(text.trim()));

async function workflow(s) {
  const { sql, marker, provider, config } = s;
  const app = route => h.appUrl(config.baseUrl, route);
  const existing = sql.value(`SELECT pf.facility_id FROM provider_facility pf JOIN Facility f ON f.id=pf.facility_id
    WHERE pf.provider_no=${q(provider)} AND f.disabled=0 ORDER BY f.id LIMIT 1`);
  if (!/^[1-9]\d*$/.test(existing)) throw new h.SkipCheck('The configured provider needs an existing active facility');
  const existingName = sql.value(`SELECT name FROM Facility WHERE id=${existing}`);

  // Cleanups run in reverse: OAuth client rows, then the login (and its provider_facility rows),
  // then the facility the login was linked to.
  const facilityName = `${marker} OAuth facility`;
  let facility;
  s.cleanup(() => {
    if (!facility) return;
    h.assert(sql.value(`SELECT COUNT(*) FROM Facility WHERE id=${facility} AND name=${q(facilityName)}`) === '1',
      'Facility fixture ownership changed');
    sql.execute(`DELETE FROM provider_facility WHERE facility_id=${facility};
      DELETE FROM Facility WHERE id=${facility} AND name=${q(facilityName)}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM Facility WHERE id=${facility}`) === '0', 'Facility cleanup failed');
  });
  const login = throwawayLoginFixture({ sql, marker, provider, testUser: config.testUser });
  s.cleanup(() => login.cleanup());
  const client = { name: `${marker}-facility`, key: crypto.randomBytes(8).toString('hex'), secret: crypto.randomBytes(8).toString('hex') };
  s.cleanup(() => cleanupClients(sql, [client]));

  // Clone configuration only, never provider membership or clinical data.
  const columns = sql.rows("SELECT COLUMN_NAME FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='Facility' AND COLUMN_NAME NOT IN ('id','name','lastUpdated') ORDER BY ORDINAL_POSITION").flat();
  h.assert(columns.length > 10 && columns.every(column => /^[A-Za-z][A-Za-z0-9_]*$/.test(column)), 'Unexpected facility schema');
  const cloned = columns.map(column => `\`${column}\``).join(',');
  facility = sql.value(`INSERT INTO Facility (name,lastUpdated,${cloned}) SELECT ${q(facilityName)},NOW(),${cloned} FROM Facility WHERE id=${existing}; SELECT LAST_INSERT_ID()`);
  h.assert(/^[1-9]\d*$/.test(facility) && facility !== existing, 'Owned facility was not created');
  login.create();
  const throwaway = login.providerNo;
  sql.execute(`INSERT INTO provider_facility(provider_no,facility_id) VALUES (${q(throwaway)},${existing}),(${q(throwaway)},${facility})`);
  h.assert(sql.value(`SELECT COUNT(*) FROM ServiceClient WHERE clientKey=${q(client.key)} OR name=${q(client.name)}`) === '0', 'OAuth fixture key/name collision');
  client.id = sql.value(`INSERT INTO ServiceClient(name,clientKey,clientSecret,uri,lifetime) VALUES(${q(client.name)},${q(client.key)},${q(client.secret)},'oob',3600); SELECT LAST_INSERT_ID()`);
  h.assert(/^[1-9]\d*$/.test(client.id), 'OAuth fixture was not created');

  // The consent browser has no session of its own; API calls are signed and carry no cookies.
  const browser = s.context.browser();
  const consent = await h.newContext(browser, config);
  consent.setDefaultTimeout(TIMEOUT);
  consent.on('page', page => h.wireStrictPage(page, 'oauth-consent-facility', s.recorder));
  s.cleanup(() => consent.close());
  const signer = await h.newContext(browser, config);
  s.cleanup(() => signer.close());
  const sign = (method, url, token, extra) => oauthHeader({ method, url, consumerKey: client.key, consumerSecret: client.secret,
    token: token?.oauth_token, tokenSecret: token?.oauth_token_secret, extra });
  const boundProvider = tokenId => sql.value(`SELECT COALESCE(providerNo,'') FROM ServiceRequestToken WHERE clientId=${client.id} AND tokenId=${q(tokenId)}`);

  let request, page;
  await s.step('a consent-page sign-in with two facilities offers the choices and binds nothing yet', async () => {
    const initiate = app('/ws/oauth/initiate?scope=demographic.read');
    const response = await signer.request.post(initiate, { headers: { Authorization: sign('POST', initiate, null, { oauth_callback: 'oob' }) } });
    h.assert(response.status() === 200, 'OAuth request-token initiation failed');
    request = fields(await response.text());
    h.assert(request.oauth_token && request.oauth_token_secret, 'OAuth request-token contract is incomplete');
    page = await consent.newPage();
    await page.goto(app(`/ws/oauth/authorize?oauth_token=${encodeURIComponent(request.oauth_token)}`), { waitUntil: 'load' });
    await page.locator('#username').fill(login.username);
    await page.locator('#password').fill(config.testPassword);
    await page.locator('#pin').fill(config.testPin);
    await page.getByRole('button', { name: 'Sign in', exact: true }).click();
    const choices = page.locator('#oauthFacilityChoices button');
    await page.locator('#oauthFacilityForm').waitFor({ state: 'visible' });
    await choices.first().waitFor();
    const names = (await choices.allTextContents()).map(name => name.trim()).sort();
    h.assert(JSON.stringify(names) === JSON.stringify([existingName, facilityName].sort()),
      'The consent page did not offer exactly the provider\'s two facilities');
    h.assert(!(await page.locator('#loggedin_div').isVisible()), 'Consent was offered before a facility was chosen');
    h.assert(!(await page.locator('#login_error').isVisible()), 'The facility choice was reported as a sign-in failure');
    h.assert(boundProvider(request.oauth_token) === '', 'The request token was bound before a facility was chosen');
  });

  await s.step('approval is refused while the facility choice is pending, without spending the consent nonce', async () => {
    const nonce = await page.locator('#scopeForm input[name="session_authenticity_token"]').inputValue();
    h.assert(nonce, 'The consent form carries no authenticity token');
    const refused = await page.request.post(app('/ws/oauth/authorize'), {
      form: { oauth_token: request.oauth_token, session_authenticity_token: nonce, oauthDecision: 'allow' }, maxRedirects: 0 });
    // The pending-facility gate answers before the resource; either refusal keeps the nonce, and
    // the last step proves it by approving with this same form.
    const location = refused.headers().location || '';
    const gated = refused.status() === 302 && new URL(location, app('/')).pathname === new URL(app('/select_facility')).pathname;
    const resourceRefused = refused.status() === 409 && (await refused.text()).trim() === 'facility_selection_required';
    h.assert(gated || resourceRefused,
      `Approval during facility selection was not refused (HTTP ${refused.status()})`);
    h.assert(boundProvider(request.oauth_token) === '', 'A refused approval bound the request token');
  });

  await s.step('choosing a facility records the audit and resumes consent without binding the request token', async () => {
    const logStart = sql.value('SELECT COALESCE(MAX(id),0) FROM log');
    await page.locator('#oauthFacilityChoices button', { hasText: facilityName }).click();
    await page.locator('#loggedin_div').waitFor({ state: 'visible' });
    h.assert(!(await page.locator('#oauthFacilityForm').isVisible()), 'The facility choices stayed on screen after a choice');
    h.assert((await page.locator('#providerName').textContent()).includes(marker), 'Consent names another provider');
    h.assert(boundProvider(request.oauth_token) === '', 'Facility selection bound the request token before approval');
    // LogAction.addLog writes on its own thread: wait for the row rather than racing it.
    await expectValue(sql, `SELECT COUNT(*) FROM log WHERE id>${logStart} AND provider_no=${q(throwaway)}
      AND action='log in' AND content='login' AND contentId=${q('facilityId=' + facility)}`, '1',
    'The facility choice was not audited exactly once');
  });

  await s.step('the same consent form now completes and the access token belongs to the provider', async () => {
    const [approved] = await Promise.all([
      page.waitForResponse(r => r.request().method() === 'POST' && new URL(r.url()).pathname.endsWith('/ws/oauth/authorize')),
      page.locator('#scopeForm button[type="submit"]').click(),
    ]);
    h.assert(approved.status() === 200, `Consent after facility choice was refused (HTTP ${approved.status()})`);
    const verifier = fields(await approved.text()).oauth_verifier;
    h.assert(verifier, 'Consent returned no verifier');
    h.assert(boundProvider(request.oauth_token) === throwaway, 'Approval did not bind the consenting provider');
    const endpoint = app('/ws/oauth/token');
    const response = await signer.request.post(endpoint, { headers: { Authorization: sign('POST', endpoint, request, { oauth_verifier: verifier }) } });
    h.assert(response.status() === 200, 'OAuth access-token exchange failed');
    const token = fields(await response.text());
    h.assert(token.oauth_token, 'OAuth access-token contract is incomplete');
    h.assert(sql.value(`SELECT providerNo FROM ServiceAccessToken WHERE clientId=${client.id} AND tokenId=${q(token.oauth_token)}`) === throwaway,
      'The access token was issued to another provider');
    await page.close();
  });
}

if (require.main === module) runWorkflow('oauth-consent-facility', workflow, { openPatient: false });
module.exports = { workflow };
