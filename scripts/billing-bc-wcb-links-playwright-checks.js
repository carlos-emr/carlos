#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * The two links into the BC WCB pages that billing-bc-wcb-form does not take (#4439 D10 and D11, #4965): Chart ▸
 * Forms ▸ BC-WCB, and the billing simulation's correction link for a WCB claim.
 * User paths:
 *   - Administration ▸ Select Forms adds BC-WCB to the encounter form list (the BC seed ships it off the list:
 *     encounterForm.hidden is the display order, and 0 means not shown) ▸ the patient's chart ▸ Forms ▸ BC-WCB (a
 *     popup: the seeded form value, billing/CA/BC/viewformwcb, with the patient, formId=0 and the provider);
 *   - Administration ▸ Billing ▸ Simulate Submission File (billing/CA/BC/SimulateTeleplanFile) ▸ the owned billing
 *     physician ▸ Create Report (billing/CA/BC/SimulateTeleplanFile, a dry run) ▸ the WCB claim's invoice link (a popup:
 *     billing/CA/BC/billingTeleplanCorrectionWCB, the claim's correction page) ▸ Settle Bill.
 * Asserted:
 *   - Select Forms adds BC-WCB, and the chart's Forms menu offers it;
 *   - Chart ▸ Forms ▸ BC-WCB opens a new WCB form for the patient;
 *   - the simulation flags an incomplete report, then lists the completed claim and opens its correction page;
 *   - Settle Bill on the correction page comes back to it, and the claim is settled (status S, one history row);
 *   - LAST: Select Forms removes BC-WCB again, preserving the original visible menu and its relative order
 *     (Select Forms renumbers the shown forms 1..n, #4952, so the stored numbers themselves can change).
 * Fixtures: the owned FAKE- patient made a BC patient; one billing physician saved through Administration before
 * the simulation, so its active-provider cache sees the owned physician even on a warm install; one open WCB claim
 * for them (billing, billingmaster and a wcb row for fee item 19937). BC-WCB is
 * shown on the clinic's form list while the check runs, and the physician shows in clinic-wide lists, so the check
 * must not run concurrently with other checks (live wrapper: EXCLUSIVE=1). Select Forms normalizes tied seed display
 * positions; the check asserts the exact resulting order, and cleanup puts the recorded raw display order
 * back, deletes the patient's wcb rows, the claim's history rows, billingmaster and billing rows, and the physician,
 * and asserts each is gone.
 */
const { randomBytes } = require('node:crypto');
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const bc = require('./lib/bc-billing-fixture');
const { runWorkflow } = require('./lib/workflow-session');
const { withProviderCleanup } = require('./billing-bc-simulation-encoding-playwright-checks');
const { encounterForms, formListAsSeen } = require('./lib/encounter-form-list');

const TIMEOUT = 30000;
const WCB_FORM = 'BC-WCB';
/** A WCB service code with a fee row: the simulation lists a WCB claim only joined to its fee item's billingservice. */
const WCB_FEE_ITEM = '19937';
const MIN_PANEL_CHARS = 500;

/** The step labels; one place, so the script and the manifest agree. */
const STEP = {
  shown: 'Select Forms adds BC-WCB, and the chart\'s Forms menu offers it',
  form: 'Chart ▸ Forms ▸ BC-WCB opens a new WCB form for the patient',
  correction: 'the simulation lists the owned WCB claim, and its invoice link opens the claim\'s correction page',
  settle: 'Settle Bill on the correction page comes back to it, and the claim is settled',
  restored: 'Select Forms removes BC-WCB again, preserving the original visible form order',
};

/** Select Forms assigns distinct 1-based positions in the visible list; hidden forms have position 0. */
function formsAfterSelection(before, selected) {
  h.assert(new Set(selected).size === selected.length, 'Select Forms repeated a selected form');
  for (const name of selected) {
    h.assert(before.filter(row => row[0] === name).length === 1, 'Select Forms listed an unknown or ambiguous form');
  }
  return before.map(row => [...row.slice(0, 3), String(selected.indexOf(row[0]) + 1)]);
}

async function openSelectForms(page, s) {
  await h.gotoApp(page, s.config.baseUrl, '/administration');
  await page.locator('#dynamic-content').waitFor({ state: 'attached', timeout: TIMEOUT });
  // The navigation accordion can keep the link collapsed; its click handler is what loads the panel.
  await page.evaluate(() => {
    const link = [...document.querySelectorAll('a.contentLink')]
      .find(anchor => /\/form\/setupSelect$/.test(anchor.getAttribute('href') || ''));
    if (!link) throw new Error('Administration has no Select Forms link');
    link.click();
  });
  await page.locator('#dynamic-content #selectForm').waitFor({ state: 'attached', timeout: TIMEOUT });
}

async function selectFormsLists(page) {
  return page.evaluate(() => {
    const panel = document.getElementById('dynamic-content');
    const options = name => [...panel.querySelectorAll(`select[name="${name}"] option`)].map(o => o.value);
    return { available: options('selectedAddTypes'), selected: options('selectedDeleteTypes') };
  });
}

const ADDRESS_OF_BUTTON = { '#add': '/form/ShowForms', '#delete': '/form/HideForms' };

/** Moves one form between the Select Forms lists with the panel's own button, then waits for the new panel. */
async function moveForm(page, { button, list, name }) {
  const stale = await page.locator('#dynamic-content #selectForm').elementHandle();
  const posted = page.waitForResponse(r => r.request().method() === 'POST'
    && new URL(r.url()).pathname.endsWith(ADDRESS_OF_BUTTON[button]), { timeout: TIMEOUT });
  await page.locator(`#dynamic-content select[name="${list}"]`).selectOption(name);
  await page.locator(`#dynamic-content ${button}`).click();
  const response = await posted;
  h.assert(response.status() === 200 && (await response.text()).length >= MIN_PANEL_CHARS,
    `Select Forms ${button} for ${name} did not return the panel (HTTP ${response.status()})`);
  await page.waitForFunction(old => {
    const form = document.querySelector('#dynamic-content #selectForm');
    return !!form && form !== old;
  }, stale, { timeout: TIMEOUT });
  return selectFormsLists(page);
}

/**
 * The Forms menu's BC-WCB item, which starts a new form. The claim's wcb row also lists in the Forms module as a
 * started BC-WCB form, so the link is looked up in the "+" menu (#menu1) only.
 */
function newFormLink(chart) {
  return chart.locator('#menu1').getByRole('link', { name: WCB_FORM, exact: true });
}

// The billing physician, made before login (see the header); runWorkflow passes the test login's provider.
let physician = null;
async function preflight({ sql, provider }) {
  bc.requireBcBillingSchema(sql);
  if (sql.value(`SELECT COUNT(*) FROM billingservice WHERE service_code=${h.sqlString(WCB_FEE_ITEM)}`) === '0') {
    throw new h.SkipCheck(`This BC check needs fee item ${WCB_FEE_ITEM} in billingservice`);
  }
  if (!encounterForms(sql).some(row => row[0] === WCB_FORM)) {
    throw new h.SkipCheck('This BC check needs the BC encounter form seed (BC-WCB)');
  }
  const q = h.sqlString;
  const marker = `FAKE-PW${randomBytes(8).toString('hex')}`;
  const providerNo = bc.unusedNumber('97', 6, c => sql.value(`SELECT COUNT(*) FROM provider WHERE provider_no=${q(c)}`) !== '0');
  const ohipNo = bc.unusedNumber('9', 5, c => sql.value(`SELECT (SELECT COUNT(*) FROM provider WHERE ohip_no=${q(c)})
    + (SELECT COUNT(*) FROM billingmaster WHERE practitioner_no=${q(c)})`) !== '0');
  const payeeNo = bc.unusedNumber('8', 5, c => sql.value(`SELECT (SELECT COUNT(*) FROM provider WHERE billing_no=${q(c)})
    + (SELECT COUNT(*) FROM billingmaster WHERE payee_no=${q(c)})`) !== '0');
  const columns = sql.value(`SELECT GROUP_CONCAT(COLUMN_NAME ORDER BY ORDINAL_POSITION) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='provider'`).split(',');
  const overrides = { provider_no: q(providerNo), ohip_no: q(ohipNo), billing_no: q(payeeNo),
    // The copied college registration can refer to a type absent from this installation's lookup list.
    // The synthetic physician only needs a billing and payee number for this workflow.
    practitionerNo: 'NULL', practitionerNoType: 'NULL',
    last_name: q(marker), first_name: "'Billing'", status: "'1'" };
  // A backstop for a run that dies before its cleanup registers; the cleanup removes the row and asserts it gone.
  process.once('exit', () => {
    try {
      sql.execute(`DELETE FROM provider WHERE provider_no=${q(providerNo)} AND last_name=${q(marker)}`);
    } catch {
      // The live wrapper's residue counters report a physician left behind.
    }
  });
  sql.execute(`INSERT INTO provider (${columns.map(c => `\`${c}\``).join(',')})
    SELECT ${columns.map(c => overrides[c] || `\`${c}\``).join(',')} FROM provider WHERE provider_no=${q(provider)}`);
  h.assert(sql.value(`SELECT COUNT(*) FROM provider WHERE provider_no=${q(providerNo)} AND ohip_no=${q(ohipNo)}`) === '1',
    'The owned billing physician was not created');
  physician = { providerNo, ohipNo, payeeNo, marker };
}

/** One open WCB claim for the owned patient and physician: billing, billingmaster and its wcb row. */
function seedWcbClaim(s, phn) {
  const { sql, marker, patient } = s;
  const q = h.sqlString;
  const billingNo = sql.value(`INSERT INTO billing (clinic_no,demographic_no,provider_no,appointment_no,demographic_name,
      billing_date,billing_time,update_date,update_time,status,provider_ohip_no,billingtype,creator,total)
    VALUES (0,${patient},${q(physician.providerNo)},0,${q(`${marker},Workflow`)},CURDATE(),CURTIME(),CURDATE(),CURTIME(),
      'O',${q(physician.ohipNo)},'WCB',${q(physician.providerNo)},'23.00'); SELECT LAST_INSERT_ID()`);
  h.assert(/^[1-9]\d*$/.test(billingNo), 'The WCB claim was not created');
  const billingmasterNo = sql.value(`INSERT INTO billingmaster (billing_no,createdate,billingstatus,demographic_no,appointment_no,
      claimcode,datacenter,payee_no,practitioner_no,phn,name_verify,dependent_num,billing_unit,clarification_code,
      anatomical_area,after_hour,new_program,billing_code,bill_amount,payment_mode,service_date,service_to_day,
      submission_code,extended_submission_code,dx_code1,service_location,referral_flag1,referral_flag2,birth_date,
      correspondence_code,claim_comment,mva_claim_code,paymentMethod)
    VALUES (${billingNo},NOW(),'O',${patient},0,'C02','00000',${q(physician.payeeNo)},${q(physician.ohipNo)},${q(phn)},'WOR',
      '00','1','00','00','0','00',${q(WCB_FEE_ITEM)},'23.00','0',DATE_FORMAT(CURDATE(),'%Y%m%d'),'00','0',' ','780','A',
      '0','0','19800102','0','','N',6); SELECT LAST_INSERT_ID()`);
  h.assert(/^[1-9]\d*$/.test(billingmasterNo), 'The WCB claim\'s billingmaster row was not created');
  sql.execute(`INSERT INTO wcb (billing_no,demographic_no,provider_no,formCreated,formEdited,w_reporttype,w_fname,w_lname,
      w_dob,w_city,w_phn,w_servicedate,w_doi,status,w_feeitem,w_extrafeeitem,w_duration,formNeeded,w_icd9,w_pracno,w_payeeno)
    VALUES (${billingNo},${patient},${q(physician.providerNo)},NOW(),NOW(),'F','Workflow',${q(marker.slice(0, 18))},'1980-01-02',
      'Vancouver',${q(phn)},CURDATE(),CURDATE(),'O',${q(WCB_FEE_ITEM)},'',1,0,'780',${q(physician.ohipNo)},${q(physician.payeeNo)})`);
  return { billingNo, billingmasterNo };
}

async function workflow(s) {
  const { sql } = s;
  const q = h.sqlString;
  s.cleanup(() => {
    const owned = `provider_no=${q(physician.providerNo)}`;
    h.assert(sql.value(`SELECT COUNT(*) FROM provider WHERE ${owned} AND last_name=${q(physician.marker)}`) === '1',
      'Billing physician ownership changed');
    for (const table of ['program_provider', 'provider_facility', 'secUserRole', 'providersite',
      'property', 'providerArchive', 'providerbillcenter']) {
      sql.execute(`DELETE FROM ${table} WHERE ${owned}`);
      h.assert(sql.value(`SELECT COUNT(*) FROM ${table} WHERE ${owned}`) === '0',
        `The owned billing physician's ${table} rows were not removed`);
    }
    sql.execute(`DELETE FROM provider WHERE ${owned} AND last_name=${q(physician.marker)}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM provider WHERE ${owned}`) === '0', 'The owned billing physician was not removed');
  });
  const admin = await s.context.newPage();
  async function saveStatus(active) {
    await h.gotoApp(admin, s.config.baseUrl, `/admin/ViewProviderUpdateProvider?keyword=${encodeURIComponent(physician.providerNo)}`);
    const form = admin.locator('form[name="updatearecord"]');
    await form.locator(active ? '#statusActive' : '#statusInactive').check();
    await Promise.all([
      admin.waitForNavigation({ waitUntil: 'domcontentloaded', timeout: TIMEOUT }),
      form.locator('input[type="submit"][name="subbutton"]').click(),
    ]);
    h.assert(sql.value(`SELECT status FROM provider WHERE provider_no=${q(physician.providerNo)}`) === (active ? '1' : '0'),
      'The owned billing physician was not saved through Administration');
  }
  // Only an application-side provider save evicts the cached provider list. A direct SQL
  // fixture was invisible after earlier checks warmed it, and its deletion left a ghost.
  return withProviderCleanup(async () => {
    await saveStatus(true);
    await runScenario(s);
  }, () => saveStatus(false), () => admin.close());
}

async function runScenario(s) {
  const { sql, patient } = s;
  const q = h.sqlString;
  h.assert(physician, 'The billing physician was not made before login');
  const before = encounterForms(sql);
  const shownBefore = Number(before.find(row => row[0] === WCB_FORM)[3]) > 0;
  s.cleanup(() => {
    // A run that failed before the last step still owes the clinic its form list: put the recorded display order back.
    for (const [name, value, , hidden] of before) {
      sql.execute(`UPDATE encounterForm SET hidden=${Number(hidden)}
        WHERE form_name=${q(name)} AND form_value=${q(value)} AND hidden<>${Number(hidden)}`);
    }
    h.assert(JSON.stringify(encounterForms(sql)) === JSON.stringify(before), 'The encounter form list is not as the check found it');
  });
  let claim = null;
  s.cleanup(() => {
    sql.execute(`DELETE FROM wcb WHERE demographic_no=${patient}`);
    if (claim) {
      sql.execute(`DELETE FROM billing_history WHERE billingmaster_no=${claim.billingmasterNo};
        DELETE FROM billingmaster WHERE billing_no=${claim.billingNo} AND demographic_no=${patient};
        DELETE FROM billing WHERE billing_no=${claim.billingNo} AND demographic_no=${patient}`);
      h.assert(sql.value(`SELECT COUNT(*) FROM billing_history WHERE billingmaster_no=${claim.billingmasterNo}`) === '0',
        'The claim\'s history rows were not removed');
    }
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM wcb WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM billingmaster WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM billing WHERE demographic_no=${patient})`) === '0', 'The owned WCB claim was not removed');
  });
  // Teleplan 4.8 §1.14.2 supplies a check-digit-valid test PHN for the completed WC registration.
  const phn = '9012372173';
  sql.execute(`UPDATE demographic SET hc_type='BC', province='BC', hin=${q(phn)}, ver=''
    WHERE demographic_no=${patient} AND last_name=${q(s.marker)}`);
  claim = seedWcbClaim(s, phn);

  let chart;
  let shownNamesBefore;
  await s.step(STEP.shown, async () => {
    const admin = await s.context.newPage();
    await openSelectForms(admin, s);
    shownNamesBefore = (await selectFormsLists(admin)).selected;
    h.assert(shownNamesBefore.includes(WCB_FORM) === shownBefore,
      'Select Forms and the stored BC-WCB visibility disagree');
    if (!shownBefore) {
      const lists = await moveForm(admin, { button: '#add', list: 'selectedAddTypes', name: WCB_FORM });
      h.assert(JSON.stringify(lists.selected) === JSON.stringify([...shownNamesBefore, WCB_FORM])
        && !lists.available.includes(WCB_FORM), 'Select Forms did not append BC-WCB without changing the existing menu');
      h.assert(JSON.stringify(encounterForms(sql)) === JSON.stringify(formsAfterSelection(before, lists.selected)),
        'Select Forms did not persist exactly the displayed order after adding BC-WCB');
    }
    await admin.close();
    h.assert(Number(sql.value(`SELECT hidden FROM encounterForm WHERE form_name=${q(WCB_FORM)}`)) > 0,
      'BC-WCB is still off the encounter form list');
    chart = await s.chart();
    await ui.openFormsMenu(chart);
    await newFormLink(chart).waitFor({ state: 'visible', timeout: TIMEOUT });
  });

  await s.step(STEP.form, async () => {
    await ui.openFormsMenu(chart);
    const form = await s.popup(chart, newFormLink(chart), 'bc-wcb-new');
    await form.waitForLoadState('domcontentloaded');
    await h.assertNotErrorPage(form, 'BC-WCB from the chart');
    const opened = new URL(form.url());
    h.assert(opened.pathname.endsWith('/billing/CA/BC/viewformwcb'), `BC-WCB opened ${opened.pathname}, not the WCB form route`);
    h.assert(opened.searchParams.get('demographic_no') === patient && opened.searchParams.get('formId') === '0',
      'BC-WCB did not open a new form for the patient');
    h.assert(await form.locator('form[name="WCBForm"]').count() === 1, 'BC-WCB did not show the WCB form');
    h.assert(await form.locator('[name="w_phn"]').inputValue() === phn, 'The new WCB form is not the patient\'s');
    await form.close();
  });

  let correction;
  let archivedForm;
  await s.step(STEP.correction, async () => {
    const sim = await s.context.newPage();
    await h.gotoApp(sim, s.config.baseUrl, '/billing/CA/BC/SimulateTeleplanFile');
    await h.assertNotErrorPage(sim, 'billing simulation form');
    async function preview() {
      await sim.locator('select[name="providers"]').selectOption(physician.ohipNo);
      await Promise.all([
        sim.waitForNavigation({ waitUntil: 'domcontentloaded', timeout: 60000 }),
        sim.locator('input[type="submit"][value="Create Report"]').click(),
      ]);
      await h.assertNotErrorPage(sim, 'billing simulation report');
      const link = sim.locator('a[onclick*="billingTeleplanCorrectionWCB"]').filter({ hasText: claim.billingNo });
      h.assert(await link.count() === 1, 'The preview needs one correction link for the owned WCB invoice');
      h.assert(sql.value(`SELECT billingstatus FROM billingmaster WHERE billingmaster_no=${claim.billingmasterNo}`) === 'O',
        'Preview changed the WCB claim status');
      return link;
    }

    const incomplete = await preview();
    h.assert((await incomplete.innerText()).includes('Incomplete WCB report')
      && (await incomplete.getAttribute('onclick')).includes(`billing_no=${claim.billingmasterNo.padStart(7, '0')}`),
    'An incomplete WorkSafeBC report must identify the claim to correct');
    sql.execute(`UPDATE wcb SET w_problem='', w_clinicinfo='Synthetic clinical information', formNeeded=1,
        w_diagnosis='Synthetic diagnosis', w_capreason='Synthetic reason', w_estimate='2',
        w_bp='12345', w_noi='54321', w_mname='Q', w_extrafeeitem='19951',
        w_estimatedate='2026-09-18', w_workdate=CURDATE() WHERE billing_no=${claim.billingNo} AND demographic_no=${patient}`);
    // A historical report can share this invoice. The claim still points to the active form.
    sql.execute(`UPDATE billingmaster m JOIN wcb w ON w.billing_no=m.billing_no
        SET m.wcb_id=w.ID WHERE m.billingmaster_no=${claim.billingmasterNo} AND w.demographic_no=${patient}`);
    archivedForm = sql.value(`INSERT INTO wcb (billing_no,demographic_no,provider_no,formCreated,formEdited,status,
        w_clinicinfo,w_reporttype,w_icd9,w_feeitem,w_extrafeeitem,bill_amount,w_bp,w_noi)
        VALUES (${claim.billingNo},${patient},${q(physician.providerNo)},NOW(),NOW(),'C',
        'Archived report','P','999','19951','19952','23.00','021','013'); SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(archivedForm), 'The archived WCB report was not created');
    const link = await preview();
    const row = await link.locator('xpath=ancestor::tr[1]').innerText();
    h.assert(row.includes(WCB_FEE_ITEM) && row.includes(phn + '00'),
      'The completed report should show the WorkSafeBC service and transmitted registration');
    correction = await s.popup(sim, link, 'wcb-correction');
    await correction.waitForLoadState('domcontentloaded');
    await h.assertNotErrorPage(correction, 'WCB correction page');
    const opened = new URL(correction.url());
    h.assert(opened.pathname.endsWith('/billing/CA/BC/billingTeleplanCorrectionWCB')
      && Number(opened.searchParams.get('billing_no')) === Number(claim.billingmasterNo),
    `The invoice link opened ${opened.pathname}, not the claim's correction page`);
    h.assert(await correction.locator('form[action$="/billing/CA/BC/billingTeleplanCorrectionWCB"]').count() === 1,
      'The correction page shows no correction form');
    for (const [name, code] of [['w_icd9', '780'], ['w_bp', '12345'], ['w_noi', '54321'], ['w_reporttype', 'F']]) {
      const input = correction.locator('input[type="text"][name="' + name + '"]');
      h.assert(await input.count() === 1 && await input.inputValue() === code,
        'The correction page did not load the saved value for ' + name);
    }
    await sim.close();
  });

  await s.step(STEP.settle, async () => {
    const form = correction.locator('form[action$="/billing/CA/BC/billingTeleplanCorrectionWCB"]');
    const labels = {
      w_mname: 'Middle Initial', hin: 'HIN (PHN)', w_area: 'Area code', city: 'City', postal: 'Postal',
      w_icd9: 'ICD 9', w_bp: 'Body Part', w_noi: 'Nature Of Injury', w_problem: 'Prior or other problems',
      w_feeitem: 'Fee Item',
      w_diagnosis: 'Diagnosis', w_clinicinfo: 'Clinical Info', w_capreason: 'Physical or psychological restrictions',
    };
    for (const [name, label] of Object.entries(labels)) {
      const control = form.getByLabel(label + ':', { exact: true });
      h.assert(await control.count() === 1 && await control.getAttribute('name') === name,
        'Missing or incorrect WorkSafeBC label for ' + name);
    }
    const fields = await form.evaluate(el => Object.fromEntries(new FormData(el)));
    h.assert(fields.w_feeitem === WCB_FEE_ITEM, 'The popup must show the saved fee before correction');
    const openedForm = sql.value(`SELECT wcb_id FROM billingmaster WHERE billingmaster_no=${claim.billingmasterNo}`);
    h.assert(/^[1-9]\d*$/.test(openedForm) && fields.correctionFormId === openedForm,
      'The correction must identify the report used by preview');
    for (const [field, route] of [['w_icd9', 'Icd9'], ['w_bp', 'BodyPart'], ['w_noi', 'NatureInjury']]) {
      const picker = await s.popup(correction, form.locator(`td:has(input[name="${field}"]) > button`), 'wcb-' + field);
      await picker.waitForLoadState('domcontentloaded');
      await h.assertNotErrorPage(picker, 'WorkSafeBC ' + route);
      const url = new URL(picker.url());
      h.assert(url.pathname.endsWith('/billing/CA/BC/support/' + route)
        && url.searchParams.get('field') === field && url.searchParams.get('searchStr') === fields[field],
      'Unexpected WorkSafeBC search for ' + field);
      await picker.close();
    }
    // Same open claim, this time as the extra service on the linked report.
    sql.execute(`UPDATE wcb SET w_feeitem='19950', w_extrafeeitem=${q(WCB_FEE_ITEM)} WHERE ID=${openedForm}`);
    await correction.reload({ waitUntil: 'domcontentloaded' });
    const extra = form.getByLabel('Fee Item:', { exact: true });
    h.assert(await extra.getAttribute('name') === 'w_extrafeeitem' && await extra.inputValue() === WCB_FEE_ITEM
      && await form.locator('[name="w_feeitem"]').count() === 0, 'Opening the extra service must show only its fee');
    const fees = await s.popup(correction, form.locator('td:has(input[name="w_extrafeeitem"]) > button'), 'wcb-fee');
    await fees.waitForLoadState('domcontentloaded');
    await h.assertNotErrorPage(fees, 'WorkSafeBC fee selection');
    await extra.fill('');
    await fees.getByRole('link', { name: WCB_FEE_ITEM, exact: true }).first().click();
    await correction.waitForFunction(code => document.querySelector('[name="w_extrafeeitem"]').value === code,
      WCB_FEE_ITEM, { timeout: TIMEOUT });
    sql.execute(`UPDATE wcb SET w_feeitem=${q(WCB_FEE_ITEM)}, w_extrafeeitem='19951' WHERE ID=${openedForm}`);
    await correction.reload({ waitUntil: 'domcontentloaded' });
    // Reassign the synthetic claim after the popup opens. A stale submit must not edit the replacement.
    sql.execute(`UPDATE billingmaster m JOIN wcb w ON w.billing_no=m.billing_no SET m.wcb_id=w.ID
      WHERE m.billingmaster_no=${claim.billingmasterNo} AND w.status='C' AND w.demographic_no=${patient}`);
    const stale = await s.context.request.post(h.appUrl(s.config.baseUrl, '/billing/CA/BC/billingTeleplanCorrectionWCB'), {
      form: { ...fields, submit: 'Settle Bill' },
    });
    h.assert(stale.status() === 409, 'A reassigned WorkSafeBC report must require a fresh correction');
    sql.execute(`UPDATE billingmaster SET wcb_id=${openedForm} WHERE billingmaster_no=${claim.billingmasterNo}
      AND demographic_no=${patient}`);
    const invalid = await s.context.request.post(h.appUrl(s.config.baseUrl, '/billing/CA/BC/billingTeleplanCorrectionWCB'), {
      form: { ...fields, submit: 'Settle Bill', w_diagnosis: 'D'.repeat(121) },
    });
    h.assert(invalid.status() === 400, 'The correction must reject a diagnosis longer than the WCB field');
    const duplicate = await s.context.request.post(h.appUrl(s.config.baseUrl, '/billing/CA/BC/billingTeleplanCorrectionWCB'), {
      form: { ...fields, submit: 'Settle Bill', w_feeitem: '19951' },
    });
    h.assert(duplicate.status() === 409, 'The primary fee must not overwrite the extra fee');
    h.assert(sql.value(`SELECT COUNT(*) FROM billing b JOIN billingmaster m ON m.billing_no=b.billing_no
        WHERE b.billing_no=${claim.billingNo} AND m.billingmaster_no=${claim.billingmasterNo}
        AND m.billing_code=${q(WCB_FEE_ITEM)} AND m.bill_amount=23.00
        AND b.status='O' AND m.billingstatus='O' AND NOT EXISTS
        (SELECT 1 FROM billing_history WHERE billingmaster_no=m.billingmaster_no)`) === '1',
    'The refused correction must leave the invoice and claim open without a history entry');

    const archivedRow = () => sql.rows(`SELECT * FROM wcb WHERE ID=${archivedForm}`);
    const archivedBefore = archivedRow();
    h.assert(archivedBefore.length === 1, 'The archived WCB report was not found before settlement');

    await form.locator('input[name="w_feeitem"]').fill('19950');
    await Promise.all([
      correction.waitForNavigation({ waitUntil: 'domcontentloaded', timeout: 60000 }),
      correction.locator('input[type="submit"][value="Settle Bill"]').click(),
    ]);
    await h.assertNotErrorPage(correction, 'WCB correction page after Settle Bill');
    const back = new URL(correction.url());
    h.assert(back.pathname.endsWith('/billing/CA/BC/billingTeleplanCorrectionWCB')
      && Number(back.searchParams.get('billing_no')) === Number(claim.billingmasterNo),
    `Settle Bill ended at ${back.pathname}, not the claim's correction page`);
    h.assert(sql.value(`SELECT billingstatus FROM billingmaster WHERE billingmaster_no=${claim.billingmasterNo}`) === 'S',
      'Settle Bill did not settle the claim');
    h.assert(sql.value(`SELECT COUNT(*) FROM billingmaster m JOIN wcb w ON w.ID=m.wcb_id
        WHERE m.billingmaster_no=${claim.billingmasterNo} AND w.ID=${openedForm}
        AND m.billing_code='19950' AND w.w_feeitem='19950' AND m.bill_amount=23.00 AND w.bill_amount=23.00`) === '1',
    'The corrected fee must reach the claim and report without changing the original amount');
    h.assert(sql.value(`SELECT COUNT(*) FROM billing_history WHERE billingmaster_no=${claim.billingmasterNo}`) === '1',
      'Settle Bill did not record the claim\'s history');
    h.assert(JSON.stringify(archivedRow()) === JSON.stringify(archivedBefore),
      'Settlement modified the archived WCB report on the same invoice');
    h.assert(sql.value(`SELECT COUNT(*) FROM wcb WHERE ID=${archivedForm} AND billing_no=${claim.billingNo}
        AND demographic_no=${patient} AND status='C' AND BINARY w_clinicinfo='Archived report'
        AND w_reporttype='P' AND w_icd9='999' AND w_feeitem='19951' AND w_extrafeeitem='19952'
        AND bill_amount='23.00' AND w_bp='021' AND w_noi='013'`) === '1',
    'Settlement reopened or replaced another report or its fees on the same invoice');
    h.assert(sql.value(`SELECT COUNT(*) FROM wcb WHERE ID=${openedForm} AND w_icd9='780' AND w_bp='12345'
        AND w_noi='54321' AND w_mname='Q' AND w_extrafeeitem='19951'`) === '1',
    'Settlement lost the diagnosis code, injury codes, middle initial or extra fee');
    // The chart's marker exceeds the WCB surname width and the chart has no city.
    // Settling must preserve the saved form and must not introduce textarea indentation.
    h.assert(sql.value(`SELECT COUNT(*) FROM wcb WHERE billing_no=${claim.billingNo} AND demographic_no=${patient}
        AND w_city='Vancouver' AND w_lname=${q(s.marker.slice(0, 18))}
        AND w_reporttype='F' AND w_estimate='2' AND w_estimatedate='2026-09-18'
        AND BINARY w_problem='' AND BINARY w_clinicinfo='Synthetic clinical information'
        AND BINARY w_diagnosis='Synthetic diagnosis' AND BINARY w_capreason='Synthetic reason'`) === '1',
    'Settlement changed the saved worker, report type, estimated date or clinical notes');
    await correction.close();
  });

  await s.step(STEP.restored, async () => {
    if (!shownBefore) {
      const admin = await s.context.newPage();
      await openSelectForms(admin, s);
      const lists = await moveForm(admin, { button: '#delete', list: 'selectedDeleteTypes', name: WCB_FORM });
      h.assert(JSON.stringify(lists.selected) === JSON.stringify(shownNamesBefore) && lists.available.includes(WCB_FORM),
        'Removing BC-WCB changed the original visible form menu');
      await admin.close();
    }
    // The BC seed shares positions across forms. The first Select Forms mutation
    // intentionally normalizes them (#4945); cleanup restores the exact raw seed.
    const expected = shownBefore ? before : formsAfterSelection(before, shownNamesBefore);
    h.assert(JSON.stringify(encounterForms(sql)) === JSON.stringify(expected),
      'Removing BC-WCB did not persist exactly the original visible menu with distinct positions');
    h.assert(formListAsSeen(encounterForms(sql)) === formListAsSeen(before),
      'Removing BC-WCB did not leave the form list as it was (the shown forms and their order)');
  });
}

if (require.main === module) runWorkflow('billing-bc-wcb-links', workflow, { preflight });
module.exports = { workflow, STEP, formsAfterSelection };
