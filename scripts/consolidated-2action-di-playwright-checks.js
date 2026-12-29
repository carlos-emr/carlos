#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Browser smoke check covering the page controller and JSP tag surfaces whose
 * SpringUtils field shims moved to constructor injection in issue #3043:
 *
 *   1. Schedule landing + MsgNewMessageTag render (Login2Action, MsgNewMessageTag)
 *   2. Tickler List view (ViewTicklerMainController, DbTicklerMainController, TicklerListController)
 *   3. Messenger Inbox view (MsgDisplayMessagesController)
 *   4. Master Record + E-Chart left/right encounter navbars (CaseManagementViewController,
 *      EctDisplayController + subclasses) and Prevention index popup (AbstractPreventionGateController)
 *
 * Uses the runWorkflow harness with an owned FAKE-PW synthetic patient and leaves
 * zero database residue on completion. Optional SCREENSHOT_DIR env saves screenshots
 * of each verified view for release verification evidence.
 */
'use strict';

const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');

async function maybeScreenshot(page, stem) {
  const dir = process.env.SCREENSHOT_DIR;
  if (!dir) return;
  const outputPath = h.buildArtifactPath(dir, stem);
  await page.waitForTimeout(300);
  await page.screenshot({ path: outputPath, fullPage: false });
}

async function workflow(s) {
  const { config, context, recorder, schedule, patient } = s;

  await s.step('schedule and MsgNewMessageTag badge load without errors', async () => {
    await schedule.locator('#oscar_new_msg > span').first().waitFor({ state: 'visible', timeout: 20000 });
    await h.assertNotErrorPage(schedule, 'provider schedule landing');
    await maybeScreenshot(schedule, '01-schedule-and-msg-tag');
  });

  await s.step('tickler main action renders for synthetic patient', async () => {
    const ticklerPage = await context.newPage();
    h.wireStrictPage(ticklerPage, 'consolidated-2action-di-tickler', recorder);
    const [result] = await Promise.all([
      ticklerPage.waitForResponse((response) => {
        const url = new URL(response.url());
        return response.request().method() === 'GET'
          && url.pathname.endsWith('/tickler/ListTicklers')
          && url.searchParams.get('demographicNo') === String(patient);
      }, { timeout: 20000 }),
      h.gotoApp(ticklerPage, config.baseUrl, `/tickler/ViewTicklerMain?demoview=${patient}&ticklerview=A`),
    ]);
    await ticklerPage.locator('#ticklerResults').first().waitFor({ state: 'visible', timeout: 20000 });
    await h.assertNotErrorPage(ticklerPage, 'tickler main');
    h.assert(result.ok(), `Tickler list request failed with HTTP ${result.status()}`);
    const payload = await result.json();
    h.assert(Array.isArray(payload?.data) && !Object.hasOwn(payload, 'error'), 'Tickler list returned an invalid DataTables payload');
    await maybeScreenshot(ticklerPage, '02-tickler-main');
    await ticklerPage.close();
  });

  await s.step('messenger inbox display action loads cleanly', async () => {
    const msgPage = await context.newPage();
    h.wireStrictPage(msgPage, 'consolidated-2action-di-messenger', recorder);
    await h.gotoApp(msgPage, config.baseUrl, '/messenger/DisplayMessages?orderby=date');
    await msgPage.locator('form#msgList').waitFor({ state: 'visible', timeout: 20000 });
    await h.assertNotErrorPage(msgPage, 'messenger display messages');
    await maybeScreenshot(msgPage, '03-messenger-inbox');
    await msgPage.close();
  });

  await s.step('echart and encounter display modules load for synthetic patient', async () => {
    const chart = await s.chart({ navbarTimeout: 25000 });
    const navCount = await chart.locator('#leftNavBar a, #rightNavBar a').count();
    h.assert(navCount > 0, 'E-Chart navigation bars rendered zero module links');
    await h.assertNotErrorPage(chart, 'echart encounter');
    await maybeScreenshot(chart, '04-echart-navbar');

    const prevPopup = await s.popup(chart, chart.locator('a[onclick*="ViewPreventionIndex"]').first(), 'prevention-index');
    await h.assertNotErrorPage(prevPopup, 'prevention index');
    const demographicNo = prevPopup.locator('#demographicNo');
    await demographicNo.waitFor({ state: 'attached', timeout: 20000 });
    h.assert(await demographicNo.inputValue() === String(patient), 'Prevention index loaded a different patient');
    await maybeScreenshot(prevPopup, '05-prevention-gate');
    if (!prevPopup.isClosed()) {
      await prevPopup.close();
    }
  });
}

if (require.main === module) {
  runWorkflow('consolidated-2action-di', workflow);
}

module.exports = { workflow };
