#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * Local-only browser regression check for Rich Text Letter attachment type coverage.
 *
 * The letter is saved for demographic 1 on purpose: the check reads that patient's documents, labs, forms and HRM reports in the
 * Attach popup for their field names, which an owned patient does not have. The saved instance and its rows are removed by their
 * number afterwards (lib/eform-instance-residue.js), where the application's own Delete only marks them removed. MYSQL_* reaches
 * the database.
 */


const legacyHarness=require('./lib/legacy-check');
const { chromium } = require('playwright');
const { createSqlRunner, readConfig, shouldIgnoreHttpsErrors } = require('./lib/playwright-harness');
const { markEformInstances, removeEformInstancesSince } = require('./lib/eform-instance-residue');
const {
  assert,
  buildFailureDetails,
  createRecorder,
  findLibraryEform,
  getLaunchOptions,
  login,
  openAddEform,
  openAttachPopup,
  openManager,
  saveCurrentEform,
  screenshot,
  validateBaseUrl,
  waitForPopupReady,
} = require('./eform-local-playwright-utils');

const config = {
  baseUrl: validateBaseUrl(process.env.BASE_URL || 'http://127.0.0.1:8080/carlos'),
  chromePath: process.env.CHROME_PATH || '',
  testUser: process.env.TEST_USER || 'carlosdoc',
  testPassword: process.env.TEST_PASSWORD || 'carlos2026',
  testPin: process.env.TEST_PIN || '2026',
  demographicNo: process.env.RTL_DEMOGRAPHIC_NO || '1',
  screenshotDir: process.env.RTL_SCREENSHOT_DIR || '/tmp',
  formName: process.env.RTL_FORM_NAME || 'Rich Text Letter',
};

legacyHarness.runLegacyCheck('eform-rtl-attachment-types',async({cancellation})=>{
  const recorder = createRecorder();
  const sql = createSqlRunner(readConfig().mysql);
  // Before the first save: the instances saved after this are the run's, and only they are removed.
  const instanceMark = markEformInstances(sql);
  let browser;
  try {
    browser = await chromium.launch({...(getLaunchOptions(config.chromePath)),...legacyHarness.NO_PLAYWRIGHT_SIGNAL_HANDLING});
    cancellation?.throwIfCancelled();
    const context = await browser.newContext({ ignoreHTTPSErrors: shouldIgnoreHttpsErrors(), viewport: { width: 1440, height: 1100 } });
    cancellation?.throwIfCancelled();
    const landingPage = await login(context, config, recorder);
    cancellation?.throwIfCancelled();
    await landingPage.close();
    cancellation?.throwIfCancelled();

    const managerPage = await openManager(context, config, recorder, 'rtl-manager');
    cancellation?.throwIfCancelled();
    const { fid } = await findLibraryEform(managerPage, config.formName);
    cancellation?.throwIfCancelled();
    await managerPage.close();
    cancellation?.throwIfCancelled();

    const addPage = await openAddEform(context, config, recorder, fid, config.demographicNo, 'rtl-types-add');
    cancellation?.throwIfCancelled();
    await saveCurrentEform(addPage, `RTL types ${Date.now()}`);
    cancellation?.throwIfCancelled();

    const popup = await openAttachPopup(addPage, context);
    cancellation?.throwIfCancelled();
    await waitForPopupReady(popup, recorder, 'rtl-types-popup');
    cancellation?.throwIfCancelled();

    const popupState = await popup.evaluate(() => { // nosemgrep: javascript.playwright.security.audit.playwright-evaluate-injection.playwright-evaluate-injection -- fixed helper code executed without interpolating user-controlled input
      const normalizedText = document.body.innerText.replace(/\s+/g, ' ').trim();
      const sections = Array.from(document.querySelectorAll('.section')).map((section) => {
        const heading = (section.querySelector('h4')?.innerText || '').replace(/\s+/g, ' ').trim();
        const itemCount = section.querySelectorAll('input[type="checkbox"]').length;
        const sectionText = (section.innerText || '').replace(/\s+/g, ' ').trim();
        return { heading, itemCount, sectionText };
      });
      const headingMatches = {
        documents: /Documents/i.test(normalizedText),
        labs: /Labs/i.test(normalizedText),
        hrm: /HRM/i.test(normalizedText),
        eforms: /eForms?|EForms?/i.test(normalizedText),
        forms: sections.some((section) => /^Forms Current Only$/i.test(section.heading)),
      };
      return {
        headingMatches,
        sections,
        checkboxNames: Array.from(document.querySelectorAll('input[type="checkbox"]')).map((input) => input.name),
        bodyText: normalizedText,
      };
    });
    cancellation?.throwIfCancelled();

    assert(popupState.headingMatches.documents, 'RTL attachment popup did not expose a Documents section');
    assert(popupState.headingMatches.labs, 'RTL attachment popup did not expose a Labs section');
    assert(popupState.headingMatches.hrm, 'RTL attachment popup did not expose an HRM section');
    assert(popupState.headingMatches.eforms, 'RTL attachment popup did not expose an eForms section');
    assert(popupState.headingMatches.forms, 'RTL attachment popup did not expose an encounter Forms section');

    const names = new Set(popupState.checkboxNames.filter(Boolean));
    const sectionInfo = {
      documents: popupState.sections.find((section) => /Documents/i.test(section.heading)),
      labs: popupState.sections.find((section) => /Labs/i.test(section.heading)),
      hrm: popupState.sections.find((section) => /HRM/i.test(section.heading)),
      eforms: popupState.sections.find((section) => /eForms?|EForms?/i.test(section.heading)),
      forms: popupState.sections.find((section) => /^Forms Current Only$/i.test(section.heading)),
    };
    const expectFieldWhenPresent = (section, fieldName, label) => {
      assert(section, `RTL attachment popup did not expose a ${label} section`);
      if (section.itemCount === 0) {
        return;
      }
      assert(names.has(fieldName), `RTL attachment popup did not expose ${label} attachment field names: ${popupState.checkboxNames.join(', ')}`);
    };
    expectFieldWhenPresent(sectionInfo.documents, names.has('docNo') ? 'docNo' : 'attachedDocs', 'document');
    expectFieldWhenPresent(sectionInfo.labs, 'labNo', 'lab');
    expectFieldWhenPresent(sectionInfo.hrm, 'hrmNo', 'HRM');
    expectFieldWhenPresent(sectionInfo.eforms, 'eFormNo', 'eForm');
    expectFieldWhenPresent(sectionInfo.forms, 'formNo', 'encounter form');

    await screenshot(popup, config.screenshotDir, 'rtl-attachment-types-popup');
    cancellation?.throwIfCancelled();
    await popup.close();
    cancellation?.throwIfCancelled();
    await addPage.close();
    cancellation?.throwIfCancelled();
    await context.close();
    cancellation?.throwIfCancelled();

    console.log('PASS rtl attachment popup exposes all expected attachment families');
  } catch (error) {
    console.error('FAIL rtl attachment types Playwright check');
    console.error(error.stack || error.message);
    console.error(JSON.stringify(buildFailureDetails(recorder), null, 2));
    process.exitCode = 1;
  } finally {
    try { await browser?.close(); } finally {
    try {
      removeEformInstancesSince(sql, instanceMark, config.demographicNo);
    } catch (error) {
      console.error(`FAIL cleanup: ${error.message}`);
      process.exitCode = 1;
    } finally {
      sql.dispose();
    }
    }
  }
});
