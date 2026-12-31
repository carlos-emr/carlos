#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Patient-information PDF built from demographic/DemographicPdfLabel
 * (coverage plan §2.4 `demographic-relations-pdf-labels`).
 *
 * User path: Schedule ▸ Search ▸ Master Record ▸ E-Chart ▸ Messenger "+"
 * (messenger/SendDemoMessage, the compose page with this patient linked) ▸
 * Attach ▸ "Demographic information" ▸ Preview. The preview posts only the item key
 * (previewItem=demographic) to messenger/PreviewChartItem, which renders DemographicPdfLabel
 * on the server and answers with the PDF the clinician sees (issue #4133: no page
 * HTML travels from the browser any more).
 *
 * Asserts: compose and the chooser are scoped to the owned patient; the preview
 * request carries the item key and no page HTML; the preview response is a
 * complete PDF whose text (pdftotext) carries the patient's name and address;
 * previewing persists nothing (no message, no patient link); the patient's nurse,
 * resident and roster date are printed under Nurse, Resident and Enrolment Date
 * (#6919: OSCAR 19 swapped the first two and printed the health card renewal date);
 * the address is reproduced literally, markup-like characters included (the label
 * page now encodes patient fields); and, last, that the summary label and the label
 * print page still open for the patient once its date of birth is removed (#6919:
 * both failed with HTTP 500), and show and post no age for it rather than 0, in the
 * label print page's Label 5 preview too; a patient under one still shows and posts
 * an age of 0.
 *
 * Fixtures and cleanup: the owned FAKE- patient from runWorkflow, given a
 * synthetic address, a roster date, a different health card renewal date and a
 * care team of two throwaway FAKE- providers (a demographiccust row); it is removed
 * by the workflow session, after the care team and any messenger rows a defective
 * preview linked to it or marked with the run marker. Nothing is sent. The label
 * reads the care team from the five-minute active-provider cache, which a provider
 * seeded by SQL does not evict, so the check first waits (up to 5.5 minutes) until
 * the summary label lists both providers.
 *
 * Not covered here: demographic/AddRelation and DeleteRelation have no UI entry
 * while NEW_CONTACTS_UI is on (the Master Record's "Add Relation" pill is rendered
 * only for the legacy contacts UI); printDemoLabelAction, printDemoAddressLabelAction,
 * printDemoChartLabelAction and printClientLabLabelAction are already proven with
 * pdftotext by demographic-label-content.
 */
const { execFileSync } = require('node:child_process');
const { randomInt } = require('node:crypto');
const h = require('./lib/playwright-harness');
const { assertIsPdf } = require('./demographic-labels-playwright-checks');
const { runWorkflow } = require('./lib/workflow-session');
const { authenticatedProbe } = require('./lib/authenticated-probe');

const TIMEOUT = 30000;
const compact = text => text.replace(/\s+/g, '');

function pdfText(bytes, layout = false) {
  return execFileSync('pdftotext', [...(layout ? ['-layout'] : []), '-', '-'], {
    input: bytes, encoding: 'utf8', timeout: 15000, maxBuffer: 1024 * 1024, stdio: ['pipe', 'pipe', 'pipe'],
  });
}

function pickUnusedProviderNo(sql, taken = []) {
  for (let attempt = 0; attempt < 50; attempt++) {
    const candidate = String(randomInt(700000, 999000));
    const quoted = h.sqlString(candidate);
    if (taken.includes(candidate)) continue;
    const used = sql.value(`SELECT (SELECT COUNT(*) FROM provider WHERE provider_no=${quoted})
      + (SELECT COUNT(*) FROM demographic WHERE provider_no=${quoted})
      + (SELECT COUNT(*) FROM demographiccust WHERE ${quoted} IN (cust1,cust2,cust4))`);
    if (used === '0') return candidate;
  }
  h.assert(false, 'No unused provider number was found in the fixture range');
  return null;
}

// The age in the label print page's Label 5 preview, on the line that starts with the date of birth.
function labelFiveAge(body) {
  const preview = body.match(/<span id="copytext5"[\s\S]*?<\/span>/);
  h.assert(preview, 'The label print page has no Label 5 preview');
  const line = preview[0].match(/<br>((?:\d{4}\/\d{1,2}\/\d{1,2})?) &nbsp;&nbsp;&nbsp;([^ <]*) /);
  h.assert(line, 'The Label 5 preview has no date-of-birth line');
  return line[2];
}

// The age the label print page posts to the labels it prints.
function postedAge(body) {
  const field = body.match(/name="age" value="([^"]*)"/);
  h.assert(field, 'The label print page has no age field');
  return field[1];
}

async function workflow(s) {
  try { execFileSync('pdftotext', ['-v'], { stdio: 'pipe', timeout: 5000 }); } catch {
    throw new h.SkipCheck('PDF content validation requires Poppler pdftotext');
  }
  // Markup-like characters are ordinary address text; a correct page prints them.
  const address = `${s.marker.slice(-6)} O'Neil & <Fixture> Lane`;
  const city = 'Fixture City';
  const markerLike = h.sqlString(`%${s.marker}%`);
  // Registered before the first write: a defective preview that sends a message or
  // links one to the patient must not leave messenger rows behind (msgDemoMap has
  // no cascade from demographic). Messages linked to the owned patient were created
  // by this run, since the patient did not exist before it.
  s.cleanup(() => {
    const ids = s.sql.rows(`SELECT messageid FROM messagetbl WHERE thesubject LIKE ${markerLike}
      OR themessage LIKE ${markerLike} UNION SELECT messageID FROM msgDemoMap WHERE demographic_no=${s.patient}`)
      .map(([id]) => Number(id)).filter(id => id > 0);
    const list = ids.length ? ids.join(',') : '-1';
    s.sql.execute(`DELETE FROM msgDemoMap WHERE messageID IN (${list}) OR demographic_no=${s.patient};
      DELETE FROM messagelisttbl WHERE message IN (${list});
      DELETE FROM messagetbl WHERE messageid IN (${list})`);
    h.assert(s.sql.value(`SELECT (SELECT COUNT(*) FROM msgDemoMap WHERE messageID IN (${list}) OR demographic_no=${s.patient})
      + (SELECT COUNT(*) FROM messagelisttbl WHERE message IN (${list}))
      + (SELECT COUNT(*) FROM messagetbl WHERE messageid IN (${list}))`) === '0',
    'Messenger rows created by the preview were not removed');
  });
  s.sql.execute(`UPDATE demographic SET address=${h.sqlString(address)},city=${h.sqlString(city)},
    postal='K1A0B1' WHERE demographic_no=${s.patient} AND last_name=${h.sqlString(s.marker)}`);
  const persisted = () => s.sql.value(`SELECT (SELECT COUNT(*) FROM msgDemoMap WHERE demographic_no=${s.patient})
    + (SELECT COUNT(*) FROM messagetbl WHERE thesubject LIKE ${markerLike} OR themessage LIKE ${markerLike})`);
  h.assert(persisted() === '0', 'The owned patient already has messenger rows');

  // The care team and the enrolment (roster) date the label must print under their own headings
  // (#6919, W2B-D07-06). The names stay distinct within the 20 characters the label prints; the
  // health card renewal date differs from the roster date, which is what the label printed before.
  const suffix = s.marker.slice(-6);
  const nurseName = `FAKE-N${suffix}`;
  const residentName = `FAKE-R${suffix}`;
  const nurse = pickUnusedProviderNo(s.sql);
  const resident = pickUnusedProviderNo(s.sql, [nurse]);
  const careTeam = `${h.sqlString(nurse)},${h.sqlString(resident)}`;
  const careTeamNames = `${h.sqlString(nurseName)},${h.sqlString(residentName)}`;
  s.cleanup(() => {
    s.sql.execute(`DELETE FROM demographiccust WHERE demographic_no=${s.patient};
      DELETE FROM provider WHERE provider_no IN (${careTeam}) AND last_name IN (${careTeamNames})`);
    h.assert(s.sql.value(`SELECT (SELECT COUNT(*) FROM demographiccust WHERE demographic_no=${s.patient})
      + (SELECT COUNT(*) FROM provider WHERE provider_no IN (${careTeam}))`) === '0',
    'The care team fixture (demographiccust row and providers) was not removed');
  });
  for (const [number, name, type] of [[nurse, nurseName, 'nurse'], [resident, residentName, 'resident']]) {
    s.sql.execute(`INSERT INTO provider (provider_no,last_name,first_name,provider_type,specialty,sex,status,lastUpdateUser,lastUpdateDate)
      VALUES (${h.sqlString(number)},${h.sqlString(name)},'Fake',${h.sqlString(type)},'','F','1',${h.sqlString(s.provider)},NOW())`);
  }
  s.sql.execute(`INSERT INTO demographiccust (demographic_no,cust1,cust2,cust3,cust4,content)
      VALUES (${s.patient},${h.sqlString(nurse)},${h.sqlString(resident)},'','','');
    UPDATE demographic SET roster_status='RO',roster_date='2019-03-14',hc_renew_date='2031-11-27'
      WHERE demographic_no=${s.patient} AND last_name=${h.sqlString(s.marker)}`);

  let compose;
  const labelPage = route => authenticatedProbe(s, h.appUrl(s.config.baseUrl, `/demographic/${route}`),
    { params: { demographic_no: s.patient } });
  await s.step('the summary label lists the owned care team once the active-provider cache holds it', async () => {
    // The label finds the care team in ProviderDao.getActiveProviders(), a five-minute Spring cache
    // that only the application's own provider saves evict, so providers seeded by SQL are listed
    // once the entry written before the insert expires.
    const deadline = Date.now() + 330000;
    for (;;) {
      const response = await labelPage('DemographicPdfLabel');
      h.assert(response.status() === 200, `The summary label answered HTTP ${response.status()}`);
      const body = await response.text();
      if (body.includes(nurseName) && body.includes(residentName)) {
        // The patient's date of birth (1980) gives an age, which the last step expects to vanish with it.
        h.assert(/\d+ years/.test(body), 'The summary label shows no age for a patient with a date of birth');
        break;
      }
      h.assert(Date.now() < deadline, 'The summary label never listed the owned nurse and resident after the '
        + 'five-minute active-provider cache expired');
      await new Promise(resolve => setTimeout(resolve, 15000));
    }
    const setting = await labelPage('ViewDemographicLabelPrintSetting');
    h.assert(setting.status() === 200, `The label print page answered HTTP ${setting.status()}`);
    const settingBody = await setting.text();
    const age = postedAge(settingBody);
    h.assert(/^\d+$/.test(age), 'The label print page posts no age for a patient with a date of birth');
    h.assert(labelFiveAge(settingBody) === age,
      'The Label 5 preview does not show the age the label print page posts');
  });

  await s.step('E-Chart ▸ Messenger + opens compose with the owned patient linked', async () => {
    const chart = await s.chart();
    compose = await s.popup(chart, chart.locator('a[onclick*="/messenger/SendDemoMessage?demographic_no="]').first(),
      'compose-with-patient');
    await compose.locator('input[name="attachDemo"]').waitFor();
    h.assert(await compose.locator('input[name="demographic_no"]').inputValue() === s.patient,
      'Compose did not link the patient whose chart opened it');
    h.assert((await compose.locator('input[name="selectedDemo"]').inputValue()).includes(s.marker),
      'Compose does not show the linked patient');
  });

  let chooser;
  let main;
  let preview;
  await s.step('Attach lists this patient\'s Demographic information for preview', async () => {
    // The chooser page holds its content in a full-page <iframe name="main">; the
    // shared popup helper reads the outer page's body text, so the real content is
    // asserted inside the frame instead.
    const opened = s.context.waitForEvent('page', { timeout: TIMEOUT });
    await compose.locator('input[name="attachDemo"]').click();
    chooser = await opened;
    await chooser.waitForURL(url => url.pathname.endsWith('/messenger/attachmentFrameset'),
      { waitUntil: 'domcontentloaded', timeout: TIMEOUT });
    main = chooser.frameLocator('iframe[name="main"]');
    preview = main.locator('button[data-preview-item="demographic"]');
    await preview.waitFor({ timeout: TIMEOUT });
    h.assert(await main.locator('input[name="demographic_no"]').inputValue() === s.patient,
      'The attachment chooser is for another patient');
    h.assert((await main.locator('body').innerText()).includes(s.marker), 'The attachment chooser does not name the patient');
  });

  let held;
  await s.step('Preview posts the item key for the owned patient, not page HTML', async () => {
    // Hold the page's own POST (unchanged) until its body is checked, so a
    // failure of the conversion is reported by its own step below.
    let release;
    held = new Promise(resolve => { release = resolve; });
    // Await the registration so the route is active before the click can fire the POST.
    await chooser.route('**/messenger/PreviewChartItem', route => release(route), { times: 1 });
    await preview.click();
  });

  let route;
  await s.step('previewing sends nothing and links nothing to the patient', async () => {
    // Bounded: a preview whose handler never posts the captured HTML must fail
    // here with that defect, not hang until the suite's per-script timeout.
    let timer;
    route = await Promise.race([held, new Promise(resolve => { timer = setTimeout(resolve, TIMEOUT, null); })]);
    clearTimeout(timer);
    h.assert(route, 'The preview never posted to messenger/PreviewChartItem');
    const body = new URLSearchParams(route.request().postData() || '');
    h.assert(body.get('previewItem') === 'demographic',
      'The preview did not ask messenger/PreviewChartItem for the Demographic information item');
    h.assert(body.get('demographic_no') === s.patient, 'The preview asked for another patient');
    h.assert(!body.has('srcText'), 'The preview still posts page HTML (srcText) to messenger/PreviewChartItem');
    h.assert(persisted() === '0', 'Previewing an attachment persisted a message or patient link');
  });

  let text;
  let layout;
  await s.step('the preview answers with a complete PDF carrying the patient and persists nothing', async () => {
    // Fetched through the held route: a PDF frame navigation has no readable body in
    // Chromium (the response seen by the page is the built-in viewer's wrapper HTML).
    const response = await route.fetch();
    const bytes = await response.body();
    await route.fulfill({ response });
    // Re-checked once the conversion request has completed, so a write made by
    // the conversion itself is caught too.
    h.assert(persisted() === '0', 'The preview conversion (messenger/PreviewChartItem) persisted a message or patient link');
    // A front-door WAF that refuses the preview POST leaves the clinician with no preview.
    h.assert(response.status() === 200, `messenger/PreviewChartItem answered HTTP ${response.status()} instead of the preview PDF`);
    assertIsPdf({ label: 'Demographic information preview' }, response.status(), response.headers()['content-type'] || '', bytes);
    text = pdfText(bytes);
    layout = pdfText(bytes, true);
    h.assert(compact(text).includes(compact(`${s.marker},`)) && text.includes('Workflow'),
      'The preview PDF does not carry the owned patient\'s name');
    h.assert(text.includes(city) && text.includes('K1A0B1'), 'The preview PDF does not carry the patient\'s city and postal code');
  });

  await s.step('the PDF prints the nurse, the resident and the enrolment date under their own headings (#6919)', async () => {
    // Read with -layout: each label row of the page is one line, so a value is read beside its
    // heading. OSCAR 19 printed the resident under Nurse, the nurse under Resident and the health
    // card renewal date as the Enrolment Date.
    const lines = layout.split('\n');
    const lineWith = heading => {
      const found = lines.filter(line => line.includes(heading));
      h.assert(found.length === 1, `The patient-information PDF has ${found.length} lines headed "${heading}" instead of one`);
      return found[0];
    };
    const nurseLine = lineWith('Nurse:');
    h.assert(nurseLine.includes(nurseName) && !nurseLine.includes(residentName),
      `The patient-information PDF does not print the patient's nurse under Nurse: "${nurseLine.trim()}"`);
    const residentLine = lineWith('Resident:');
    h.assert(residentLine.includes(residentName) && !residentLine.includes(nurseName),
      `The patient-information PDF does not print the patient's resident under Resident: "${residentLine.trim()}"`);
    const enrolmentLine = lineWith('Enrolment Date:');
    h.assert(/2019\s+03\s+14/.test(enrolmentLine) && !/2031\s+11\s+27/.test(enrolmentLine),
      `The patient-information PDF does not print the roster date as the Enrolment Date: "${enrolmentLine.trim()}"`);
  });

  // After the content facts on purpose: an encoding regression must not hide them.
  await s.step('the PDF reproduces the patient\'s address literally', async () => {
    h.assert(compact(text).includes(compact(address)),
      'The patient-information PDF lost markup-like characters of the address: DemographicPdfLabel no longer encodes patient fields');
  });

  // Next to last: it moves the owned patient's date of birth, which the steps above print, to two months ago.
  await s.step('a patient under one still shows and posts an age of 0 on both label pages', async () => {
    s.sql.execute(`UPDATE demographic SET year_of_birth=DATE_FORMAT(CURDATE() - INTERVAL 2 MONTH,'%Y'),
        month_of_birth=DATE_FORMAT(CURDATE() - INTERVAL 2 MONTH,'%m'),
        date_of_birth=DATE_FORMAT(CURDATE() - INTERVAL 2 MONTH,'%d')
      WHERE demographic_no=${s.patient} AND last_name=${h.sqlString(s.marker)}`);
    h.assert(s.sql.value(`SELECT COUNT(*) FROM demographic WHERE demographic_no=${s.patient}
      AND year_of_birth=DATE_FORMAT(CURDATE() - INTERVAL 2 MONTH,'%Y')`) === '1',
    'The owned patient\'s date of birth was not moved to two months ago');
    const summary = await labelPage('DemographicPdfLabel');
    h.assert(summary.status() === 200, `The summary label answered HTTP ${summary.status()} for a patient under one`);
    const summaryBody = await summary.text();
    h.assert(/\b0 years/.test(summaryBody) && /<b>Age: <\/b>\s*0\s*</.test(summaryBody),
      'The summary label does not show an age of 0 for a patient under one');
    const setting = await labelPage('ViewDemographicLabelPrintSetting');
    h.assert(setting.status() === 200, `The label print page answered HTTP ${setting.status()} for a patient under one`);
    const settingBody = await setting.text();
    h.assert(postedAge(settingBody) === '0' && labelFiveAge(settingBody) === '0',
      'The label print page does not show and post an age of 0 for a patient under one');
  });

  // Last: it removes the owned patient's date of birth.
  await s.step('a patient saved without a date of birth still gets the summary label and the label print page, '
    + 'with no age (#6919)', async () => {
    s.sql.execute(`UPDATE demographic SET year_of_birth=NULL,month_of_birth=NULL,date_of_birth=NULL
      WHERE demographic_no=${s.patient} AND last_name=${h.sqlString(s.marker)}`);
    h.assert(s.sql.value(`SELECT COUNT(*) FROM demographic WHERE demographic_no=${s.patient}
      AND year_of_birth IS NULL AND month_of_birth IS NULL AND date_of_birth IS NULL`) === '1',
    'The owned patient\'s date of birth was not removed');
    // The pages a clinician reaches from the Master Record's Print Label item and through the
    // Demographic information attachment; both failed with HTTP 500 for such a patient.
    const bodies = {};
    for (const [label, route] of [['the summary label (demographic/DemographicPdfLabel)', 'DemographicPdfLabel'],
      ['the label print page (demographic/ViewDemographicLabelPrintSetting)', 'ViewDemographicLabelPrintSetting']]) {
      const response = await labelPage(route);
      h.assert(response.status() === 200, `${label} answered HTTP ${response.status()} for a patient without a date of birth`);
      const body = await response.text();
      // The name is printed after the birth date is read, so a page cut short by a late failure
      // is caught too.
      h.assert(body.includes(s.marker), `${label} does not show the patient without a date of birth`);
      bodies[route] = body;
    }
    // Neither page reads the missing date as an age of 0: the summary shows no age, and the
    // label print page posts none to the labels it prints.
    h.assert(!/\d\s*years/.test(bodies.DemographicPdfLabel) && /<b>Age: <\/b>\s*<\/td>/.test(bodies.DemographicPdfLabel),
      'The summary label shows an age for a patient without a date of birth');
    h.assert(postedAge(bodies.ViewDemographicLabelPrintSetting) === '',
      'The label print page posts an age for a patient without a date of birth');
    h.assert(labelFiveAge(bodies.ViewDemographicLabelPrintSetting) === '',
      'The Label 5 preview shows an age for a patient without a date of birth');
  });
}

if (require.main === module) runWorkflow('demographic-relations-pdf-labels', workflow);
module.exports = { workflow };
