#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * End-to-end Playwright security verification for issue #6862 (REST auth/CSRF, XML error
 * redaction, canonical context-path handling, and appointment self-post route enforcement):
 *
 *   1. Early /ws/rs authentication (#6589): anonymous POSTs with malformed JSON/XML or
 *      unsupported Content-Type, OPTIONS, and nonexistent routes return uniform HTTP 401
 *      before unmarshalling or route dispatch.
 *   2. Session REST CSRF protection (#6567): authenticated cross-site / same-site-subdomain
 *      JSON writes and unverified form-encoded POSTs (/ws/rs/jobs/saveJob,
 *      /ws/rs/persona/setDefaultProgramInDomain, /ws/rs/tickler/add) return HTTP 403, while
 *      legitimate same-origin AJAX reads/UI screens work normally.
 *   3. XML/JAXB error redaction (#6801): malformed XML POSTs to /ws/rs return HTTP 400 with
 *      a structured safe JSON error body containing no JAXBException/StAX/schema leaks.
 *   4. Canonical context-path destinations (#6776): unauthenticated page redirects land on
 *      the canonical same-origin /logoutPage path and non-canonical path parameters are refused.
 *   5. Appointment self-post ;jsessionid= enforcement (#6655): GET requests carrying a trailing
 *      ;jsessionid= suffix to /appointment/appointmentaddrecordprint are rejected with HTTP 405.
 *
 * Read-only check: creates no database fixtures and mutates no clinic-wide state.
 * Environment: BASE_URL, CHROME_PATH, TEST_USER, TEST_PASSWORD, TEST_PIN, MYSQL_PASSWORD,
 *              WS_HARDENING_SCREENSHOT_DIR (optional directory for evidence PNGs).
 */
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const { request: pwRequest } = require('playwright');
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');

const NAME = 'ws-rest-auth-csrf-path-hardening';

// nginx's own 400 page, which ModSecurity's request-body rules answer with; never Tomcat's.
function isFrontDoorBodyRefusal(status, body) {
  return status === 400 && /<title>400 Bad Request<\/title>/.test(body || '') && /<center>nginx<\/center>/i.test(body || '');
}

async function workflow(s) {
  const { config, context } = s;
  const appUrl = (route) => h.appUrl(config.baseUrl, route);
  const screenshotDir = process.env.WS_HARDENING_SCREENSHOT_DIR || '';
  if (screenshotDir) {
    fs.mkdirSync(screenshotDir, { recursive: true });
  }

  const anon = await pwRequest.newContext({ ignoreHTTPSErrors: config.ignoreHTTPSErrors });
  s.cleanup(async () => {
    await anon.dispose();
  });

  await s.step('anonymous /ws/rs probes fail uniformly with 401 before unmarshalling (#6589)', async () => {
    const probes = [
      ['malformed JSON POST', 'POST', '/ws/rs/demographics', { headers: { 'Content-Type': 'application/json' }, data: '{not-valid-json' }],
      ['malformed XML POST', 'POST', '/ws/rs/demographics', { headers: { 'Content-Type': 'application/xml' }, data: '<broken><unclosed>' }],
      ['unsupported content-type POST', 'POST', '/ws/rs/demographics', { headers: { 'Content-Type': 'text/plain' }, data: 'plain-body' }],
      ['OPTIONS probe', 'OPTIONS', '/ws/rs/status/checkIfAuthed', {}],
      ['nonexistent route GET', 'GET', '/ws/rs/__nonexistent_6862_probe', {}],
    ];
    for (const [label, method, route, opts] of probes) {
      const response = await anon.fetch(appUrl(route), {
        method, maxRedirects: 0, failOnStatusCode: false, timeout: 30000, ...opts,
      });
      const status = response.status();
      const body = await response.text();
      await response.dispose();
      // Behind nginx/ModSecurity, text/plain or broken bodies may be blocked at front door with 403,
      // and an unparseable XML body is refused 400 by rule 200002 (REQBODY_ERROR, #6678/#6891)
      // before it reaches Tomcat; anything reaching Tomcat must answer uniform 401 without parser
      // diagnostics.
      const acceptable = status === 401
        || (config.expectFrontDoor && (h.isWafPage(status, body) || (opts.data !== undefined && isFrontDoorBodyRefusal(status, body))));
      h.assert(acceptable, `${label}: expected HTTP 401, got HTTP ${status}`);
      h.assert(!/JAXBException|Wstx|com\.fasterxml\.aalto\.|JAXP0001|XMLStreamException|JsonParseException|Expected elements/i.test(body),
        `${label}: response leaked parser diagnostics`);
    }
  });

  await s.step('session /ws/rs CSRF filter blocks cross-origin and unverified form POSTs (#6567)', async () => {
    // Cross-origin / sibling-subdomain JSON write
    const crossSite = await context.request.fetch(appUrl('/ws/rs/tickler/add'), {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
        Origin: 'https://sibling.clinic.invalid',
        'Sec-Fetch-Site': 'same-site',
      },
      data: JSON.stringify({ demographicNo: 1, message: 'csrf-probe' }),
      maxRedirects: 0,
      failOnStatusCode: false,
    });
    const crossSiteStatus = crossSite.status();
    const crossSiteBody = await crossSite.text();
    await crossSite.dispose();
    h.assert(crossSiteStatus === 403, `cross-site JSON POST expected 403, got ${crossSiteStatus}`);
    h.assert(crossSiteBody.includes('CSRF_FORBIDDEN') || (config.expectFrontDoor && h.isWafPage(crossSiteStatus, crossSiteBody)),
      `cross-site JSON POST unexpected body: ${crossSiteBody.slice(0, 200)}`);

    // Unverified form-encoded POSTs (no X-Requested-With, no CSRF-TOKEN)
    for (const [route, formBody] of [
      ['/ws/rs/jobs/saveJob', 'name=csrf_probe&jobTypeId=1'],
      ['/ws/rs/persona/setDefaultProgramInDomain', 'programId=1'],
    ]) {
      const resp = await context.request.fetch(appUrl(route), {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded', Accept: 'application/json' },
        data: formBody,
        maxRedirects: 0,
        failOnStatusCode: false,
      });
      const status = resp.status();
      await resp.dispose();
      h.assert(status === 403, `headerless form POST to ${route} expected 403, got ${status}`);
    }

    // Control: authenticated GET still succeeds
    const authed = await context.request.get(appUrl('/ws/rs/status/checkIfAuthed'), {
      headers: { Accept: 'application/json' },
      maxRedirects: 0,
    });
    h.assert(authed.status() === 200, `status/checkIfAuthed control expected 200, got ${authed.status()}`);
    await authed.dispose();
  });

  await s.step('malformed XML on authenticated /ws/rs returns safe 400 without JAXB/StAX leaks (#6801)', async () => {
    const origin = new URL(config.baseUrl.toString()).origin;
    for (const [label, xml] of [
      ['unexpected root element', '<unknownRoot6862><x>1</x></unknownRoot6862>'],
      ['broken XML syntax', '<demographic><unclosed>'],
    ]) {
      const resp = await context.request.fetch(appUrl('/ws/rs/rx/favorites'), {
        method: 'POST',
        headers: {
          'Content-Type': 'application/xml',
          Accept: 'application/json',
          Origin: origin,
          'Sec-Fetch-Site': 'same-origin',
        },
        data: xml,
        maxRedirects: 0,
        failOnStatusCode: false,
      });
      const status = resp.status();
      const body = await resp.text();
      await resp.dispose();
      const acceptable = status === 400 || (config.expectFrontDoor && h.isWafPage(status, body));
      h.assert(acceptable, `${label}: expected HTTP 400, got HTTP ${status}`);
      for (const forbidden of [
        'JAXBException', 'jakarta.xml.bind.', 'javax.xml.stream.', 'com.ctc.wstx.', 'com.fasterxml.aalto.',
        'ParseError at [row,col]', 'JAXP0001', 'Expected elements', 'Wstx',
      ]) {
        h.assert(!body.includes(forbidden), `${label}: response leaked forbidden marker ${forbidden}`);
      }
    }
  });

  await s.step('unauthenticated page redirect uses canonical context path and non-canonical path param is refused (#6776)', async () => {
    const unauth = await anon.get(appUrl('/provider/providercontrol'), { maxRedirects: 0, failOnStatusCode: false });
    const location = unauth.headers().location || '';
    const status = unauth.status();
    await unauth.dispose();
    h.assert(status === 302 || status === 303, `unauthenticated page expected redirect, got HTTP ${status}`);
    h.assert(location && !location.startsWith('//'), `redirect Location must be present and not scheme-relative: ${location}`);
    const expectedLogout = new URL(appUrl('/logoutPage'));
    const resolvedLocation = new URL(location, appUrl('/provider/providercontrol'));
    h.assert(resolvedLocation.origin === expectedLogout.origin && resolvedLocation.pathname === expectedLogout.pathname,
      `expected canonical same-origin logoutPage redirect (${expectedLogout.origin}${expectedLogout.pathname}), got ${location}`);

    const badParam = await anon.get(appUrl('/index;evil=1'), { maxRedirects: 0, failOnStatusCode: false });
    const badStatus = badParam.status();
    await badParam.dispose();
    h.assert(badStatus === 400 || badStatus === 403 || badStatus === 404,
      `non-canonical path parameter expected 400/403/404, got ${badStatus}`);
  });

  await s.step('GET appointmentaddrecordprint with ;jsessionid= is refused with 405 (#6655)', async () => {
    const resp = await context.request.get(appUrl('/appointment/appointmentaddrecordprint;jsessionid=0123456789ABCDEF'), {
      maxRedirects: 0,
      failOnStatusCode: false,
    });
    const status = resp.status();
    await resp.dispose();
    h.assert(status === 405, `GET appointmentaddrecordprint;jsessionid= expected HTTP 405, got ${status}`);
  });

  await s.step('normal clinical schedule settings and admin jobs UI continue working', async () => {
    const page = await context.newPage();
    try {
      const schedResp = await page.goto(appUrl('/schedule/TemplateSetting'), { waitUntil: 'networkidle' }); // nosemgrep: javascript.playwright.security.audit.playwright-goto-injection.playwright-goto-injection -- appUrl rejects non-root-relative paths and validateBaseUrl restricts hosts to loopback unless explicitly opted out of
      h.assert(schedResp && schedResp.status() === 200, `Schedule TemplateSetting expected 200, got ${schedResp && schedResp.status()}`);
      if (screenshotDir) {
        await page.screenshot({ path: path.join(screenshotDir, '01-schedule-template-setting.png'), fullPage: true });
      }
      const jobsResp = await page.goto(appUrl('/admin/ViewJobs'), { waitUntil: 'networkidle' }); // nosemgrep: javascript.playwright.security.audit.playwright-goto-injection.playwright-goto-injection -- appUrl rejects non-root-relative paths and validateBaseUrl restricts hosts to loopback unless explicitly opted out of
      h.assert(jobsResp && jobsResp.status() === 200, `Admin ViewJobs expected 200, got ${jobsResp && jobsResp.status()}`);
      if (screenshotDir) {
        await page.screenshot({ path: path.join(screenshotDir, '02-admin-jobs-rest-ui.png'), fullPage: true });
      }
    } finally {
      await page.close();
    }
  });
}

if (require.main === module) runWorkflow(NAME, workflow, { openPatient: false, openMaster: false });
module.exports = { workflow };
