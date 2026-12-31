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
 * Browser check for recording a prevention through the brand picker on the
 * patient's Preventions page, which alpha-11 testers reported working.
 *
 *   1. opens the Preventions page for the patient and types into the
 *      "Pick vaccine brand/generic" box (#immunization), which is fed by
 *      /prevention/vaccine-brands.json;
 *   2. picks the first matching brand: the Add Prevention popup must open for
 *      that brand's prevention type with brand name, DIN, dose, unit, route
 *      and manufacturer pre-filled from the picker entry;
 *   3. enters a lot number and submits ("given"); the popup closes and the
 *      preventions row plus its preventionsExt name/din/lot/dose/route/
 *      manufacture values exist for the patient;
 *   4. the Preventions page lists the new entry with today's date.
 *
 * Rows the check created are deleted in a finally.
 *
 * Environment (docs/ui-tests/deb-install-validation.md section 6):
 *   BASE_URL, TEST_USER, TEST_PASSWORD, TEST_PIN, CHROME_PATH,
 *   MYSQL_HOST/USER/PASSWORD/DATABASE
 * Optional: PREVENTION_DEMOGRAPHIC_NO (1), PREVENTION_BRAND_QUERY (Tdap),
 * PREVENTION_CVC_UI=true (requires the configured CVC picker; exercises its
 * brand/generic/lot suggestions and saves a vaccine with an undated lot).
 */


const legacyHarness=require('./lib/legacy-check');
const { chromium } = require('playwright');
const { shouldIgnoreHttpsErrors } = require('./lib/playwright-harness');
const { execFileSync } = require('child_process');
const fs = require('fs');
const os = require('os');
const path = require('path');
const {
  assert,
  assertNoPageErrors,
  assertNotErrorPage,
  buildFailureDetails,
  createRecorder,
  getLaunchOptions,
  gotoApp,
  login,
  validateBaseUrl,
  validateMysqlHost,
  wirePage,
} = require('./eform-local-playwright-utils');

const config = {
  baseUrl: validateBaseUrl(process.env.BASE_URL || 'http://127.0.0.1:8080/carlos'),
  chromePath: process.env.CHROME_PATH || '',
  testUser: process.env.TEST_USER || 'carlosdoc',
  testPassword: process.env.TEST_PASSWORD || 'carlos2026',
  testPin: process.env.TEST_PIN || '2026',
};
const mysqlHost = validateMysqlHost(process.env.MYSQL_HOST || '127.0.0.1');
const mysqlUser = process.env.MYSQL_USER || 'root';
const mysqlPassword = process.env.MYSQL_PASSWORD || 'password';
const mysqlDatabase = process.env.MYSQL_DATABASE || 'carlos';
const demographicNo = process.env.PREVENTION_DEMOGRAPHIC_NO || '1';
const brandQuery = process.env.PREVENTION_BRAND_QUERY || 'Tdap';
assert(/^\d+$/.test(demographicNo), 'PREVENTION_DEMOGRAPHIC_NO must be numeric');
const lotNumber = `PWLOT${String(Date.now()).slice(-8)}`;
const catalogueConcept = `9${Date.now()}`;
const genericConcept = `${catalogueConcept}1`;
const catalogueName = `PWV${Date.now()}`;
const catalogueLot = `${lotNumber}&CVC`;
const cvcUi = process.env.PREVENTION_CVC_UI === 'true';
const ownedPreventionIds = [];

let mysqlDefaults = null;
function initMysqlDefaults() {
  if (/[\r\n]/.test(mysqlPassword)) {
    throw new Error('MYSQL_PASSWORD must not contain newline characters');
  }
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'prevention-brand-'));
  const file = path.join(dir, 'mysql-defaults.cnf');
  fs.writeFileSync(file, `[client]\npassword=${mysqlPassword}\n`, { mode: 0o600 });
  mysqlDefaults = { dir, file };
}
function cleanupMysqlDefaults() {
  if (mysqlDefaults) {
    fs.rmSync(mysqlDefaults.dir, { recursive: true, force: true });
    mysqlDefaults = null;
  }
}
function sql(query) {
  assert(mysqlDefaults, 'MySQL defaults file has not been initialized');
  return execFileSync('mysql', [
    `--defaults-extra-file=${mysqlDefaults.file}`,
    '-h', mysqlHost, '-u', mysqlUser, mysqlDatabase, '-N', '-B', '-e', query,
  ], { encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'], timeout: 15000 }).trim();
}
function sqlRows(query) {
  const out = sql(query);
  return out ? out.split('\n').map((line) => line.split('\t')) : [];
}
function escapeSql(value) {
  return String(value).replace(/\\/g, '\\\\').replace(/'/g, "''");
}

function preventionIds() {
  return sqlRows(`SELECT p.id FROM preventions p JOIN preventionsExt e ON e.prevention_id=p.id WHERE p.demographic_no=${Number(demographicNo)} AND e.keyval='lot' AND e.val IN ('${escapeSql(lotNumber)}','${escapeSql(catalogueLot)}')`).map((row) => row[0]);
}
function cleanupRows() {
  sql(`DELETE l FROM CVCMedicationLotNumber l JOIN CVCMedication m ON m.id=l.cvcMedicationId WHERE m.snomedCode='${catalogueConcept}'`);
  sql(`DELETE FROM CVCMedication WHERE snomedCode='${catalogueConcept}'`);
  sql(`DELETE FROM CVCMapping WHERE cvcSnomedId='${genericConcept}'`);
  sql(`DELETE FROM CVCImmunization WHERE snomedConceptId IN ('${catalogueConcept}','${genericConcept}')`);
  for (const id of new Set([...preventionIds(), ...ownedPreventionIds])) {
    sql(`DELETE FROM preventionsExt WHERE prevention_id=${Number(id)}`);
    sql(`DELETE FROM preventions WHERE id=${Number(id)}`);
  }
}

let browser = null;
let cleanupDone = false;
// Runs once from the finally block or the signal handler: every step is attempted
// and a step that fails marks the run as failed, because a fixture left behind is
// a failure of this check even when every assertion passed.
function runCleanup() {
  if (cleanupDone || !mysqlDefaults) {
    return;
  }
  cleanupDone = true;
  for (const step of [cleanupRows]) {
    try {
      step();
    } catch (cleanupError) {
      console.error(`FAIL cleanup step ${step.name} failed: ${cleanupError.message}`);
      process.exitCode = 1;
    }
  }
}
// Node does not run finally blocks on SIGINT/SIGTERM (the suite loop's `timeout`
// sends TERM), so restore the fixtures here too before exiting.
// Signals unwind through the shared entry point and the existing finally below.

legacyHarness.runLegacyCheck('prevention-brand-picker',async({cancellation})=>{
  const recorder = createRecorder();
  initMysqlDefaults();
  // Staging and the browser launch sit inside the protected scope so a failure in
  // either still reaches the fixture cleanup below.
  try {
    browser = await chromium.launch({...(getLaunchOptions(config.chromePath)),...legacyHarness.NO_PLAYWRIGHT_SIGNAL_HANDLING});
    cancellation?.throwIfCancelled();
    const context = await browser.newContext({ ignoreHTTPSErrors: shouldIgnoreHttpsErrors(), viewport: { width: 1400, height: 1100 } });
    cancellation?.throwIfCancelled();
    await login(context, config, recorder);
    cancellation?.throwIfCancelled();

    // The picker's data source, fetched the way the page fetches it.
    const brandsResponse = await context.request.get(`${config.baseUrl.href}/prevention/vaccine-brands.json`);
    cancellation?.throwIfCancelled();
    assert(brandsResponse.ok(), `vaccine-brands.json returned HTTP ${brandsResponse.status()}`);
    const brands = await brandsResponse.json();
    cancellation?.throwIfCancelled();
    const expected = brands.find((entry) => (entry.value || '').toLowerCase().includes(brandQuery.toLowerCase())
      || (entry.name || '').toLowerCase().includes(brandQuery.toLowerCase()));
    assert(expected, `no vaccine brand matches "${brandQuery}"`);

    // 1-2. Preventions page -> brand picker -> Add Prevention popup.
    const index = await context.newPage();
    cancellation?.throwIfCancelled();
    wirePage(index, 'preventions', recorder);
    await gotoApp(index, config.baseUrl, `/prevention/ViewPreventionIndex?demographic_no=${encodeURIComponent(demographicNo)}`);
    cancellation?.throwIfCancelled();
    await index.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
    cancellation?.throwIfCancelled();
    await assertNotErrorPage(index, 'preventions page');
    cancellation?.throwIfCancelled();
    // Exercise the local catalogue route with a synthetic lot, including a
    // missing expiry date. Never depend on an external catalogue service.
    sql(`INSERT INTO CVCImmunization (versionId,snomedConceptId,displayName,picklistName,generic,parentConceptId,ispa) VALUES (0,'${genericConcept}','${catalogueName} generic','${catalogueName} generic',1,NULL,0),(0,'${catalogueConcept}','${catalogueName} brand','${catalogueName} brand',0,'${genericConcept}',0)`);
    sql(`INSERT INTO CVCMapping (oscarName,cvcSnomedId,preferCVC) VALUES ('Tdap','${genericConcept}',1)`);
    sql(`INSERT INTO CVCMedication (versionId,snomedCode,snomedDisplay,status,isBrand) VALUES (0,'${catalogueConcept}','Synthetic Playwright vaccine','active',1)`);
    sql(`INSERT INTO CVCMedicationLotNumber (cvcMedicationId,lotNumber,expiryDate) SELECT id,'${catalogueLot}',NULL FROM CVCMedication WHERE snomedCode='${catalogueConcept}'`);
    const csrfToken = await index.locator('input[name="CSRF-TOKEN"]').first().inputValue();
    cancellation?.throwIfCancelled();
    const cvcQuery = await context.request.post(`${config.baseUrl.href}/prevention/FindVaccines`, {
      headers: {'CSRF-TOKEN': csrfToken, 'X-Requested-With': 'XMLHttpRequest'}, form: {query: catalogueLot}
    });
    cancellation?.throwIfCancelled();
    assert(cvcQuery.status() === 200, `CVC query returned HTTP ${cvcQuery.status()}`);
    const cvcResults = (await cvcQuery.json()).results;
    cancellation?.throwIfCancelled();
    assert(cvcResults.length === 1 && cvcResults[0].lotNumber === catalogueLot
      && cvcResults[0].snomedId === catalogueConcept, 'CVC query lost the selected lot or vaccine');
    const cvcLots = await context.request.post(`${config.baseUrl.href}/prevention/FindVaccineLots`, {
      headers: {'CSRF-TOKEN': csrfToken, 'X-Requested-With': 'XMLHttpRequest'}, form: {snomedConceptId: catalogueConcept}
    });
    cancellation?.throwIfCancelled();
    assert(cvcLots.status() === 200, `CVC lot lookup returned HTTP ${cvcLots.status()}`);
    const lots = await cvcLots.json();
    cancellation?.throwIfCancelled();
    assert(lots.length === 1 && lots[0].lotNumber === catalogueLot && lots[0].expiryDate === null,
      'CVC lot lookup invented an expiry date or dropped the lot');
    const namesResponse = await context.request.post(`${config.baseUrl.href}/prevention/FindVaccines`, {
      headers: {'CSRF-TOKEN': csrfToken, 'X-Requested-With': 'XMLHttpRequest'}, form: {query: catalogueName}
    });
    cancellation?.throwIfCancelled();
    assert(namesResponse.status() === 200, `CVC name query returned HTTP ${namesResponse.status()}`);
    const names = (await namesResponse.json()).results;
    cancellation?.throwIfCancelled();
    assert(names.length === 2 && names.some((item) => item.generic && item.snomedId === genericConcept)
      && names.some((item) => !item.generic && item.snomedId === catalogueConcept)
      && names.every((item) => item.lotNumber === ''), 'CVC name query did not preserve brand/generic choices without inventing a lot');
    if (cvcUi) {
      const input = index.locator('#lotNumberToAdd2');
      await input.waitFor({state: 'visible', timeout: 10000});
    cancellation?.throwIfCancelled();
      await input.fill(catalogueName);
    cancellation?.throwIfCancelled();
      await index.locator('#lotNumberToAdd2_choices .ac-item', {hasText: `${catalogueName} generic`}).waitFor({state: 'visible'});
    cancellation?.throwIfCancelled();
      await index.locator('#lotNumberToAdd2_choices .ac-item', {hasText: `${catalogueName} brand`}).waitFor({state: 'visible'});
    cancellation?.throwIfCancelled();
      const genericPopupPromise = context.waitForEvent('page');
      await index.locator('#lotNumberToAdd2_choices .ac-item', {hasText: `${catalogueName} generic`}).click();
    cancellation?.throwIfCancelled();
      const genericPopup = await genericPopupPromise;
    cancellation?.throwIfCancelled();
      wirePage(genericPopup, 'cvc-generic', recorder);
      await genericPopup.waitForURL(/\/prevention\/ViewAddPreventionData\?/, {waitUntil:'domcontentloaded'});
    cancellation?.throwIfCancelled();
      await assertNotErrorPage(genericPopup, 'CVC generic popup');
    cancellation?.throwIfCancelled();
      assert(await genericPopup.locator('input[name="prevention"]').inputValue() === 'Tdap', 'generic lookup lost the mapped prevention type');
    cancellation?.throwIfCancelled();
      assert(await genericPopup.locator('#cvcName').inputValue() === '-1', 'generic lookup silently chose a brand');
    cancellation?.throwIfCancelled();
      // A new administration checks the catalogue day, including when the brand is selected after the date.
      sql(`UPDATE CVCMedicationLotNumber l JOIN CVCMedication m ON m.id=l.cvcMedicationId
        SET l.expiryDate='2022-01-31' WHERE m.snomedCode='${catalogueConcept}'`);
      await genericPopup.locator('#prevDate').fill('2026-04-07');
      const genericLots = genericPopup.waitForResponse((response) => response.url().endsWith('/prevention/FindVaccineLots') && response.request().method() === 'POST');
      await genericPopup.locator('#cvcName').selectOption(catalogueConcept);
    cancellation?.throwIfCancelled();
      assert((await genericLots).ok(), 'selecting a brand after generic lookup failed');
    cancellation?.throwIfCancelled();
      await genericPopup.waitForFunction(() => document.getElementById('cvcLot')?.options.length === 2);
    cancellation?.throwIfCancelled();
      const datedLot = genericPopup.locator('#cvcLot option').last();
      assert(await datedLot.isDisabled(), 'A new administration offers an expired lot');
      await genericPopup.locator('#prevDate').fill('2022-01-31');
      assert(await datedLot.isEnabled(), 'A historical administration cannot choose the lot on its expiry day');
      await genericPopup.close();
      sql(`UPDATE CVCMedicationLotNumber l JOIN CVCMedication m ON m.id=l.cvcMedicationId
        SET l.expiryDate=NULL WHERE m.snomedCode='${catalogueConcept}'`);
    cancellation?.throwIfCancelled();
      const lotQuery = index.waitForResponse((response) => response.url().endsWith('/prevention/FindVaccines')
        && new URLSearchParams(response.request().postData() || '').get('query') === catalogueLot);
      await input.fill(catalogueLot);
    cancellation?.throwIfCancelled();
      assert((await lotQuery).ok(), 'CVC lot autocomplete request failed');
    cancellation?.throwIfCancelled();
      await index.waitForFunction(() => document.querySelectorAll('#lotNumberToAdd2_choices .ac-item').length === 1);
    cancellation?.throwIfCancelled();
      const lotChoice = index.locator('#lotNumberToAdd2_choices .ac-item', {hasText: `${catalogueName} brand`});
      const popupPromise = context.waitForEvent('page');
      await lotChoice.click();
    cancellation?.throwIfCancelled();
      const popup = await popupPromise;
    cancellation?.throwIfCancelled();
      wirePage(popup, 'cvc-prevention', recorder);
      await popup.waitForURL(/\/prevention\/ViewAddPreventionData\?/, {waitUntil: 'domcontentloaded'});
    cancellation?.throwIfCancelled();
      await assertNotErrorPage(popup, 'CVC add-prevention popup');
    cancellation?.throwIfCancelled();
      await popup.waitForFunction((lot) => document.getElementById('cvcLot')?.value === lot, catalogueLot);
    cancellation?.throwIfCancelled();
      assert(await popup.locator('#cvcName').inputValue() === catalogueConcept, 'CVC popup selected another vaccine');
    cancellation?.throwIfCancelled();
      assert(await popup.locator('#expiryDate').inputValue() === '', 'undated CVC lot acquired an invented expiry date');
    cancellation?.throwIfCancelled();
      assert(await popup.locator('input[name="prevention"]').inputValue() === 'Tdap', 'CVC mapping did not select Tdap');
    cancellation?.throwIfCancelled();
      await popup.locator('input[name="given"][value="given"]').check();
    cancellation?.throwIfCancelled();
      const saved = popup.waitForResponse((response) => response.request().method() === 'POST'
        && new URL(response.url()).pathname.endsWith('/prevention/AddPrevention'));
      await popup.locator('form[action$="/prevention/AddPrevention"] input[type="submit"], form[action$="/prevention/AddPrevention"] button[type="submit"]').first().click();
    cancellation?.throwIfCancelled();
      assert((await saved).ok(), 'CVC prevention save failed');
    cancellation?.throwIfCancelled();
      const ids = preventionIds();
      ownedPreventionIds.push(...ids);
      assert(ids.length === 1, 'CVC prevention was not saved exactly once');
      const ext = Object.fromEntries(sqlRows(`SELECT keyval,val FROM preventionsExt WHERE prevention_id=${Number(ids[0])}`));
      assert(ext.lot === catalogueLot && ext.brandSnomedId === catalogueConcept
        && !ext.expiryDate, 'CVC save lost the selected vaccine/lot or invented an expiry date');
      await popup.waitForEvent('close', {timeout:30000}).catch(() => {});
    cancellation?.throwIfCancelled();
      const edit = await context.newPage();
    cancellation?.throwIfCancelled();
      wirePage(edit, 'cvc-prevention-edit', recorder);
      await gotoApp(edit, config.baseUrl, `/prevention/ViewAddPreventionData?demographic_no=${demographicNo}&id=${ids[0]}`);
    cancellation?.throwIfCancelled();
      await edit.waitForFunction((lot) => document.getElementById('cvcLot')?.value === lot, catalogueLot);
    cancellation?.throwIfCancelled();
      assert(await edit.locator('#expiryDate').inputValue() === '', 'editing an undated lot invented an expiry date');
    cancellation?.throwIfCancelled();
      await edit.close();
    cancellation?.throwIfCancelled();
      // Simulate a catalogue refresh which removes the historical lot but leaves
      // other lots for this vaccine. Editing must retain the recorded lot.
      sql(`UPDATE CVCMedicationLotNumber l JOIN CVCMedication m ON m.id=l.cvcMedicationId SET l.lotNumber='${catalogueLot}OTHER' WHERE m.snomedCode='${catalogueConcept}'`);
      const historical = await context.newPage();
    cancellation?.throwIfCancelled();
      wirePage(historical, 'cvc-historical-lot', recorder);
      const historicalLookup = historical.waitForResponse((response) => response.url().endsWith('/prevention/FindVaccineLots') && response.request().method() === 'POST');
      await gotoApp(historical, config.baseUrl, `/prevention/ViewAddPreventionData?demographic_no=${demographicNo}&id=${ids[0]}`);
    cancellation?.throwIfCancelled();
      assert((await historicalLookup).ok(), 'historical lot lookup failed');
    cancellation?.throwIfCancelled();
      await historical.waitForFunction((lot) => document.getElementById('cvcLot')?.options.length === 2
        && document.getElementById('lot')?.value === lot && document.getElementById('cvcLot').style.display === 'none', catalogueLot);
    cancellation?.throwIfCancelled();
      assert(await historical.locator('#expiryDate').inputValue() === '', 'historical lot acquired an expiry date');
    cancellation?.throwIfCancelled();
      assert((await historical.locator('#summary').inputValue()).includes(catalogueLot),
        'the existing prevention summary is no longer visible');
    cancellation?.throwIfCancelled();
      const historicalSave = historical.waitForResponse((response) => response.request().method() === 'POST'
        && new URL(response.url()).pathname.endsWith('/prevention/AddPrevention'));
      await historical.locator('form[action$="/prevention/AddPrevention"] input[type="submit"], form[action$="/prevention/AddPrevention"] button[type="submit"]').first().click();
    cancellation?.throwIfCancelled();
      const historicalResponse = await historicalSave;
    cancellation?.throwIfCancelled();
      assert(!new URLSearchParams(historicalResponse.request().postData()).has('summary'),
        'the derived read-only summary was resubmitted');
      assert(historicalResponse.ok(), 'historical prevention update failed');
      // Updates archive the original prevention and create a linked replacement.
      const updatedIds = sqlRows(`SELECT prevention_id FROM preventionsExt WHERE keyval='previousId' AND val='${Number(ids[0])}'`).map((row) => row[0]);
      ownedPreventionIds.push(...updatedIds);
      assert(updatedIds.length === 1, 'the update did not create exactly one linked prevention revision');
      const updatedExt = Object.fromEntries(sqlRows(`SELECT keyval,val FROM preventionsExt WHERE prevention_id=${Number(updatedIds[0])}`));
      assert(updatedExt.lot === catalogueLot && updatedExt.brandSnomedId === catalogueConcept
        && !updatedExt.expiryDate, 'updating the prevention lost its historical vaccine/lot or invented an expiry date');
      assert(sql(`SELECT deleted FROM preventions WHERE id=${Number(ids[0])}`) === '1'
        && sql(`SELECT deleted FROM preventions WHERE id=${Number(updatedIds[0])}`) === '0',
        'the update did not archive the original and retain the replacement');
      await historical.waitForEvent('close', {timeout:30000}).catch(() => {});
    cancellation?.throwIfCancelled();
      assertNoPageErrors(recorder);
      const unexpected = recorder.badResponses.filter((entry) => !(entry.status === 404 && /displayImage\?imagefile=vaccine-brands\.json/.test(entry.url)));
      assert(unexpected.length === 0, JSON.stringify(unexpected));
      const consoleIssues = recorder.consoleIssues.filter((entry) => !/displayImage\?imagefile=vaccine-brands\.json/.test(entry.url || entry.location?.url || ''));
      assert(consoleIssues.length === 0, JSON.stringify(consoleIssues));
      console.log('PASS configured CVC brand/generic/lot picker and saved vaccine with missing expiry date');
      return;
    }

    await index.locator('#immunization').click();
    cancellation?.throwIfCancelled();
    await index.keyboard.type(brandQuery, { delay: 30 });
    cancellation?.throwIfCancelled();
    const choice = index.locator('#immunization_choices [class*="item"], #immunization_choices div, #immunization_choices li').first();
    await choice.waitFor({ state: 'visible', timeout: 15000 });
    cancellation?.throwIfCancelled();
    const choiceText = (await choice.innerText()).trim();
    cancellation?.throwIfCancelled();
    assert(choiceText.includes(expected.name) && choiceText.includes(expected.value.slice(0, 20)),
      `first picker entry "${choiceText}" did not match the expected brand ${expected.name} / ${expected.value}`);
    const popupPromise = context.waitForEvent('page', { timeout: 30000 });
    await choice.click();
    cancellation?.throwIfCancelled();
    const popup = await popupPromise;
    cancellation?.throwIfCancelled();
    wirePage(popup, 'add-prevention', recorder);
    await popup.waitForLoadState('domcontentloaded', { timeout: 30000 });
    cancellation?.throwIfCancelled();
    await popup.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
    cancellation?.throwIfCancelled();
    await assertNotErrorPage(popup, 'add prevention popup');
    cancellation?.throwIfCancelled();
    const popupUrl = new URL(popup.url());
    assert(popupUrl.searchParams.get('prevention') === expected.name, `popup opened for prevention ${popupUrl.searchParams.get('prevention')}, expected ${expected.name}`);
    assert((await popup.locator('input[name="prevention"]').inputValue()) === expected.name, 'popup form is not for the picked prevention type');
    cancellation?.throwIfCancelled();
    assert((await popup.locator('#name').inputValue()) === expected.value, 'brand name was not pre-filled');
    cancellation?.throwIfCancelled();
    assert((await popup.locator('#din').inputValue()) === (expected.din || ''), 'DIN was not pre-filled');
    cancellation?.throwIfCancelled();
    assert((await popup.locator('#dose').inputValue()) === (expected.dose || ''), 'dose was not pre-filled');
    cancellation?.throwIfCancelled();
    assert((await popup.locator('select[name="doseUnit"]').inputValue()) === (expected.units || ''), 'dose unit was not pre-filled');
    cancellation?.throwIfCancelled();
    assert((await popup.locator('#route').inputValue()) === (expected.route || ''), 'route was not pre-filled');
    cancellation?.throwIfCancelled();
    assert((await popup.locator('#manufacture').inputValue()) === (expected.manufacture || ''), 'manufacturer was not pre-filled');
    cancellation?.throwIfCancelled();

    // 3. Lot + submit.
    await popup.locator('input[name="given"][value="given"]').check();
    cancellation?.throwIfCancelled();
    await popup.locator('#lot').fill(lotNumber);
    cancellation?.throwIfCancelled();
    const prevDate = await popup.locator('#prevDate').inputValue();
    cancellation?.throwIfCancelled();
    assert(/^\d{4}-\d{2}-\d{2}$/.test(prevDate), `prevention date defaulted to "${prevDate}"`);
    // The saved window loads the page behind it again; a new document has no such mark.
    await index.evaluate(() => { window.carlosBeforeSave = true; });
    const [saveResponse] = await Promise.all([
      popup.waitForResponse((response) => response.request().method() === 'POST' && new URL(response.url()).pathname.endsWith('/prevention/AddPrevention'), { timeout: 30000 }),
      popup.locator('form[action$="/prevention/AddPrevention"] input[type="submit"], form[action$="/prevention/AddPrevention"] button[type="submit"]').first().click(),
    ]);
    cancellation?.throwIfCancelled();
    assert(saveResponse.status() < 400, `prevention save returned HTTP ${saveResponse.status()}`);
    await popup.waitForEvent('close', { timeout: 30000 }).catch(() => {});
    cancellation?.throwIfCancelled();

    const ids = preventionIds();
    assert(ids.length === 1, `expected one prevention row with lot ${lotNumber}, found ${ids.length}`);
    const [type, date, providerNo, refused] = sql(`SELECT prevention_type, prevention_date, provider_no, refused FROM preventions WHERE id=${Number(ids[0])}`).split('\t');
    assert(type === expected.name, `saved prevention type ${type}, expected ${expected.name}`);
    assert(date.startsWith(prevDate), `saved prevention date ${date}, expected ${prevDate}`);
    assert(refused === '0', `saved prevention refused flag was ${refused}`);
    assert(providerNo && providerNo !== '', 'saved prevention has no provider');
    const ext = Object.fromEntries(sqlRows(`SELECT keyval, val FROM preventionsExt WHERE prevention_id=${Number(ids[0])}`));
    assert(ext.name === expected.value, `ext name was "${ext.name}"`);
    assert(ext.din === (expected.din || ''), `ext din was "${ext.din}"`);
    assert(ext.lot === lotNumber, `ext lot was "${ext.lot}"`);
    assert(ext.route === (expected.route || ''), `ext route was "${ext.route}"`);
    assert(ext.manufacture === (expected.manufacture || ''), `ext manufacture was "${ext.manufacture}"`);
    assert((ext.dose || '').startsWith(expected.dose || ''), `ext dose was "${ext.dose}"`);

    // 4. Listed on the Preventions page. The popup reloads its opener on the
    // way out, so let that settle and then navigate the page fresh.
    await index.waitForFunction(() => !window.carlosBeforeSave, null, { timeout: 30000 });
    await index.waitForLoadState('load', { timeout: 30000 });
    cancellation?.throwIfCancelled();
    await index.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
    cancellation?.throwIfCancelled();
    await gotoApp(index, config.baseUrl, `/prevention/ViewPreventionIndex?demographic_no=${encodeURIComponent(demographicNo)}`);
    cancellation?.throwIfCancelled();
    await index.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
    cancellation?.throwIfCancelled();
    const indexText = await index.locator('body').innerText();
    cancellation?.throwIfCancelled();
    assert(indexText.includes(prevDate), 'Preventions page did not list the new prevention date');

    // The page first tries an admin override of the brand list through
    // displayImage and falls back to the shipped JSON on 404; that probe is
    // the designed path, not a broken asset.
    const isBrandOverrideProbe = (entry) => /displayImage\?imagefile=vaccine-brands\.json/.test(entry.url || (entry.location && entry.location.url) || '');
    const badResponses = recorder.badResponses.filter((entry) => !(entry.status === 404 && isBrandOverrideProbe(entry)));
    const consoleIssues = recorder.consoleIssues.filter((entry) => !isBrandOverrideProbe(entry));
    assertNoPageErrors(recorder);
    assert(badResponses.length === 0, `unexpected HTTP errors: ${JSON.stringify(badResponses, null, 2)}`);
    assert(consoleIssues.length === 0, `unexpected console issues: ${JSON.stringify(consoleIssues, null, 2)}`);
    console.log(`PASS prevention ${expected.name} (${expected.value}) recorded through the brand picker with lot ${lotNumber} for demographic ${demographicNo}`);
  } catch (error) {
    console.error(`FAIL prevention brand picker check: ${error.stack || error.message}`);
    console.error(JSON.stringify(buildFailureDetails(recorder), null, 2));
    process.exitCode = 1;
  } finally {
    if (browser) {
      await browser.close().catch(() => {});
    }
    runCleanup();
    cleanupMysqlDefaults();
  }
});
