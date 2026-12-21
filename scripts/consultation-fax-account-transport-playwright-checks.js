#!/usr/bin/env node
/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
'use strict';
// A disposable installation with no active sender. The retired account has no
// credentials or endpoint. Only synthetic status rows are seeded, with no documents.
const h = require('./lib/playwright-harness');
const { gotoApp } = require('./eform-local-playwright-utils');
const { ownedJobs, ownedSenders } = require('./lib/consultation-fax-fixture');
const { runWorkflow } = require('./lib/workflow-session');

const STEP = {
  blocked: 'Configure Fax identifies the disabled account, its queue and unconfirmed delivery',
  inbox: 'an incomplete local inbox scan shows a warning and only a complete empty scan clears it',
  retained: 'a completed scheduler cycle leaves the retired account and its jobs intact',
};

async function workflow(s) {
  const { sql, patient } = s;
  if (sql.value('SELECT COUNT(*) FROM fax_config WHERE active=1') !== '0') {
    throw new h.SkipCheck('The migration check requires an installation with no active fax accounts');
  }
  const sender = ownedSenders(s, { labels: [['Retired', 1]], retired: true }).Retired;
  const jobs = ownedJobs(s, [patient]);
  sql.execute('UPDATE fax_config SET download=1 WHERE id=? AND accountName=?', [Number(sender.id), sender.name]);
  for (const [status, remote, direction] of [['WAITING', null, 'OUT'], ['SENT', 7100012, 'OUT'],
    ['ERROR', null, 'OUT'], ['ERROR', null, null]]) {
    sql.execute('INSERT INTO faxes (faxline, user, status, jobId, direction, demographicNo, stamp) VALUES (?, ?, ?, ?, ?, ?, NOW())',
      [sender.number, sender.faxUser, status, remote, direction, Number(patient)]);
  }
  const original = jobs.rows();
  h.assert(original.length === 4, 'Could not seed the migration queue');
  const page = await s.context.newPage();
  const schedulerStatus = () => page.waitForResponse(response => response.request().method() === 'POST'
    && new URL(response.url()).pathname.endsWith('/admin/ManageFax')
    && /(^|&)method=getFaxSchedularStatus(&|$)/.test(response.request().postData() || ''), { timeout: 30000 });
  let initial;
  try {
    await s.step(STEP.blocked, async () => {
      const [answer] = await Promise.all([schedulerStatus(), gotoApp(page, s.config.baseUrl, '/admin/ViewConfigureFax')]);
      initial = await answer.json();
      h.assert(typeof initial.isRunning === 'boolean', 'Configure Fax did not report the scheduler state');
      const row = page.locator(`#faxMigration tr[data-account-id="${sender.id}"]`);
      await row.waitFor({ state: 'visible' });
      const counts = await row.locator('td').allTextContents();
      h.assert(counts.join(',') === '1,1,1,1,0', 'Incorrect blocked queue, unresolved delivery, outbound error, legacy error or local inbox counts');
      h.assert(await page.locator('#middlewareFields, #faxUrl, #faxServiceUser, #faxServicePasswd, select[name="providerType"]').count() === 0,
        'A retired relay control was rendered');
      h.assert(await page.locator('input[name="id"]').inputValue() !== String(sender.id),
        'The editor would overwrite a retired account');
      await page.locator('#pendingFaxesSection').waitFor({ state: 'visible' });
      await page.evaluate(() => window.showPendingIncomingFaxes({
        success: false, faxes: [{fileName: 'pending.pdf', configId: '31'}],
      }));
      h.assert(await page.locator('#pendingFaxesUnavailable').isVisible()
        && await page.locator('#pendingFaxesTableBody').getByText('pending.pdf').isVisible()
        && await page.locator('#pendingFaxBadge, #pendingFaxesNone').filter({ visible: true }).count() === 0,
        'An incomplete scan must warn, retain readable files and hide the total and empty state');
      await page.evaluate(() => window.originalAjaxSuccess({success: true}));
      h.assert(await page.locator('#faxMigration.alert-warning:not(.alert-success)').count() === 1,
        'Saving an unrelated account restyled the migration warning as success');
    });
    await s.step(STEP.inbox, async () => {
      // Exercise the actual panel after the initial request finishes. Do not disturb on-disk faxes.
      await page.locator('#pendingFaxesSection').waitFor({ state: 'visible' });
      const endpoint = '**/admin/ManageFax*';
      let reply = { success: false };
      const pendingScan = route => {
        const form = new URLSearchParams(route.request().postData() || '');
        if (form.get('method') !== 'getPendingIncomingFaxes') return route.fallback();
        return route.fulfill({ json: reply });
      };
      await page.route(endpoint, pendingScan);
      try {
        const warning = page.locator('#pendingFaxesUnavailable');
        const empty = page.locator('#pendingFaxesNone');
        await page.evaluate(() => window.getPendingIncomingFaxes());
        await page.locator('#pendingFaxesTable').waitFor({ state: 'hidden' });
        await warning.waitFor({ state: 'visible' });
        h.assert((await warning.innerText()).includes('Could not check all local fax folders')
          && !await empty.isVisible() && !await page.locator('#pendingFaxBadge').isVisible(),
        'A failed inbox scan displayed a stale or successful count');
        reply = { success: true, count: 0, faxes: [] };
        await page.evaluate(() => window.getPendingIncomingFaxes());
        await empty.waitFor({ state: 'visible' });
        h.assert(!await warning.isVisible() && (await empty.innerText()).includes('No local faxes are awaiting import'),
          'The empty inbox state did not recover after a complete scan');
      } finally {
        await page.unroute(endpoint, pendingScan);
      }
    });
    await s.step(STEP.retained, async () => {
      if (!initial.isRunning) await page.locator('#restartFaxSchedulerBtn:enabled').click();
      // The endpoint timestamps completion. A cycle running before insertion could
      // produce the first advance, so require the following cycle as well.
      const deadline = Date.now() + 180000;
      let completed = 0;
      let last = initial.lastSuccessfulRunEpochMs;
      while (Date.now() < deadline) {
        await page.waitForTimeout(2000);
        const [answer] = await Promise.all([schedulerStatus(), page.evaluate(() => window.getFaxSchedularStatus())]);
        const status = await answer.json();
        if (status.lastSuccessfulRunEpochMs > last) {
          last = status.lastSuccessfulRunEpochMs;
          if (++completed === 2) break;
        }
      }
      h.assert(completed === 2, 'No full scheduler cycle after fixture insertion was observed');
      h.assert(JSON.stringify(jobs.rows()) === JSON.stringify(original), 'A retired fax was changed during polling');
      h.assert(sql.value("SELECT COUNT(*) FROM fax_config WHERE id=? AND providerType='MIDDLEWARE' AND active=1 AND download=1",
        [Number(sender.id)]) === '1', 'The retired account was silently converted or removed');
    });
  } finally {
    await page.close();
  }
}

if (require.main === module) runWorkflow('consultation-fax-account-transport', workflow);
module.exports = { workflow, STEP };
