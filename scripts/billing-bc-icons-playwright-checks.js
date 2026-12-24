#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * billing-bc-icons — issue #6945 (MED1-D20-06): the BC bill form's search buttons were blank.
 *
 * WHY THIS CHECK EXISTS. The BC bill form's referral-doctor, fee-code and diagnostic-code search
 * buttons show only a magnifying glass, and the start and end time fields a clock. The page never
 * loaded the icon stylesheet, so each search button was an empty blue box: a billing clerk had to
 * guess which box searched what, and the referral buttons have no title to hover for. The page now
 * loads the stylesheet.
 *
 * User path: Schedule ▸ Search ▸ Master Record ▸ Create Invoice (billing?billRegion=BC, popup).
 *
 * Asserted, on the harness's owned FAKE patient:
 *   1. The form's ten icons (eight search buttons and two time fields) are drawn in the Font
 *      Awesome face, and each search button that is shown has a visible icon.
 *
 * Fixtures: none beyond the harness's patient; no bill is saved. BC installs only (the BC billing
 * tables must exist).
 *
 * Expected: PASS. Without the fix step 1 fails: the icons have no glyph.
 */
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const bc = require('./lib/bc-billing-fixture');
const { masterRecordLink } = require('./lib/master-record-link');
const { assertFontAwesomeIcons } = require('./lib/font-awesome-icons');

async function workflow(s) {
  await s.step('the bill form\'s search buttons and time fields show their icons', async () => {
    const link = masterRecordLink(s.master, '/billing?billRegion=', 'appointment_no=0&').first();
    h.assert(await link.count() === 1, 'The master record has no Create Invoice link');
    const form = await s.popup(s.master, link, 'bc-bill-icons');
    await form.waitForLoadState('domcontentloaded');
    await h.assertNotErrorPage(form, 'BC bill form');
    h.assert(await form.locator('form[action$="/billing/CA/BC/CreateBilling"]').count() === 1, 'The Create Invoice link did not open the BC bill form');
    await assertFontAwesomeIcons(form, form.locator('.fa-solid'), 'BC bill form', 10);
    const searches = form.locator('button:has(.fa-magnifying-glass):visible');
    h.assert(await searches.count() > 0, 'The BC bill form shows no search button');
    for (let i = 0; i < await searches.count(); i++) {
      const icon = searches.nth(i).locator('.fa-magnifying-glass');
      h.assert((await icon.boundingBox())?.width > 0, `Search button ${i + 1} shows no icon`);
    }
    await form.close();
  });
}

async function preflight({ sql }) {
  bc.requireBcBillingSchema(sql);
}

if (require.main === module) runWorkflow('billing-bc-icons', workflow, { openPatient: true, preflight });
module.exports = { workflow };
