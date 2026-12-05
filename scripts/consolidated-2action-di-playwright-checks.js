#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
/*
 * Browser smoke check covering the Struts 2Action / JSP tag surfaces whose
 * SpringUtils field shims moved to constructor injection in issue #3043:
 *
 *   1. Schedule landing + MsgNewMessageTag render (Login2Action, MsgNewMessageTag)
 *   2. Tickler List view (ViewTicklerMain2Action, DbTicklerMain2Action, TicklerList2Action)
 *   3. Messenger Inbox view (MsgDisplayMessages2Action)
 *   4. Master Record + E-Chart left/right encounter navbars (CaseManagementView2Action,
 *      EctDisplayAction + subclasses) and Prevention index popup (AbstractPreventionGate2Action)
 *
 * Uses the runWorkflow harness with an owned FAKE-PW synthetic patient and leaves
 * zero database residue on completion. Optional SCREENSHOT_DIR env saves screenshots
 * of each verified view for release verification evidence.
 */
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');

async function maybeScreenshot(page, filename) {
  const dir = process.env.SCREENSHOT_DIR;
  if (!dir) return;
  fs.mkdirSync(dir, { recursive: true });
  await page.waitForTimeout(300);
  await page.screenshot({ path: path.join(dir, filename), fullPage: false });
}

async function workflow(s) {
  const { config, context, recorder, schedule, patient } = s;

  await s.step('schedule and MsgNewMessageTag badge load without errors', async () => {
    await schedule.locator('#inboxLink').first().waitFor({ state: 'visible', timeout: 20000 });
    await h.assertNotErrorPage(schedule, 'provider schedule landing');
    await maybeScreenshot(schedule, '01-schedule-and-msg-tag.png');
  });

  await s.step('tickler main action renders for synthetic patient', async () => {
    const ticklerPage = await context.newPage();
    h.wireStrictPage(ticklerPage, 'consolidated-2action-di-tickler', recorder);
    await h.gotoApp(ticklerPage, config.baseUrl, `/tickler/ViewTicklerMain?demoview=${patient}&ticklerview=A`);
    await ticklerPage.locator('#ticklerResults').first().waitFor({ state: 'visible', timeout: 20000 });
    await h.assertNotErrorPage(ticklerPage, 'tickler main');
    await maybeScreenshot(ticklerPage, '02-tickler-main.png');
    await ticklerPage.close();
  });

  await s.step('messenger inbox display action loads cleanly', async () => {
    const msgPage = await context.newPage();
    h.wireStrictPage(msgPage, 'consolidated-2action-di-messenger', recorder);
    await h.gotoApp(msgPage, config.baseUrl, '/messenger/DisplayMessages?orderby=date');
    await msgPage.waitForLoadState('domcontentloaded');
    await h.assertNotErrorPage(msgPage, 'messenger display messages');
    await maybeScreenshot(msgPage, '03-messenger-inbox.png');
    await msgPage.close();
  });

  await s.step('echart and encounter display modules load for synthetic patient', async () => {
    const chart = await s.chart({ navbarTimeout: 25000 });
    const navCount = await chart.locator('#leftNavBar a, #rightNavBar a').count();
    h.assert(navCount > 0, 'E-Chart navigation bars rendered zero module links');
    await h.assertNotErrorPage(chart, 'echart encounter');
    await maybeScreenshot(chart, '04-echart-navbar.png');

    const prevPopup = await s.popup(chart, chart.locator('a[onclick*="ViewPreventionIndex"]').first(), 'prevention-index');
    await h.assertNotErrorPage(prevPopup, 'prevention index');
    await maybeScreenshot(prevPopup, '05-prevention-gate.png');
    if (!prevPopup.isClosed()) {
      await prevPopup.close();
    }
  });
}

if (require.main === module) {
  runWorkflow('consolidated-2action-di', workflow);
}

module.exports = { workflow };
