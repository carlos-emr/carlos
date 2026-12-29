#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * With onBillingSingleClick=yes, one click on a service code's checkbox in the Ontario bill form's
 * code grid adds that code to the bill exactly once (#7154 A14, moved out of billing-on-7154-claims
 * by #7425). The application reads the setting at startup, so this check runs only in the suite's
 * `--profile on-billing-single-click` run, which switches the disposable install and restores it.
 */
'use strict';
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const { openOntarioBillForm } = require('./lib/billing-on-bill-form');

const NAME = 'billing-on-single-click';
const PROFILE = 'on-billing-single-click';

function preflight(env = process.env, file = env.ON_BILLING_PROPERTIES || '/etc/carlos-emr/carlos.properties') {
  if (env.CARLOS_PROPERTY_PROFILE_ACTIVE !== PROFILE) {
    throw new h.SkipCheck(`Single-click Ontario billing needs onBillingSingleClick=yes; run through the suite with --profile ${PROFILE}`);
  }
  // The suite verified the profile handoff and restarted the application. Recheck the installed
  // setting before this child creates any fixture.
  require('./lib/property-profiles').handoffRecord(PROFILE, env, file);
}

async function workflow(s) {
  const { page } = await openOntarioBillForm(s, NAME);
  await s.step('one click on a service checkbox adds its code to the bill once', async () => {
    h.assert(await page.locator('form[name="titlesearch"]').getAttribute('data-single-click') === 'true',
      'The bill form is not in single-click mode');
    const box = page.locator('tr:visible').filter({ has: page.locator('[data-service-code]') })
      .locator('input[type="checkbox"][name^="xml_"]:visible').first();
    h.assert(await box.count() === 1, 'The visible service grid offered no service checkbox');
    const code = (await box.getAttribute('name')).replace(/^xml_/, '');
    await box.click();
    const posted = await page.locator('input[name^="serviceCode"]').evaluateAll(es => es.map(e => e.value));
    const added = posted.filter(value => value === code).length;
    h.assert(Boolean(code) && added === 1, `One click added service code ${code} ${added} times`);
  });
  await page.close();
}

if (require.main === module) runWorkflow(NAME, workflow, { preflightConfig: () => preflight() });
module.exports = { workflow, preflight };
