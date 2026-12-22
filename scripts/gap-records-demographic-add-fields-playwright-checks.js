#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Add a patient with every section filled, and the guards on the way in (gap-records, §2.4).
 * User path: Schedule ▸ Search ▸ a no-match search ▸ Create Demographic (demographic/DemographicAdd) ▸
 * fill identity, contact, health-card, roster, status and provider fields ▸ Add Record
 * (DemographicAddRecord) ▸ Go to record. Then Search ▸ Create Demographic again for the guards.
 * Asserts: an empty submit and a health number failing the Ontario mod-10 check are refused with nothing
 * stored; Add Record writes the demographic row (names, title, languages, addresses, phones, email, DOB,
 * sex, HIN/version/type, roster status+date+enrolled-to, chart, patient status, MRP, referral doctor),
 * the demographicExt keys (cell, phone extensions, comment, aboriginal, PHU), the demographiccust
 * nurse/resident, one archive row, no program admission (Programs retired in #7199) and one "add" audit row; the new Master Record
 * shows what was typed; the duplicate-name confirmation, when dismissed, stores nothing; a second patient
 * with the same health number is refused ("duplicate") and stores nothing. Optional dates start and persist blank;
 * typed Effective / Renewal / Joined / End dates and a calendar-picked Rostered date reach the database;
 * clearing an entered date removes its hidden parts, and rostering without a date is still refused.
 * Fixtures: patients carrying the run marker surname and one unused synthetic Ontario HIN. Cleanup removes
 * every row of those patients (not the append-only audit log) and asserts none remain.
 */
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { freshOntarioHin, removeMarkedPatients } = require('./lib/gap-records-fixtures');
const { track } = require('./patient-swipe-card-search-playwright-checks');

const TIMEOUT = 30000;

/** Schedule ▸ Search ▸ no-match search ▸ Create Demographic; resolves to the add-form popup. */
async function openAddForm(s, term) {
  const search = await ui.clickOpensPopup(s.schedule, s.schedule.locator('#search a, a:has-text("Search")').first(),
    { context: s.context, recorder: s.recorder, label: 'add-search', timeout: TIMEOUT });
  await search.locator('#keyword, input[name="keyword"]').first().fill(term);
  await search.locator("input[type='submit']").first().click();
  await search.waitForLoadState('networkidle').catch(() => {});
  await search.locator("form[action$='/demographic/ViewDemographicAddARecordHtm'] button[type='submit']").first().click();
  await search.locator('form[name="adddemographic"]').waitFor({ timeout: TIMEOUT });
  return search;
}

async function workflow(s) {
  const checkScripts = await require('./lib/master-record-scripts').monitorRecordScripts(s.context);
  const { sql, marker, config } = s;
  const hin = freshOntarioHin(sql);
  s.cleanup(() => removeMarkedPatients(sql, marker));
  const row = `demographic WHERE last_name=${h.sqlString(marker)}`;
  const provider = s.provider;
  const typed = {
    first: 'Added', middle: 'Midname', used: 'Addy', address: '1 Fixture Way', city: 'Testville', postal: 'K1A0B1',
    resAddress: '2 Residence Rd', resCity: 'Homeville', resPostal: 'M5V2T6', phone: '613-555-0101', ext: '123', work: '613-555-0102',
    wext: '45', cell: '613-555-0103', comment: `call after 5 ${marker}`, email: `${marker.toLowerCase()}@example.invalid`,
    dob: '1985-07-09', chart: `PW${marker.slice(-8)}`, doc: 'FAKE-Referrer', ohip: '123456',
  };
  let add;

  await s.step('the add form is reached from Search ▸ Create Demographic and refuses an empty submit', async () => {
    add = await openAddForm(s, marker);
    await checkScripts(add);
    const url = add.url();
    for (const name of ['roster_date', 'date_joined', 'end_date', 'hc_renew_date', 'eff_date']) {
      h.assert(await add.locator(`input[name="${name}"]`).inputValue() === '', `${name} unexpectedly defaults to a date`);
    }
    await add.locator('input[type="submit"][value="Add Record"]').first().click();
    await add.waitForTimeout(500);
    h.assert(add.url() === url && await add.locator('form[name="adddemographic"] :invalid').count() > 0,
      'An empty form was submitted instead of being refused by the required-field validation');
    h.assert(sql.value(`SELECT COUNT(*) FROM ${row}`) === '0', 'A refused submit stored a patient');
  });

  await s.step('a health number failing the Ontario check digit is refused with an alert and stores nothing', async () => {
    const form = add.locator('form[name="adddemographic"]');
    await form.locator('input[name="last_name"]').fill(marker);
    await form.locator('input[name="first_name"]').fill(typed.first);
    await form.locator('select[name="sex"]').selectOption('F');
    await form.locator('input[name="inputDOB"]').fill(typed.dob);
    await form.locator('input[name="postal"]').fill(typed.postal);
    await form.locator('input[name="hin"]').fill(hin.slice(0, 9) + String((Number(hin[9]) + 1) % 10));
    const url = add.url();
    const dialogs = await h.withExpectedDialogs(add,
      () => add.locator('input[type="submit"][value="Add Record"]').first().click(), { accept: true });
    h.assert(dialogs.length === 1 && dialogs[0].type === 'alert', 'A bad health number must raise exactly one alert');
    h.assert(add.url() === url && sql.value(`SELECT COUNT(*) FROM ${row}`) === '0', 'A bad health number was stored');
  });

  await s.step('an unavailable duplicate check keeps the completed draft for a retry', async () => {
    const form = add.locator('form[name="adddemographic"]');
    await form.locator('input[name="hin"]').fill(hin);
    const target = /\/demographicSupport(?:\?|$)/;
    let requests = 0;
    const unavailable = route => {
      if (!route.request().postData()?.includes('checkForDuplicates')) return route.fallback();
      requests++;
      return route.fulfill({ json: {} });
    };
    await add.route(target, unavailable);
    try {
      const dialogs = await h.withExpectedDialogs(add,
        () => form.locator('input[type="submit"][value="Add Record"]').first().click(), { accept: true });
      h.assert(requests === 1 && dialogs.length === 1 && dialogs[0].type === 'alert',
        'A missing duplicate result must stop submission and explain the failure');
      // Registration uppercases both name fields on blur before checking for duplicates.
      for (const [name, expected] of Object.entries({
        last_name: marker.toUpperCase(), first_name: typed.first.toUpperCase(), sex: 'F',
        inputDOB: typed.dob, hin, postal: typed.postal,
      })) {
        h.assert(await form.locator(`[name="${name}"]`).inputValue() === expected,
          `The failed duplicate check changed the draft field ${name}`);
      }
      h.assert(sql.value(`SELECT COUNT(*) FROM ${row}`) === '0', 'A failed duplicate check wrote a patient');
    } finally {
      await add.unroute(target, unavailable);
    }
  });

  await s.step('Add Record stores every section: demographic, extension keys, custom staff, archive, no admission, audit', async () => {
    const form = add.locator('form[name="adddemographic"]');
    await form.locator('input[name="hin"]').fill(hin);
    await form.locator('input[name="ver"]').fill('AB');
    await form.locator('input[name="middleNames"]').fill(typed.middle);
    await form.locator('input[name="nameUsed"]').fill(typed.used);
    await form.locator('select[name="title"]').selectOption('MS');
    await form.locator('select[name="official_lang"]').selectOption('French');
    await form.locator('select[name="spoken_lang"]').selectOption('Afar');
    await form.locator('input[name="address"]').fill(typed.address);
    await form.locator('input[name="city"]').fill(typed.city);
    await form.locator('input[name="residentialAddress"]').fill(typed.resAddress);
    await form.locator('input[name="residentialCity"]').fill(typed.resCity);
    await form.locator('input[name="residentialPostal"]').fill(typed.resPostal);
    await form.locator('input[name="phone"]').fill(typed.phone);
    await form.locator('input[name="hPhoneExt"]').fill(typed.ext);
    await form.locator('input[name="phone2"]').fill(typed.work);
    await form.locator('input[name="wPhoneExt"]').fill(typed.wext);
    await form.locator('input[name="demo_cell"]').fill(typed.cell);
    await form.locator('textarea[name="phoneComment"]').fill(typed.comment);
    await form.locator('select[name="newsletter"]').selectOption('Paper');
    await form.locator('select[name="aboriginal"]').selectOption('No');
    await form.locator('input[name="email"]').fill(typed.email);
    await form.locator('select[name="staff"]').selectOption(provider);
    await form.locator('select[name="cust2"]').selectOption(provider);
    await form.locator('input[name="r_doctor"]').fill(typed.doc);
    await form.locator('input[name="r_doctor_ohip"]').fill(typed.ohip);
    await form.locator('select[name="roster_status"]').selectOption('FS');
    await form.locator('select[name="roster_enrolled_to"]').selectOption(provider);
    // A PHU from the install's own lookup list (the first real option, whichever the default preselects not being chosen).
    const phus = await form.locator('select[name="PHU"] option').evaluateAll(options => options.map(option => option.value).filter(Boolean));
    h.assert(phus.length > 0, 'The add form offers no Public Health Unit to choose from');
    const phu = phus[phus.length - 1];
    await form.locator('select[name="PHU"]').selectOption(phu);
    await form.locator('input[name="chart_no"]').fill(typed.chart);
    await form.locator('select[name="patient_status"]').selectOption('IN');
    await add.locator('input[type="submit"][value="Add Record"]').first().click();
    await add.getByText(/Successful Addition of a Demographic Record/i).waitFor({ timeout: TIMEOUT });
    await expectValue(sql, `SELECT COUNT(*) FROM ${row}`, '1', 'Add Record did not store exactly one patient');
    const [d] = sql.rows(`SELECT first_name, middleNames, title, official_lang, spoken_lang, address, city, province, postal,
      residentialAddress, residentialCity, residentialPostal, phone, phone2, email, year_of_birth, month_of_birth, date_of_birth,
      sex, hin, ver, hc_type, roster_status, chart_no, patient_status, provider_no,
      newsletter, family_doctor FROM ${row}`);
    // The form upper-cases first and middle names (upCaseCtrl), by design.
    const want = [typed.first.toUpperCase(), typed.middle.toUpperCase(), 'MS', 'French', 'Afar', typed.address, typed.city, 'CA-ON', typed.postal,
      typed.resAddress, typed.resCity, typed.resPostal, '+16135550101', '+16135550102', typed.email, '1985', '07', '09',
      'F', hin, 'AB', 'ON', 'FS', typed.chart, 'IN', provider, 'Paper'];
    const names = ['first_name', 'middleNames', 'title', 'official_lang', 'spoken_lang', 'address', 'city', 'province', 'postal',
      'residentialAddress', 'residentialCity', 'residentialPostal', 'phone', 'phone2', 'email', 'year_of_birth', 'month_of_birth',
      'date_of_birth', 'sex', 'hin', 'ver', 'hc_type', 'roster_status', 'chart_no',
      'patient_status', 'provider_no', 'newsletter'];
    const wrong = names.filter((name, index) => d[index] !== want[index]);
    h.assert(wrong.length === 0, `Typed fields missing from the stored patient: ${wrong.map(n => n + '=' + d[names.indexOf(n)]).join(', ')}`);
    h.assert(d[27].includes(`<rd>${typed.doc}</rd>`) && d[27].includes(`<rdohip>${typed.ohip}</rdohip>`),
      'The referral doctor and OHIP number were not stored');
    const id = sql.value(`SELECT demographic_no FROM ${row}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM demographic WHERE demographic_no=${id}
      AND date_joined IS NULL AND end_date IS NULL AND eff_date IS NULL AND hc_renew_date IS NULL AND roster_date IS NULL`) === '1',
      'An untouched optional date was silently stored');
    const ext = Object.fromEntries(sql.rows(`SELECT key_val, value FROM demographicExt WHERE demographic_no=${id}`));
    h.assert(ext.demo_cell === '+16135550103' && ext.hPhoneExt === typed.ext && ext.wPhoneExt === typed.wext
      && ext.phoneComment === typed.comment && ext.aboriginal === 'No', 'The extension keys (cell, extensions, comment, aboriginal) were not stored');
    h.assert(sql.value(`SELECT roster_enrolled_to FROM demographic WHERE demographic_no=${id}`) === provider,
      'The roster "enrolled to" provider was not stored');
    h.assert(ext.PHU === phu, 'The chosen Public Health Unit was not stored');
    h.assert(sql.value(`SELECT cust2 FROM demographiccust WHERE demographic_no=${id}`) === provider,
      'The resident staff selection was not stored');
    h.assert(sql.value(`SELECT COUNT(*) FROM demographicArchive WHERE demographic_no=${id}`) === '1',
      'The new patient was not archived exactly once');
    // Programs are retired (#7199): registering a patient no longer admits it to one.
    h.assert(sql.value(`SELECT COUNT(*) FROM admission WHERE client_id=${id}`) === '0',
      'Add Record still wrote a program admission for the new patient');
    // The new patient's own row: a provider-wide count is polluted by concurrent checks adding patients as the same login.
    await expectValue(sql, `SELECT COUNT(*) FROM log WHERE action='add' AND content='demographic' AND provider_no=${h.sqlString(provider)}
      AND (contentId=${h.sqlString(String(id))} OR demographic_no=${id})`, '1', 'The add was not audited');
  });

  await s.step('Go to record opens the new Master Record showing what was typed', async () => {
    const link = add.getByRole('link', { name: /Go to record/i }).first();
    await link.click();
    await add.locator('#editBtn').waitFor({ timeout: TIMEOUT });
    const text = (await add.locator('body').innerText()).toLowerCase();
    for (const value of [marker, typed.first, typed.address, typed.city, typed.email, typed.chart]) {
      h.assert(text.includes(value.toLowerCase()), 'The Master Record of the new patient does not show a field that was typed into the add form');
    }
    await add.close();
  });

  await s.step('the duplicate-name confirmation, when dismissed, stores no second patient', async () => {
    add = await openAddForm(s, marker);
    const form = add.locator('form[name="adddemographic"]');
    await form.locator('input[name="last_name"]').fill(marker);
    await form.locator('input[name="first_name"]').fill(typed.first);
    await form.locator('select[name="sex"]').selectOption('F');
    await form.locator('input[name="inputDOB"]').fill('1990-02-03');
    await form.locator('input[name="postal"]').fill(typed.postal);
    const dialogs = await h.withExpectedDialogs(add,
      () => add.locator('input[type="submit"][value="Add Record"]').first().click(), { accept: false });
    h.assert(dialogs.length === 1 && dialogs[0].type === 'confirm', 'A patient with the same name must raise the duplicate confirmation');
    await add.waitForTimeout(500);
    h.assert(sql.value(`SELECT COUNT(*) FROM ${row}`) === '1', 'Dismissing the duplicate confirmation still stored a second patient');
  });

  await s.step('a second patient with the same health number is refused and stores nothing', async () => {
    const form = add.locator('form[name="adddemographic"]');
    await form.locator('input[name="first_name"]').fill('Other');
    await form.locator('input[name="hin"]').fill(hin);
    await form.locator('input[name="ver"]').fill('AB');
    await add.locator('input[type="submit"][value="Add Record"]').first().click();
    await add.waitForLoadState('networkidle').catch(() => {});
    const text = await add.locator('body').innerText();
    h.assert(!/Successful Addition of a Demographic Record/i.test(text) && /duplicate|already/i.test(text),
      'A health number already held by another patient was not refused as a duplicate');
    h.assert(sql.value(`SELECT COUNT(*) FROM ${row}`) === '1', 'A duplicate health number stored a second patient');
    await add.close();
  });

  await s.step('typed and calendar-picked dates persist, clearing a date stays blank, and rostering requires a date', async () => {
    const problems = [];
    add = await openAddForm(s, marker);
    let form = add.locator('form[name="adddemographic"]');
    const fill = async (name, value) => {
      const box = form.locator(`input[name="${name}"]`);
      await box.click(); await box.press('Control+a');
      if (value) await box.pressSequentially(value); else await box.fill('');
      await box.press('Tab');
      const visible = await box.inputValue();
      const submittedParts = await Promise.all(['year', 'month', 'date'].map(part =>
        form.locator(`input[name="${name}_${part}"]`).inputValue()));
      h.assert(visible === value && submittedParts.join('-') === (value || '--'),
        `${name} did not retain the typed date: visible=${visible}, submitted=${submittedParts.join('-')}`);
    };
    await form.locator('input[name="last_name"]').fill(marker);
    await form.locator('input[name="first_name"]').fill('Dates');
    await form.locator('select[name="sex"]').selectOption('M');
    await form.locator('input[name="inputDOB"]').fill('1991-04-05');
    await form.locator('input[name="postal"]').fill(typed.postal);
    await fill('eff_date', '2024-01-02');
    await fill('hc_renew_date', '2027-01-02');
    await fill('date_joined', '2024-02-03');
    await fill('end_date', '2028-04-06');
    await fill('end_date', '');
    await h.withExpectedDialogs(add, () => add.locator('input[type="submit"][value="Add Record"]').first().click(), { accept: true });
    await add.getByText(/Successful Addition of a Demographic Record/i).waitFor({ timeout: TIMEOUT });
    const [dates] = sql.rows(`SELECT IFNULL(DATE(eff_date),''), IFNULL(DATE(hc_renew_date),''), IFNULL(DATE(date_joined),''), end_date IS NULL
      FROM ${row} AND first_name='Dates'`);
    if (dates[0] !== '2024-01-02') problems.push('Effective Date');
    if (dates[1] !== '2027-01-02') problems.push('Renewal Date');
    if (dates[2] !== '2024-02-03') problems.push('Date Joined');
    if (dates[3] !== '1') problems.push('End Date (stored after it was cleared)');
    await add.close();
    add = await openAddForm(s, marker);
    form = add.locator('form[name="adddemographic"]');
    await form.locator('input[name="last_name"]').fill(marker);
    await form.locator('input[name="first_name"]').fill('Rostered');
    await form.locator('select[name="sex"]').selectOption('F');
    await form.locator('input[name="inputDOB"]').fill('1992-05-06');
    await form.locator('input[name="postal"]').fill(typed.postal);
    await form.locator('select[name="roster_status"]').selectOption('RO');
    await form.locator('select[name="roster_enrolled_to"]').selectOption(provider);
    const missingDateDialogs = await h.withExpectedDialogs(add,
      () => add.locator('input[type="submit"][value="Add Record"]').first().click(), { accept: true });
    h.assert(missingDateDialogs.length === 1 && /valid Date Rostered/.test(missingDateDialogs[0].text),
      'Rostering without a date must be refused');
    h.assert(sql.value(`SELECT COUNT(*) FROM ${row} AND first_name='Rostered'`) === '0',
      'Missing roster date still stored a patient');
    await fill('roster_date', '2024-03-05');
    // The Flatpickr adapter hides the legacy icon; the visible date input opens its picker.
    await form.locator('input[name="roster_date"]').click();
    await add.locator('.flatpickr-calendar.open .flatpickr-day:not(.prevMonthDay):not(.nextMonthDay)')
      .filter({ hasText: /^6$/ }).click();
    h.assert(await form.locator('input[name="roster_date"]').inputValue() === '2024-03-06',
      'The calendar did not select the expected roster date');
    await fill('end_date', '2028-04-06');
    const dialogs = await h.withExpectedDialogs(add,
      () => add.locator('input[type="submit"][value="Add Record"]').first().click(), { accept: true });
    if (dialogs.length) problems.push(`rostering a new patient (Add Record said: "${dialogs[0].text}")`);
    else {
      await add.getByText(/Successful Addition of a Demographic Record/i).waitFor({ timeout: TIMEOUT });
      if (sql.value(`SELECT IFNULL(DATE(roster_date),'') FROM ${row} AND first_name='Rostered'`) !== '2024-03-06') problems.push('Date Rostered');
      if (sql.value(`SELECT IFNULL(DATE(end_date),'') FROM ${row} AND first_name='Rostered'`) !== '2028-04-06') problems.push('End Date');
      if (sql.value(`SELECT roster_enrolled_to FROM ${row} AND first_name='Rostered'`) !== provider) problems.push('Roster enrolled provider');
    }
    await add.close();
    h.assert(problems.length === 0, `Typed dates were lost or refused: ${problems.join('; ')} (the date boxes do not fill their hidden year/month/day parts)`);
  });
  await s.step('Swipe Card fills the visible dates and Add Record saves the confirmed card', async () => {
    const last = marker + 'C';
    const card = { hin: freshOntarioHin(sql), last, first: 'A', sex: '2', dob: '19820402',
      version: 'AB', expiry: '3012', issued: '250115' };
    s.cleanup(() => removeMarkedPatients(sql, last));
    add = await openAddForm(s, last);
    const swipe = await s.popup(add, add.locator('#btnSwipeCard'), 'registration-card');
    await swipe.locator('input[name="magneticStripe"]').fill(track(card.hin, card));
    await ui.clickAndAwaitReload(swipe, swipe.getByRole('button', { name: 'Validate' }), { label: 'Validate card' });
    h.assert(await swipe.locator('input[name="hin"]').inputValue() === card.hin, 'The validated card changed');
    h.assert(await swipe.getByRole('textbox', { name: '', exact: true }).count() === 0,
      'A card field has no accessible name');
    await Promise.all([
      swipe.waitForEvent('close', { timeout: TIMEOUT }),
      swipe.getByRole('button', { name: 'Confirm' }).click({ noWaitAfter: true }).catch(error => {
        // Chromium can acknowledge window.close() before it acknowledges the click.
        if (!/Target page, context or browser has been closed/.test(error.message)) throw error;
      }),
    ]);
    for (const [name, value] of Object.entries({ inputDOB: '1982-04-02', eff_date: '2025-01-15',
      hc_renew_date: '2030-12-02', first_name: card.first, hin: card.hin, ver: card.version, sex: 'F' })) {
      h.assert(await add.locator(`#adddemographic [name="${name}"]`).inputValue() === value,
        `The confirmed swipe did not fill ${name}`);
    }
    await add.locator('#adddemographic input[name="postal"]').fill(typed.postal);
    await add.locator('#btnAddRecord').click();
    await add.getByText(/Successful Addition of a Demographic Record/i).waitFor({ timeout: TIMEOUT });
    await expectValue(sql, `SELECT CONCAT_WS('|',first_name,sex,hin,ver,year_of_birth,month_of_birth,date_of_birth,
      DATE(eff_date),DATE(hc_renew_date)) FROM demographic WHERE last_name=${h.sqlString(last)}`,
      `${card.first}|F|${card.hin}|${card.version}|1982|04|02|2025-01-15|2030-12-02`, 'The registration lost card fields on save');
    await add.close();
  });
}

module.exports = { workflow };
if (require.main === module) runWorkflow('gap-records-demographic-add-fields', workflow, { openPatient: false });
