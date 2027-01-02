#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * A "%" typed into a search box does not sign the user out (issue #6991).
 *
 * User path: Inbox > Search (oscarMDS/ViewSearch) > a patient name holding "%" > Search.
 *
 * Tomcat 11 refuses to decode a request whose parameters hold a "%" that starts no escape. The
 * login filter used to take that failure for a broken session, end it and send the user to the
 * logout page, so typing "50%" into a search box lost the session and the unsaved work behind it.
 *
 * Asserted: a request with a bare "%" in a parameter is answered 400 and the session it came from
 * still opens the schedule (the session id is unchanged); the lab search page sends typed text that
 * holds "%", "&" and "+" encoded, the inbox it opens is answered 200, the inbox's own request for
 * its list carries the same text and is answered 200, and the user is still signed in afterwards.
 *
 * Fixtures: none; the check reads only. The search text is the run marker, which matches nobody.
 */
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');

const TIMEOUT = 20000;

async function workflow(s) {
  const { context, config, schedule, marker } = s;
  const sessionId = async () => (await context.cookies([config.baseUrl.href])).find(cookie => cookie.name === 'JSESSIONID')?.value;
  /** The schedule reloads as the schedule: an ended session would land on the login page. */
  async function stillSignedIn(label) {
    await schedule.reload({ waitUntil: 'load' });
    h.assert(await schedule.locator('#username, #password').count() === 0 && !/logout|login/i.test(h.pathOnly(schedule.url())),
      `${label}: the schedule reloaded onto the login page`);
  }

  await s.step('a parameter with a bare "%" is answered 400 and the session stays signed in', async () => {
    const before = await sessionId();
    h.assert(before, 'The signed-in browser has no session cookie');
    // context.request shares the browser's cookies; the lone "%" is sent as typed.
    const malformed = await context.request.get(h.appUrl(config.baseUrl, '/oscarMDS/ViewSearch') + '?lname=50%&providerNo=1',
      { maxRedirects: 0, timeout: TIMEOUT });
    h.assert(malformed.status() === 400, `A parameter with a bare "%" was answered HTTP ${malformed.status()}, expected 400`);
    h.assert(await sessionId() === before, 'The malformed request replaced or ended the session');
    await stillSignedIn('after the malformed request');
  });

  await s.step('the lab search sends typed "%" text encoded, the inbox opens and the user is still signed in', async () => {
    const typed = `${marker} 50% & 1+1`;
    const page = await context.newPage();
    try {
      await h.gotoApp(page, config.baseUrl, '/oscarMDS/ViewSearch?providerNo=' + encodeURIComponent(s.provider), 'load');
      await page.locator('#lname').fill(typed);
      const opened = page.waitForResponse(response => response.request().isNavigationRequest()
        && h.pathOnly(response.url()).endsWith('/web/inboxhub/Inboxhub'), { timeout: TIMEOUT });
      // The inbox then asks for its list in a POST request of its own, which repeats the search text.
      const listed = page.waitForResponse(response => !response.request().isNavigationRequest()
        && response.request().method() === 'POST'
        && h.pathOnly(response.url()).endsWith('/web/inboxhub/InboxhubList'), { timeout: TIMEOUT });
      await page.locator('#searchFrm input[type="submit"]').click();
      const response = await opened;
      const body = response.request().postData() || '';
      h.assert(body.includes(`lname=${encodeURIComponent(typed)}`) || body.includes(`lname=${encodeURIComponent(typed).replace(/%20/g, '+')}`),
        'The search did not send the typed name encoded');
      h.assert(new URLSearchParams(body).get('lname') === typed, 'The search text did not arrive as it was typed');
      h.assert(response.status() === 200, `The inbox search was answered HTTP ${response.status()}`);
      await page.waitForLoadState('load', { timeout: TIMEOUT });
      const list = await listed;
      h.assert(list.status() === 200, `The inbox list for the search was answered HTTP ${list.status()}`);
      const listBody = list.request().postData() || '';
      h.assert(new URLSearchParams(listBody).get('patientLastName') === typed,
        'The inbox list was not asked for the name that was typed');
      h.assert(await page.locator('#username, #password').count() === 0, 'The search landed on the login page');
      await h.assertNotErrorPage(page, 'the inbox search');
    } finally {
      await page.close();
    }
    await stillSignedIn('after the search');
  });
}

module.exports = { workflow };
if (require.main === module) runWorkflow('typed-percent-keeps-session', workflow, { openPatient: false });
