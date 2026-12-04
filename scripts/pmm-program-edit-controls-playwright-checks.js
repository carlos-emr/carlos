#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
'use strict';
/*
 * PMmodule Program Manager edit form controls & missing-program restriction refusal (#6298).
 *
 * Verifies against the live server:
 * 1. Opening an existing program in `/PMmodule/ProgramManager?method=edit` renders real HTML controls
 *    (no raw `<html:text>` / `<html:hidden>` tags) across Staff, Teams, Access, Client Status,
 *    and Service Restrictions tabs.
 * 2. Staff tab populates `availableProviders` cleanly from request scope.
 * 3. Posting `save_restriction_settings` targeting a missing/deleted program ID returns HTTP 200
 *    cleanly to the program list without 500/NPE or database mutation.
 */
const h = require('./lib/playwright-harness');
const { authzReadFixture } = require('./lib/authz-read-fixture');
const { signIn, urlFor } = require('./lib/authz-read-probe');
const { sessionToken } = require('./lib/mutation-replay');
const { runWorkflow } = require('./lib/workflow-session');

async function workflow(s) {
  const { sql, marker, provider } = s;
  const programId = sql.value("SELECT id FROM program WHERE programStatus='active' ORDER BY id LIMIT 1");
  h.assert(/^[1-9]\d*$/.test(programId), 'No active PMmodule program found in database');

  const fixture = authzReadFixture({ sql, marker, provider, testUser: s.config.testUser });
  s.cleanup(() => fixture.cleanup());

  const pmmRole = fixture.addRole({ _pmm_management: 'w', _appointment: 'r' });
  const noPmmRole = fixture.addRole({ _appointment: 'r' });
  const pmmAdmin = fixture.addLogin(pmmRole);
  const nonAdmin = fixture.addLogin(noPmmRole);
  fixture.joinTestLoginPrograms(pmmAdmin, { copyDefaults: true });

  let pmmSession;
  let freshStaffSession;
  let nonAdminSession;

  try {
    await s.step('user without _pmm_management write privilege is refused 403 on Program Manager edit', async () => {
      nonAdminSession = await signIn(s, nonAdmin);
      const resp = await nonAdminSession.context.request.get(
        urlFor(s.config, `/PMmodule/ProgramManager?method=edit&id=${programId}&view.tab=Staff`),
        { maxRedirects: 0 },
      );
      try {
        h.assert(resp.status() === 403 && Object.hasOwn(resp.headers(), h.APPLICATION_HEADER),
          `Expected HTTP 403 without _pmm_management, got HTTP ${resp.status()}`);
      } finally {
        await resp.dispose();
      }
    });

    pmmSession = await signIn(s, pmmAdmin);
    const page = await pmmSession.context.newPage();
    h.wireStrictPage(page, 'pmm-program-edit-controls', s.recorder);

    try {
      await s.step('Program Manager edit tabs render real HTML controls without unrendered Struts tags', async () => {
        const tabChecks = [
          { tab: 'Staff', requiredSelector: 'select[name="provider.providerNo"], select[name="provider.roleId"]' },
          { tab: 'Teams', requiredSelector: 'input#program-team-name[name="team.name"]' },
          { tab: 'Access', requiredSelector: 'select[name="access.accessTypeId"], input[name="access.id"]' },
          { tab: 'Client Status', requiredSelector: 'input[name="client_status.name"]' },
          { tab: 'Service Restrictions', requiredSelector: 'input#maximum-restriction-days[name="program.maximumServiceRestrictionDays"]' },
        ];

        for (const { tab, requiredSelector } of tabChecks) {
          const target = urlFor(s.config,
            `/PMmodule/ProgramManager?method=edit&id=${programId}&view.tab=${encodeURIComponent(tab)}`);
          const resp = await page.goto(target, { waitUntil: 'domcontentloaded' });
          h.assert(resp.status() === 200, `Program Manager tab "${tab}" returned HTTP ${resp.status()}`);
          await h.assertNotErrorPage(page, `Program Manager tab ${tab}`);
          const html = await page.content();
          h.assert(!/<html:[a-z][\w-]*\b/i.test(html),
            `Program Manager tab "${tab}" leaked raw legacy <html:*> Struts tag markup`);
          h.assert(await page.locator(requiredSelector).count() >= 1,
            `Program Manager tab "${tab}" is missing expected control (${requiredSelector})`);
        }
      });

      await s.step('Staff tab populates active providers without relying on session state', async () => {
        // Use a brand-new authenticated session that has never opened any Program Manager tab.
        freshStaffSession = await signIn(s, pmmAdmin);
        const freshPage = await freshStaffSession.context.newPage();
        h.wireStrictPage(freshPage, 'pmm-program-edit-controls-fresh-staff', s.recorder);
        try {
          const target = urlFor(s.config, `/PMmodule/ProgramManager?method=edit&id=${programId}&view.tab=Staff`);
          const resp = await freshPage.goto(target, { waitUntil: 'domcontentloaded' });
          h.assert(resp.status() === 200, `Fresh-session Staff tab returned HTTP ${resp.status()}`);
          await h.assertNotErrorPage(freshPage, 'fresh-session Staff tab');
          const nonEmptyOptions = await freshPage
            .locator('select[name="provider.providerNo"] option:not([value=""])')
            .count();
          h.assert(nonEmptyOptions >= 1,
            `Fresh-session Staff tab availableProviders select rendered ${nonEmptyOptions} non-empty provider options`);
        } finally {
          await freshPage.close();
        }
      });

      await s.step('saving service restriction settings for a missing program returns cleanly to the program list', async () => {
        const missingId = sql.value('SELECT COALESCE(MAX(id), 0) + 10000 FROM program');
        h.assert(/^[1-9]\d*$/.test(missingId), `Failed to derive missing program ID sentinel: "${missingId}"`);
        h.assert(sql.value('SELECT COUNT(*) FROM program WHERE id=?', [Number(missingId)]) === '0',
          `Test sentinel program ID ${missingId} unexpectedly exists`);
        const snapshotPrograms = () => sql.rows(
          'SELECT id,maximumServiceRestrictionDays,defaultServiceRestrictionDays FROM program ORDER BY id',
        );
        const beforeSnapshot = snapshotPrograms();
        const token = await sessionToken(page, s.config.baseUrl);
        const data = new URLSearchParams({
          method: 'save_restriction_settings',
          id: missingId,
          'program.id': missingId,
          'program.maximumServiceRestrictionDays': '30',
          'program.defaultServiceRestrictionDays': '7',
          'view.tab': 'Service Restrictions',
        });
        const resp = await pmmSession.context.request.post(urlFor(s.config, '/PMmodule/ProgramManager'), {
          headers: {
            'Content-Type': 'application/x-www-form-urlencoded',
            Origin: s.config.baseUrl.origin,
            Referer: page.url(),
            'X-Requested-With': 'XMLHttpRequest',
            'CSRF-TOKEN': token,
          },
          data: data.toString(),
          maxRedirects: 0,
        });
        try {
          h.assert(resp.status() === 200,
            `save_restriction_settings on missing program returned HTTP ${resp.status()} instead of 200`);
          const html = await resp.text();
          h.assert(!/CARLOS has encountered an unexpected error|NullPointerException/i.test(html),
            'Missing-program restriction save rendered an error page instead of program list');
          h.assert(/name="method"\s+value="list"/.test(html)
              && /name="searchStatus"/.test(html)
              && /name="searchType"/.test(html)
              && /name="searchFacilityId"/.test(html)
              && /id="program"/.test(html),
            'Missing-program restriction save did not render the Program Manager list view');
          h.assert(!/id="maximum-restriction-days"/.test(html),
            'Missing-program restriction save unexpectedly redisplayed the Service Restrictions edit form');
        } finally {
          await resp.dispose();
        }
        h.assert(JSON.stringify(snapshotPrograms()) === JSON.stringify(beforeSnapshot),
          'Missing-program save_restriction_settings mutated the program table');
      });
    } finally {
      await page.close();
    }
  } finally {
    if (freshStaffSession) await freshStaffSession.context.close();
    if (pmmSession) await pmmSession.context.close();
    if (nonAdminSession) await nonAdminSession.context.close();
  }
}

if (require.main === module) {
  runWorkflow('pmm-program-edit-controls', workflow, { openPatient: false, openMaster: false });
}
module.exports = { workflow };
