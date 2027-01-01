#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * billing-bc-wcb-save-and-bill — issue #6938: "Save and Bill" on a WCB form opened a blank MSP bill.
 *
 * WHY THIS CHECK EXISTS. The WCB form's Save and Bill hands its fee codes and diagnosis to the bill
 * form, which in OSCAR 19 opened as a WCB bill with them filled in. CARLOS's bill form builds its own
 * form and never read the one the hand-off filled, so the bill opened as MSP with no codes and no
 * diagnosis, and the prescriber had to retype them (or billed MSP by mistake). Choosing the billing
 * physician also redrew the bill type, turning a WCB bill back into MSP, or into Private for a
 * physician whose default billing form is the private (PRI) one. The bill form now shows the
 * handed-over values, and keeps the bill type when the physician changes. An MSP bill still turns
 * Private when such a physician is chosen, as in OSCAR 19: MSP is the list's resting value.
 * BillingBCSetup2ActionUnitTest covers the hand-off without a browser.
 *
 * User path: E-Chart ▸ Forms ▸ BC-WCB (billing/CA/BC/viewformwcb, opened here by its URL, as the
 * chart's form list opens it) ▸ fill in the report, ICD9, service code and second service code ▸
 * Save and Bill (POST billing/CA/BC/formwcb ▸ the bill form) ▸ choose the billing physician ▸
 * Continue (the review).
 *
 * Asserted, on the workflow's own FAKE patient made a BC patient:
 *   1. The bill form opens as Bill WCB, with the form's two service codes and its ICD9, and the
 *      patient's WCB list has the saved form chosen.
 *   2. Choosing the billing physician keeps Bill WCB, the two service codes, the ICD9 and the chosen
 *      form.
 *   3. Choosing a physician whose default billing form is PRI keeps Bill WCB; the private form opens.
 *   4. Continue (warnings ignored) reaches the review listing the WCB service code.
 *   5. On a new bill form left at Bill MSP, choosing that physician makes the bill Private.
 *   6. Choosing the first physician again, who bills MSP, makes that bill MSP again: a Private type the
 *      page set from a physician's default is not carried to the next physician.
 *
 * Fixtures: two owned billing physicians (bc.createBillingPhysician), each with its own
 * default_billing_form property: the first an MSP form (GP when installed), so a clinic whose default
 * billing form is PRI does not make it bill privately; the second PRI. Cleanup deletes the patient's
 * wcb rows and any BC billing rows, the properties, then the physicians, and asserts each is gone. No bill is saved: the check
 * stops at the review. BC installs only (billregion=BC, with the seeded PRI form).
 *
 * Expected: PASS. Without the fix step 1 fails: the bill form opens as Bill MSP with empty code boxes.
 */
const h = require('./lib/playwright-harness');
const bc = require('./lib/bc-billing-fixture');
const { runWorkflow } = require('./lib/workflow-session');

const TIMEOUT = 30000;
/** A WCB service code that needs a complete WCB report (WCBCodes' default list). */
const WCB_FORM_CODE = '19937';
/** The form's second service code; the bill form takes it as its second code. */
const SECOND_CODE = '19940';
const DX = '780';

async function preflight({ sql }) {
  bc.requireBcBillingSchema(sql);
  h.assert(Number(sql.value("SELECT COUNT(*) FROM ctl_billingservice WHERE servicetype='PRI' AND status='A'")) > 0,
    'This install has no private (PRI) billing form');
  h.assert(mspForm(sql), 'This install has no billing form other than the private (PRI) one');
}

/** An installed billing form other than the private (PRI) one, for a physician who bills MSP: GP when installed. */
function mspForm(sql) {
  return sql.value(`SELECT servicetype FROM ctl_billingservice WHERE status='A' AND servicetype<>'PRI'
    ORDER BY servicetype<>'GP', servicetype LIMIT 1`);
}

/** A physician whose own default billing form is `form`, removed by cleanup with that preference. */
function createPhysicianWithForm(s, form) {
  const { sql } = s;
  const q = h.sqlString;
  const physician = bc.createBillingPhysician(s);
  s.cleanup(() => {
    sql.execute(`DELETE FROM property WHERE name='default_billing_form' AND provider_no=${q(physician.providerNo)}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM property WHERE provider_no=${q(physician.providerNo)}`) === '0',
      'The owned physician\'s default billing form was not removed');
  });
  sql.execute(`INSERT INTO property (name, value, provider_no) VALUES ('default_billing_form', ${q(form)}, ${q(physician.providerNo)})`);
  return physician;
}

// Submit the original successful controls again in this session, through the real Struts forward.
async function replayReport(page, original) {
  const [retry] = await Promise.all([
    page.waitForEvent('popup', { timeout: TIMEOUT }),
    page.evaluate(({ url, body }) => {
      const form = document.createElement('form');
      form.method = 'post';
      form.action = url;
      form.target = '_blank';
      for (const [name, value] of new URLSearchParams(body)) {
        const field = document.createElement('input');
        field.type = 'hidden';
        field.name = name;
        field.value = value;
        form.appendChild(field);
      }
      document.body.appendChild(form);
      HTMLFormElement.prototype.submit.call(form);
      form.remove();
    }, original),
  ]);
  return retry;
}

async function workflow(s) {
  const { sql, patient } = s;
  s.cleanup(() => {
    sql.execute(`DELETE FROM wcb WHERE demographic_no=${patient}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM wcb WHERE demographic_no=${patient}`) === '0', 'The owned WCB forms were not removed');
  });
  // Its own MSP form, so a clinic whose default billing form is PRI does not make it bill privately.
  const physician = createPhysicianWithForm(s, mspForm(sql));
  const privatePhysician = createPhysicianWithForm(s, 'PRI');
  bc.makeBcPatient(s);
  bc.registerOwnedBcBillCleanup(s);

  let page;
  let saved;
  let original;
  await s.step('Save and Bill on a WCB form opens a WCB bill with the form\'s codes and diagnosis', async () => {
    page = await s.context.newPage();
    // The page's first open compiles a large JSP; allow for it.
    await page.goto(h.appUrl(s.config.baseUrl,
      `/billing/CA/BC/viewformwcb?demographic_no=${patient}&formId=0&provNo=${physician.providerNo}`), { timeout: 120000 });
    await h.assertNotErrorPage(page, 'WCB form');
    h.assert(await page.locator('input[name="saveandbill"]').count() === 1, 'The WCB form offers no Save and Bill');
    await page.locator('input[name="w_reporttype"][value="C"]').check();
    // 19937 needs the whole form at Continue (WCB.verifyEverythingOnForm), the worker's address and
    // city included; the harness patient has none for the form to fill them from.
    for (const [name, text] of [['w_empname', 'FAKE-PW Employer'], ['w_opaddress', '1 FAKE Way'], ['w_opcity', 'Vancouver'],
      ['w_address', '2 FAKE Street'], ['w_city', 'Victoria'],
      ['w_emparea', '604'], ['w_empphone', '5550199'], ['w_diagnosis', 'FAKE diagnosis'], ['w_icd9', DX],
      ['w_feeitem', WCB_FORM_CODE], ['w_extrafeeitem', SECOND_CODE]]) {
      await page.locator(`input[name="${name}"]`).fill(text);
    }
    // The full form also needs these answers; the action's defaults (regular physician: yes) would
    // require a duration the check does not enter.
    for (const id of ['w_rphysician_N', 'w_work_N', 'w_capability_Y', 'w_rehab_N']) {
      await page.locator(`#${id}`).evaluate((radio) => { radio.checked = true; });
    }
    await page.locator('#w_problem').fill('FAKE prior problem');
    await page.locator('#w_clinicinfo').fill('FAKE clinical information');
    await page.locator('#w_side').selectOption('L');
    await page.locator('#w_doi').evaluate((input) => { input.value = new Date().toISOString().slice(0, 10); });
    const [posted] = await Promise.all([
      page.waitForResponse(r => r.request().method() === 'POST'
        && new URL(r.url()).pathname.endsWith('/billing/CA/BC/formwcb'), { timeout: TIMEOUT }),
      page.locator('input[name="saveandbill"]').click(),
    ]);
    h.assert(posted.status() === 200, `Save and Bill answered HTTP ${posted.status()}`);
    original = { url: posted.request().url(), body: posted.request().postData() };
    h.assert(new URLSearchParams(original.body).get('carlosFormSubmission'), 'Missing WCB report token');
    await page.locator('#bcBillingForm').waitFor({ state: 'attached', timeout: TIMEOUT });
    await h.assertNotErrorPage(page, 'BC bill form after Save and Bill');
    saved = sql.value(`SELECT ID FROM wcb WHERE demographic_no=${patient} AND w_feeitem=${h.sqlString(WCB_FORM_CODE)} ORDER BY ID DESC LIMIT 1`);
    h.assert(/^\d+$/.test(saved || ''), 'Save and Bill did not store the WCB form');

    const billType = await page.locator('#xml_billtype').inputValue();
    const codes = [await page.locator('input[name="xml_other1"]').inputValue(), await page.locator('input[name="xml_other2"]').inputValue()];
    const dx = await page.locator('#jsonDxSearchInput-1').inputValue();
    h.assert(billType === 'WCB', `The bill form opened as ${billType}, not Bill WCB`);
    h.assert(codes[0] === WCB_FORM_CODE && codes[1] === SECOND_CODE,
      `The bill form's service codes are ${JSON.stringify(codes)}, not the WCB form's ${WCB_FORM_CODE} and ${SECOND_CODE}`);
    h.assert(dx === DX, `The bill form's diagnosis is "${dx}", not the WCB form's ICD9 ${DX}`);
    const choice = page.locator(`#wcbForms input[name="WCBid"][value="${saved}"]`);
    await choice.waitFor({ state: 'attached', timeout: TIMEOUT });
    h.assert(await choice.isChecked(), 'The bill form\'s WCB list does not have the saved form chosen');
  });

  await s.step('replaying Save and Bill shows the same report and draft', async () => {
    const key = await page.locator('#bcBillingForm input[name="billKey"]').inputValue();
    const retry = await replayReport(page, original);
    try {
      const choice = retry.locator(`#wcbForms input[name="WCBid"][value="${saved}"]`);
      await choice.waitFor({ state: 'attached', timeout: TIMEOUT });
      h.assert(await choice.isChecked(), 'Retry selected a different report');
      h.assert(key && await retry.locator('#bcBillingForm input[name="billKey"]').inputValue() === key,
        'Retry opened a different billing draft');
      h.assert(sql.value(`SELECT COUNT(*) FROM wcb WHERE demographic_no=${patient}`) === '1', 'Retry duplicated the report');
    } finally {
      await retry.close();
    }
  });

  await s.step('choosing the billing physician keeps Bill WCB, its codes, its diagnosis and the chosen form', async () => {
    await bc.changeBillFormSelect(page, '#xml_provider', physician.providerNo, 2, 'choosing the billing physician');
    await page.waitForFunction(() => !window.jQuery || window.jQuery.active === 0, null, { timeout: TIMEOUT });
    const billType = await page.locator('#xml_billtype').inputValue();
    h.assert(billType === 'WCB', `Choosing the physician turned the bill into ${billType}`);
    // The physician reload redraws the patient header only; the code and diagnosis boxes are outside it.
    h.assert(await page.locator('input[name="xml_other1"]').inputValue() === WCB_FORM_CODE, 'Choosing the physician cleared the service code');
    h.assert(await page.locator('input[name="xml_other2"]').inputValue() === SECOND_CODE, 'Choosing the physician cleared the second service code');
    h.assert(await page.locator('#jsonDxSearchInput-1').inputValue() === DX, 'Choosing the physician cleared the diagnosis');
    h.assert(await page.locator(`#wcbForms input[name="WCBid"][value="${saved}"]`).isChecked(),
      'Choosing the physician cleared the chosen WCB form');
  });

  await s.step('choosing a physician who bills privately keeps Bill WCB and opens the private form', async () => {
    await bc.changeBillFormSelect(page, '#xml_provider', privatePhysician.providerNo, 2, 'choosing a physician who bills privately');
    const billType = await page.locator('#xml_billtype').inputValue();
    h.assert(billType === 'WCB', `Choosing a physician who bills privately turned the bill into ${billType}`);
    h.assert(await page.locator('#selectBillingForm').inputValue() === 'PRI',
      'The physician\'s private billing form did not open');
    // Back to the first physician and its form for Continue.
    await bc.changeBillFormSelect(page, '#xml_provider', physician.providerNo, 2, 'choosing the billing physician again');
    h.assert(await page.locator('#xml_billtype').inputValue() === 'WCB', 'Choosing the physician again changed the bill type');
    h.assert(await page.locator(`#wcbForms input[name="WCBid"][value="${saved}"]`).isChecked(),
      'Choosing the physicians cleared the chosen WCB form');
  });

  await s.step('Continue reaches the review listing the WCB service code', async () => {
    await page.locator('input[name="xml_other1_unit"]').fill('1');
    await page.locator('#ignoreWarn').setChecked(true);
    const [posted] = await Promise.all([
      page.waitForResponse(r => r.request().method() === 'POST'
        && new URL(r.url()).pathname.endsWith('/billing/CA/BC/CreateBilling'), { timeout: TIMEOUT }),
      page.locator('#buttonRow input[type="submit"][value="Continue"]').click(),
    ]);
    h.assert(posted.status() === 200, `Continue answered HTTP ${posted.status()}`);
    await page.locator('form[action$="/billing/CA/BC/SaveBilling"]').waitFor({ state: 'attached', timeout: TIMEOUT });
    await h.assertNotErrorPage(page, 'BC bill review');
    h.assert((await page.locator('body').innerText()).includes(WCB_FORM_CODE), `The review does not list ${WCB_FORM_CODE}`);
    const retry = await replayReport(page, original);
    try {
      await retry.locator('#wcbFormId').waitFor({ state: 'attached', timeout: TIMEOUT });
      h.assert(await retry.locator('#wcbFormId').inputValue() === saved, 'Retry did not show the original report');
      h.assert(await retry.locator('#bcBillingForm, input[name="saveandbill"]').count() === 0,
        'Retry after Continue offered a new bill or an editable report');
      h.assert(sql.value(`SELECT COUNT(*) FROM wcb WHERE demographic_no=${patient}`) === '1', 'Retry after Continue duplicated the report');
    } finally {
      await retry.close();
    }
    await page.close();
  });

  await s.step('a new bill left at Bill MSP turns Private when a physician who bills privately is chosen', async () => {
    page = await s.context.newPage();
    await page.goto(h.appUrl(s.config.baseUrl, `/billing?billRegion=BC&demographic_no=${patient}&appointment_no=0`),
      { timeout: 120000 });
    await h.assertNotErrorPage(page, 'BC bill form');
    await page.locator('#bcBillingForm').waitFor({ state: 'attached', timeout: TIMEOUT });
    await bc.changeBillFormSelect(page, '#xml_provider', physician.providerNo, 2, 'choosing the billing physician');
    if (await page.locator('#xml_billtype').inputValue() !== 'MSP') {
      await page.locator('#xml_billtype').selectOption('MSP');
    }
    await bc.changeBillFormSelect(page, '#xml_provider', privatePhysician.providerNo, 2, 'choosing a physician who bills privately');
    const billType = await page.locator('#xml_billtype').inputValue();
    h.assert(billType === 'Pri', `Choosing a physician who bills privately left an MSP bill as ${billType}, not Private`);
    h.assert(await page.locator('#selectBillingForm').inputValue() === 'PRI', 'The physician\'s private billing form did not open');
  });

  await s.step('choosing a physician who bills MSP after one who bills privately makes the bill MSP again', async () => {
    await bc.changeBillFormSelect(page, '#xml_provider', physician.providerNo, 2, 'choosing the physician who bills MSP');
    h.assert(await page.locator('#selectBillingForm').inputValue() !== 'PRI',
      'The physician\'s own billing form did not replace the private one');
    const billType = await page.locator('#xml_billtype').inputValue();
    h.assert(billType === 'MSP', `Choosing a physician who bills MSP left the bill as ${billType}, not Bill MSP`);
    await page.close();
  });
}

if (require.main === module) runWorkflow('billing-bc-wcb-save-and-bill', workflow, { preflight });
module.exports = { workflow };
