#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */

/*
 * Ontario hospital (shortcut) billing, driven through its real opener (#5055).
 * User path: Master Record ▸ Billing ▸ Hospital Billing (popup, billingShortcutPg1View) ▸ service
 * date from the calendar, service code, dx, admission date ▸ Next (BillingShortcutPg2Save, the
 * Confirmation page) ▸ Back to Edit / Save / Save and Back.
 * Asserted: the Master Record offers the link for this patient on an Ontario install; it opens page 1
 * for that patient with a CSRF token in its form; the calendar writes the picked service date into
 * the read-only date box; Next shows the Confirmation with the schedule fee and writes nothing; Back
 * to Edit returns to page 1 with the entries kept; a GET to the save route is 405 and writes nothing;
 * Save asks once, writes exactly one claim for the patient (header: billing date, provider,
 * appointment 0, hospital visit type, admission date, total; item: service code, fee, unit, dx,
 * service date) and closes the window; page 1 reopened lists that claim in the patient's history;
 * Save and Back writes a second claim and returns the window to page 1 for the same patient; a
 * French (fr-CA) browser's page 1 shows a translated Next that still posts "Next", so its bill is
 * priced and saved; in America/Toronto, America/Vancouver and UTC the service days 4 and 7 December
 * 2026 survive two returns from the Confirmation, each followed by an unchanged open and close of the
 * calendar, where each return used to move them back one day (#7299); a third day added after the
 * second return is listed with them by the review, which charges each day that day's own fees and
 * totals the bill (#7283), stored as one claim per day at those same charges and shown by page 1's
 * history (a FAKE code whose rate changes on 1 November and 5 December, billed beside A007A); the same
 * holds in Toronto for 31 October and 2 November, either side of the end of daylight time, with 1
 * November itself added, and for 7 then 4 December picked in that order, with 5 December, the day the
 * rate changes, added. A code with no fee on one of the chosen days (a FAKE code whose first fee is
 * from 5 December) is named with that day by the Confirmation, which then offers Back to Edit alone,
 * and a Save replayed past it is refused and writes nothing (#7300); with that day moved to 5 December
 * and a FAKE 0.00 code typed in lower case in row 4 below a blank row 3, Save stores every code on
 * each claim at its own day's fee, as the review charged it. Codes ticked in page 1's grid, which
 * page 1 posts with today's fee, are charged each day's own fee too: on 7 then 4 December, the review
 * names a ticked code with no fee on the 4th and one whose fee ends on the 6th on the 7th, offers
 * Back to Edit alone, and once both are unticked Save stores the ticked code on each claim at that
 * day's fee. A code stored with a blank fee, and a private bill's unit count that is not a number, are
 * named by the review, which offers Back to Edit alone. A percentage code ticked in the grid is named
 * by the review in Cal.% mode Only Above, the mode page 1 opens in, which offers Back to Edit alone;
 * in mode All, Save stores it at its percentage of every fee code on the bill. Page 1 posts nothing
 * for a future second service date beside an admission date, a dx code that is not a number, or a
 * referral number that is not six digits, and posts once they are put right.
 * Before #5055 the Master Record had no Hospital Billing link (#654 removed it), so this check failed
 * at its first step; the service-date calendar then threw on open ("Maximum call stack size
 * exceeded"), Save reopened page 1 instead of closing, and a translated Next posted its label, which
 * the service never priced or saved. Before #7283 the review charged every day the first day's fees.
 * Before #7300 a code with no fee on a day was left off that day's claim without a word; until the
 * same change the service also stopped reading codes at the first blank row. Until the grid's codes
 * were priced by day, a ticked code was billed every day at the fee page 1 read today, even before its
 * first fee or after its fee ended, and the blank fee and the unit that is not a number failed the
 * review with an error page. As in OSCAR 19, a ticked percentage code in mode Only Above was priced at
 * 0.00 and saved worth nothing, and page 1 read only rows 1 to 3 in capitals and checked only the
 * first date it came to, the admission date when there was one, so its later dates, dx and referral
 * checks were never reached.
 * Fixtures: runWorkflow FAKE- patient (Ontario, the login's provider as MRP), and six FAKE fee codes
 * (unused Q###Q codes described by the run's marker: one with three dated rates, one whose only rate
 * starts on 5 December, one at 0.00, one whose fee ends on 6 December, one with a blank fee, one a
 * premium of 50%), four of them added to the grid of the billing form page 1 opens with. Every claim
 * row written for that patient, the codes' rates and their grid rows are removed and re-checked in
 * cleanup. Implements coverage-plan billing-shortcut.
 */

const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { openMasterRecord } = require('./master-record-tabs-playwright-checks');

const CODE = 'A007A';
const DX = '250';
const PAGE1 = /\/billing\/CA\/ON\/billingShortcutPg1View/;
const SAVE_ROUTE = /\/billing\/CA\/ON\/BillingShortcutPg2Save/;
/** The label a window carries while its Save closes it (see h.excuseAbandonedScriptLoads). */
const CLOSING_WINDOW = 'hospital-billing-closing';

function isoDay(date) {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
}

/** Page 1's service-date calendar, as a clinician uses it: open, pick today, click away. */
async function pickServiceDate(page) {
  await page.locator('#trigger').click();
  const calendar = page.locator('.flatpickr-calendar.open');
  await calendar.waitFor({ state: 'visible' });
  await calendar.locator('.flatpickr-day.today').click();
  // Multiple-date mode stays open after a pick; the page copies the dates when it closes.
  await page.locator('form[name="titlesearch"] b').first().click();
  await calendar.waitFor({ state: 'hidden' });
}

const MONTHS = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September',
  'October', 'November', 'December'];

/**
 * Open page 1's service-date calendar, page to each YYYY-MM-DD day in `deselect` and clear it if it is
 * selected, then to each day in `days` and select it unless it is selected already, then click away,
 * which is when the page copies the selection into its date box, in the order the days were
 * selected. With no days it opens and closes the calendar without changing anything.
 */
async function selectServiceDays(page, days, { deselect = [] } = {}) {
  await page.locator('#trigger').click();
  const calendar = page.locator('.flatpickr-calendar.open');
  await calendar.waitFor({ state: 'visible' });
  const MONTH_DAY = '.flatpickr-day:not(.prevMonthDay):not(.nextMonthDay)';
  const monthDays = calendar.locator(MONTH_DAY);
  const wanted = [...deselect.map(day => [day, false]), ...days.map(day => [day, true])];
  for (const [day, selected] of wanted) {
    const [year, month, date] = day.split('-').map(Number);
    for (let distance = Infinity; ;) {
      // A day's label reads "December 1, 2026" (Flatpickr's ariaDateFormat "F j, Y").
      const [shownMonth, , shownYear] = (await monthDays.first().getAttribute('aria-label')).split(/[ ,]+/);
      const offset = (year - Number(shownYear)) * 12 + (month - 1 - MONTHS.indexOf(shownMonth));
      if (offset === 0) break;
      // The days are fixed, so the distance grows with the run date; each click must shorten it.
      h.assert(Math.abs(offset) < distance, `The calendar's month buttons do not move towards ${day}`);
      distance = Math.abs(offset);
      await calendar.locator(offset < 0 ? '.flatpickr-prev-month' : '.flatpickr-next-month').click();
    }
    const cell = calendar.locator(`${MONTH_DAY}[aria-label="${MONTHS[month - 1]} ${date}, ${year}"]`);
    if (/\bselected\b/.test(await cell.getAttribute('class')) !== selected) await cell.click();
  }
  await page.locator('form[name="titlesearch"] b').first().click();
  await calendar.waitFor({ state: 'hidden' });
}

/** The days in page 1's service-date box, in its order. */
async function boxDays(page) {
  return (await page.locator('textarea[name="billDate"]').inputValue()).split('\n').map(day => day.trim()).filter(Boolean);
}

/** The days the Confirmation page lists under Service Date. */
async function reviewDays(page) {
  const cell = page.locator('b', { hasText: /^Service\s+Date$/ }).locator('xpath=ancestor::td[1]');
  return (await cell.innerText()).split('\n').map(line => line.trim()).filter(line => /^\d{4}-\d{2}-\d{2}$/.test(line));
}

const cents = amount => Math.round(Number(amount) * 100);

/**
 * What the Confirmation charges, in cents: `days` maps each day of a bill with several days to its
 * "Total for YYYY-MM-DD" line, and `total` is the bill's "Total for N claims" line, where `claims` is
 * that N (a bill with one day has a single "Total:" line instead, and no day lines).
 */
async function reviewCharges(page) {
  const text = await page.locator('body').innerText();
  const days = {};
  for (const [, day, amount] of text.matchAll(/Total for (\d{4}-\d{2}-\d{2}): (\d+\.\d{2})/g)) days[day] = cents(amount);
  const bill = /Total for (\d+) claims: (\d+\.\d{2})/.exec(text);
  const single = /(?:^|\n)\s*Total: (\d+\.\d{2})/.exec(text);
  if (bill) return { days, claims: Number(bill[1]), total: cents(bill[2]) };
  return { days, claims: single ? 1 : 0, total: single ? cents(single[1]) : null };
}

/** The values of the Confirmation's Back to Edit, Save and Save and Back buttons that it shows. */
async function confirmationButtons(page) {
  return page.locator('input[type="submit"][name="button"]').evaluateAll(all => all.map(button => button.value));
}

/** Fill page 1's bill and return the billing physician it will be sent with. */
async function fillBill(page, { admission, provider }) {
  await page.locator('input[name="serviceDate0"]').fill(CODE);
  await page.locator('input[name="serviceUnit0"]').fill('1');
  await page.locator('input[name="dxCode"]').fill(DX);
  await page.locator('input[name="xml_vdate"]').fill(admission);
  await page.keyboard.press('Escape');
  const select = page.locator('select[name="xml_provider"]');
  const options = await select.locator('option').evaluateAll(entries => entries.map(entry => entry.value));
  let physician = await select.inputValue();
  if (physician === '000000') {
    physician = options.includes(provider) ? provider : options.find(value => value !== '000000');
    h.assert(physician, 'No billing physician is offered on page 1');
    await select.selectOption(physician);
  }
  return { physician, offeredProvider: options.includes(provider) };
}

/**
 * Run `action` and wait for the page's next document. Not waitForURL: the Confirmation page is
 * already at the save route, and Back to Edit answers on that same URL, so the URL alone cannot
 * tell the new page from the old one.
 */
async function navigation(page, action, waitFor) {
  const loaded = page.waitForEvent('framenavigated', { predicate: frame => frame === page.mainFrame() });
  loaded.catch(() => {});
  await action();
  await loaded;
  await page.waitForLoadState('domcontentloaded');
  if (waitFor) await page.waitForURL(waitFor, { waitUntil: 'domcontentloaded' });
}

/** Press a Confirmation-page button, answer its confirm(), and wait for the page it loads. */
async function confirmButton(page, value, waitFor) {
  const dialogs = await h.withExpectedDialogs(page, async () => {
    await navigation(page, () => page.locator(`input[type="submit"][name="button"][value="${value}"]`).click(), waitFor);
  });
  h.assert(dialogs.length === 1 && dialogs[0].type === 'confirm' && dialogs[0].text === `Are you sure you want to ${value}?`,
    `${value} should ask "Are you sure you want to ${value}?" once; saw ${JSON.stringify(dialogs.map(d => d.text))}`);
}

const nextButton = page => page.locator('form[name="titlesearch"] [type="submit"][name="submit"]');

async function next(page) {
  await navigation(page, () => nextButton(page).click(), SAVE_ROUTE);
  await h.assertNotErrorPage(page, 'shortcut confirmation');
}

/**
 * Log in from a new browser context whose clock is in `timezoneId`, open the run's patient and its
 * Hospital Billing window. Every page of the context is wired under `label`; the caller closes the
 * returned context.
 */
async function openInZone(s, timezoneId, label) {
  const zone = await h.newContext(s.context.browser(), s.config, { timezoneId });
  try {
    zone.setDefaultTimeout(20000);
    zone.on('page', page => h.wireStrictPage(page, label, s.recorder));
    const schedule = await h.login(zone, s.config, s.recorder, { label: `login-${label}` });
    const { masterPage } = await openMasterRecord(zone, schedule, s.recorder, {
      searchTerm: s.marker, preferredDemographicNo: s.patient, timeout: 20000,
    });
    const page = await ui.clickOpensPopup(masterPage, masterPage.locator('#hospitalBillingLink'), {
      context: zone, recorder: s.recorder, label, timeout: 20000,
    });
    return { zone, masterPage, page };
  } catch (error) {
    await zone.close();
    throw error;
  }
}

async function workflow(s) {
  // Ontario-only (the manifest limits it to ON installs): elsewhere the link is correctly absent.
  const { sql, patient, provider, master, marker } = s;
  const q = h.sqlString;
  const fee = sql.value(`SELECT value FROM billingservice WHERE service_code=${q(CODE)} AND region='ON'
    AND billingservice_date<=CURDATE() ORDER BY billingservice_date DESC LIMIT 1`);
  if (!/^\d+\.\d{2}$/.test(fee) || Number(fee) <= 0) throw new h.SkipCheck(`${CODE} has no positive Ontario fee`);

  const claims = () => sql.rows(`SELECT id FROM billing_on_cheader1 WHERE demographic_no=${patient} ORDER BY id`).map(r => r[0]);
  const removeClaims = () => {
    const ids = claims();
    const hIds = ids.length ? ids.map(Number).join(',') : '0';
    sql.execute(`DELETE FROM billing_on_transaction WHERE ch1_id IN (${hIds});
      DELETE FROM billing_on_ext WHERE billing_no IN (${hIds});
      DELETE FROM billing_on_item WHERE ch1_id IN (${hIds});
      DELETE FROM billing_on_cheader1 WHERE id IN (${hIds}) AND demographic_no=${patient}`);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM billing_on_cheader1 WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM billing_on_item WHERE ch1_id IN (${hIds}))
      + (SELECT COUNT(*) FROM billing_on_ext WHERE billing_no IN (${hIds}))
      + (SELECT COUNT(*) FROM billing_on_transaction WHERE ch1_id IN (${hIds}))`) === '0',
    'The owned hospital-billing claim rows were not removed');
  };
  s.cleanup(removeClaims);

  const today = isoDay(new Date());
  const admission = isoDay(new Date(Date.now() - 2 * 24 * 3600 * 1000));
  let page1;
  let physician;
  let firstClaim;

  await s.step('the Master Record offers Hospital Billing for this patient', async () => {
    const link = master.locator('#hospitalBillingLink');
    h.assert(await link.count() === 1, 'The Master Record has no Hospital Billing link (#5055)');
    await link.scrollIntoViewIfNeeded();
    h.assert(await link.isVisible(), 'The Hospital Billing link is not visible in the Billing section');
    const href = new URL(await link.getAttribute('href'), master.url());
    h.assert(href.pathname.endsWith('/billing/CA/ON/billingShortcutPg1View'),
      'Hospital Billing does not open the shortcut page-1 route');
    h.assert(href.searchParams.get('demographic_no') === patient,
      'Hospital Billing is not addressed to the open patient');
    h.assert(href.searchParams.get('appointment_no') === '0' && href.searchParams.get('apptProvider_no') === 'none',
      'Hospital Billing must open a bill with no appointment');
  });

  await s.step('Hospital Billing opens the shortcut page for this patient', async () => {
    page1 = await s.popup(master, master.locator('#hospitalBillingLink'), 'hospital-billing');
    h.assert(PAGE1.test(new URL(page1.url()).pathname), 'The popup is not the shortcut page-1 route');
    const form = page1.locator('form[name="titlesearch"]');
    await form.waitFor();
    h.assert((await form.getAttribute('action')).endsWith('/billing/CA/ON/BillingShortcutPg2Save'),
      'Page 1 does not post to the shortcut save route');
    h.assert((await page1.locator('body').innerText()).includes(marker), 'Page 1 does not name the open patient');
    await ui.csrfTokenPresent(page1, { selector: 'form[name="titlesearch"] input[name="CSRF-TOKEN"]' });
  });

  await s.step('the service-date calendar records the picked date', async () => {
    await pickServiceDate(page1);
    const billDate = await page1.locator('textarea[name="billDate"]').inputValue();
    h.assert(billDate.trim() === today, `The service date box shows "${billDate.trim()}", not the picked day`);
  });

  await s.step('Next shows the Confirmation with the schedule fee and writes nothing', async () => {
    let offeredProvider;
    ({ physician, offeredProvider } = await fillBill(page1, { admission, provider }));
    h.assert(physician === provider || !offeredProvider,
      'Page 1 did not default the billing physician to the patient\'s provider');
    h.assert((await page1.locator('select[name="xml_visittype"]').inputValue()).startsWith('02'),
      'Hospital billing did not default to a hospital visit');
    await next(page1);
    const body = await page1.locator('body').innerText();
    h.assert(/Confirmation/.test(body), 'Next did not show the Confirmation page');
    h.assert(body.includes(CODE) && body.includes(fee), `The Confirmation does not show ${CODE} at its fee`);
    h.assert(claims().length === 0, 'Next wrote a claim before Save');
  });

  await s.step('Back to Edit returns to page 1 with the entries kept', async () => {
    await confirmButton(page1, 'Back to Edit', SAVE_ROUTE);
    await h.assertNotErrorPage(page1, 'shortcut page 1 after Back to Edit');
    h.assert(await page1.locator('form[name="titlesearch"] input[name="serviceDate0"]').inputValue() === CODE,
      'Back to Edit lost the service code');
    h.assert(await page1.locator('input[name="dxCode"]').inputValue() === DX, 'Back to Edit lost the dx code');
    h.assert((await page1.locator('textarea[name="billDate"]').inputValue()).trim() === today,
      'Back to Edit lost the service date');
    h.assert(claims().length === 0, 'Back to Edit wrote a claim');
    await page1.locator('input[name="xml_vdate"]').fill(admission);
    await page1.keyboard.press('Escape');
    if (await page1.locator('select[name="xml_provider"]').inputValue() !== physician) {
      await page1.locator('select[name="xml_provider"]').selectOption(physician);
    }
    await next(page1);
    h.assert(/Confirmation/.test(await page1.locator('body').innerText()), 'Next did not show the Confirmation again');
  });

  await s.step('a GET to the save route writes nothing', async () => {
    const response = await page1.context().request.get(
      h.appUrl(s.config.baseUrl, `/billing/CA/ON/BillingShortcutPg2Save?addition=Confirm&submit=Save&button=Save&demographic_no=${patient}`
      + `&billDate=${today}&serviceDate0=${CODE}&serviceUnit0=1&dxCode=${DX}&xml_provider=${encodeURIComponent(physician)}`),
      { maxRedirects: 0, failOnStatusCode: false });
    h.assert(response.status() === 405, `A GET to the save route answered ${response.status()}, not 405`);
    h.assert(claims().length === 0, 'A GET to the save route wrote a claim');
  });

  await s.step('Save writes one claim for this patient and closes the window', async () => {
    const closed = page1.waitForEvent('close', { timeout: 20000 });
    closed.catch(() => {});
    // Save's answer closes the window at once, which can abandon its logout broadcast script load. The
    // window is labelled apart for the save, so only its own proven-abandoned script loads are excused.
    h.relabelStrictPage(page1, CLOSING_WINDOW);
    const since = s.recorder.requestFailures.length;
    const dialogs = await h.withExpectedDialogs(page1, async () => {
      await page1.locator('input[type="submit"][name="button"][value="Save"]').click({ noWaitAfter: true });
      await expectValue(sql, `SELECT COUNT(*) FROM billing_on_cheader1 WHERE demographic_no=${patient}`, '1',
        'Save did not write exactly one claim header for the patient');
    });
    h.assert(dialogs.length === 1 && dialogs[0].type === 'confirm' && dialogs[0].text === 'Are you sure you want to Save?',
      `Save should ask "Are you sure you want to Save?" once; saw ${JSON.stringify(dialogs.map(d => d.text))}`);
    const [id, billingDate, providerNo, appointmentNo, visitType, admissionDate, total, status] = sql.rows(
      `SELECT id, billing_date, provider_no, appointment_no, visittype, admission_date, total, status
       FROM billing_on_cheader1 WHERE demographic_no=${patient}`)[0];
    firstClaim = id;
    h.assert(billingDate === today, `The claim is dated ${billingDate}, not the service date`);
    h.assert(providerNo === physician, 'The claim is not billed to the chosen physician');
    h.assert(appointmentNo === '0', 'A hospital bill must not name an appointment');
    h.assert(visitType === '02', `The claim's visit type is ${visitType}, not a hospital visit`);
    h.assert(admissionDate === admission, `The claim's admission date is ${admissionDate}, not ${admission}`);
    h.assert(Number(total) === Number(fee), `The claim totals ${total}, not the ${CODE} fee ${fee}`);
    h.assert(status !== 'D', 'The new claim is marked deleted');
    const items = sql.rows(`SELECT service_code, fee, ser_num, dx, service_date FROM billing_on_item WHERE ch1_id=${Number(id)}`);
    h.assert(items.length === 1, `The claim has ${items.length} items, not one`);
    const [code, itemFee, units, dx, serviceDate] = items[0];
    h.assert(code === CODE && Number(itemFee) === Number(fee) && Number(units) === 1 && dx === DX,
      `The claim item is ${code} ${itemFee} x ${units} dx ${dx}, not ${CODE} ${fee} x 1 dx ${DX}`);
    h.assert(serviceDate === today, `The claim item is dated ${serviceDate}, not the service date`);
    await closed;
    h.assert(page1.isClosed(), 'Save left the hospital-billing window open');
    h.excuseAbandonedScriptLoads(s.recorder, since, CLOSING_WINDOW);
  });

  await s.step('page 1 reopened lists the saved claim in the patient\'s history', async () => {
    page1 = await s.popup(master, master.locator('#hospitalBillingLink'), 'hospital-billing-again');
    // The history is a six-column table nested in the page's layout tables, so match the row by
    // its own first cell rather than by any row that contains one.
    const rows = await page1.locator('tr').evaluateAll((all, id) => all
      .filter(row => row.cells.length === 6 && row.cells[0].textContent.trim() === id)
      .map(row => Array.from(row.cells, cell => cell.textContent.trim())), firstClaim);
    h.assert(rows.length === 1, 'The saved claim is not in page 1\'s billing history');
    const [, historyDate, historyAdmission, historyCode, historyDx] = rows[0];
    h.assert(historyDate === today && historyAdmission === admission && historyCode.startsWith(`${CODE} x 1`)
      && historyDx === DX, 'The history row does not show the saved claim\'s dates, code and dx');
  });

  await s.step('Save and Back writes a second claim and returns to page 1', async () => {
    await pickServiceDate(page1);
    const filled = await fillBill(page1, { admission, provider });
    if (filled.physician !== physician) await page1.locator('select[name="xml_provider"]').selectOption(physician);
    await next(page1);
    await confirmButton(page1, 'Save and Back', PAGE1);
    await page1.locator('form[name="titlesearch"]').waitFor();
    await h.assertNotErrorPage(page1, 'shortcut page 1 after Save and Back');
    await expectValue(sql, `SELECT COUNT(*) FROM billing_on_cheader1 WHERE demographic_no=${patient}`, '2',
      'Save and Back did not write a second claim');
    h.assert(new URL(page1.url()).searchParams.get('demographic_no') === patient
      && (await page1.locator('body').innerText()).includes(marker),
    'Save and Back did not return to page 1 for the same patient');
    h.assert(!page1.isClosed(), 'Save and Back closed the window');
  });

  await s.step('a French browser\'s Next and Save price and write the bill too', async () => {
    // Page 1's Next is translated; what it posts must not be, or the service never prices or saves.
    const fr = await h.newContext(s.context.browser(), s.config, { locale: 'fr-CA' });
    fr.setDefaultTimeout(20000);
    fr.on('page', page => h.wireStrictPage(page, 'hospital-billing-fr', s.recorder));
    try {
      const schedule = await h.login(fr, s.config, s.recorder, { label: 'login-fr' });
      const { masterPage } = await openMasterRecord(fr, schedule, s.recorder, {
        searchTerm: marker, preferredDemographicNo: patient, timeout: 20000,
      });
      const page = await ui.clickOpensPopup(masterPage, masterPage.locator('#hospitalBillingLink'), {
        context: fr, recorder: s.recorder, label: 'hospital-billing-fr', timeout: 20000,
      });
      const label = await nextButton(page).evaluate(el => (el.tagName === 'INPUT' ? el.value : el.textContent).trim());
      h.assert(label === 'Suivant', 'Page 1 is not rendered in French');
      await pickServiceDate(page);
      const filled = await fillBill(page, { admission, provider });
      if (filled.physician !== physician) await page.locator('select[name="xml_provider"]').selectOption(physician);
      await next(page);
      const body = await page.locator('body').innerText();
      h.assert(body.includes(CODE) && body.includes(fee), 'The French Next did not price the Confirmation');
      const closed = page.waitForEvent('close', { timeout: 20000 });
      closed.catch(() => {});
      h.relabelStrictPage(page, CLOSING_WINDOW);
      const since = s.recorder.requestFailures.length;
      await h.withExpectedDialogs(page, async () => {
        await page.locator('input[type="submit"][name="button"][value="Save"]').click({ noWaitAfter: true });
        await expectValue(sql, `SELECT COUNT(*) FROM billing_on_cheader1 WHERE demographic_no=${patient}`, '3',
          'Save from the French page did not write a claim');
      });
      await closed;
      h.excuseAbandonedScriptLoads(s.recorder, since, CLOSING_WINDOW);
    } finally {
      await fr.close();
    }
  });

  // #7299: page 1 is handed its service dates back as YYYY-MM-DD text, which new Date() read as
  // midnight UTC: the evening before west of Greenwich. Each close of the calendar after a return from
  // the Confirmation then rewrote every date one day earlier, and Save stored the shifted days. The
  // issue's own case runs in three zones, and once more across the end of daylight time, on fixed days.
  // A FAKE fee code whose rate changes on 1 November and 5 December shows each day keeps its own fee.
  // #7300's step adds one whose only rate starts on 5 December, so it has no fee on 4 December, and
  // one at 0.00, which is a fee and is billed.
  const fakeCodes = [];
  const fakeCode = (rates, termination = '9999-12-31', percentage = '') => {
    for (let tries = 0; tries < 20; tries++) {
      const code = `Q${require('node:crypto').randomInt(1000).toString().padStart(3, '0')}Q`;
      if (fakeCodes.includes(code)
        || sql.value('SELECT COUNT(*) FROM billingservice WHERE service_code=?', [code]) !== '0'
        || sql.value('SELECT COUNT(*) FROM billingperclimit WHERE service_code=?', [code]) !== '0') continue;
      fakeCodes.push(code);
      // Bound values; a bound call takes one statement, so one INSERT for each rate.
      for (const [from, value] of rates) {
        sql.execute(`INSERT INTO billingservice (service_compositecode, service_code, description, value, percentage,
          billingservice_date, specialty, region, anaesthesia, termination_date, sliFlag, gstFlag)
          VALUES ('', ?, ?, ?, ?, ?, '', 'ON', '00', ?, 0, 0)`, [code, marker, value, percentage, from, termination]);
      }
      return code;
    }
    throw new Error('Every FAKE fee code tried is already in billingservice or billingperclimit');
  };
  s.cleanup(() => {
    if (!fakeCodes.length) return;
    const codes = fakeCodes.map(q).join(', ');
    sql.execute(`DELETE FROM billingservice WHERE service_code IN (${codes}) AND description=${q(marker)}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM billingservice WHERE service_code IN (${codes})`) === '0',
      'The FAKE fee codes were not removed');
  });
  const feeCode = fakeCode([['2010-01-01', '21.10'], ['2026-11-01', '32.40'], ['2026-12-05', '43.20']]);
  const unpricedCode = fakeCode([['2026-12-05', '5.67']]);
  const zeroCode = fakeCode([['2010-01-01', '0.00']]);
  // The grid step's code whose fee ends on 6 December: billable on the 4th, not on the 7th.
  const endedCode = fakeCode([['2010-01-01', '7.89']], '2026-12-06');
  // A code whose fee an administrator left blank, which the fee form stores as it is.
  const blankCode = fakeCode([['2010-01-01', '']]);
  // A premium stored as the seeded ones are (E409A adds 50%): no fee, a percentage of the bill's fee codes.
  const percentageCode = fakeCode([['2010-01-01', '.00']], '9999-12-31', '0.50');
  // Page 1's grid lists the active codes of the form its link names (billForm). The grid step adds
  // the FAKE codes to it, after any of that form's own codes, and removes them by their row ids.
  const gridRows = [];
  const inGrid = (billForm, code) => {
    h.assert(sql.value(`SELECT COUNT(*) FROM ctl_billingservice WHERE service_code=${q(code)}`) === '0',
      `${code} is already on a billing form`);
    const [typeName = 'FAKE', groupName = 'FAKE'] = sql.rows(`SELECT servicetype_name, service_group_name
      FROM ctl_billingservice WHERE servicetype=${q(billForm)} AND service_group='Group1' LIMIT 1`)[0] || [];
    sql.execute(`INSERT INTO ctl_billingservice (servicetype_name, servicetype, service_code, service_group_name,
      service_group, status, service_order) VALUES (${q(typeName)}, ${q(billForm)}, ${q(code)}, ${q(groupName)},
      'Group1', 'A', 999)`);
    gridRows.push(...sql.rows(`SELECT id FROM ctl_billingservice WHERE service_code=${q(code)}`).map(([id]) => Number(id)));
  };
  s.cleanup(() => {
    if (!gridRows.length) return;
    sql.execute(`DELETE FROM ctl_billingservice WHERE id IN (${gridRows.join(',')})`);
    h.assert(sql.value(`SELECT COUNT(*) FROM ctl_billingservice WHERE id IN (${gridRows.join(',')})`) === '0',
      'The FAKE grid rows were not removed');
  });
  const rateOn = (code, day) => sql.value(`SELECT value FROM billingservice WHERE service_code=${q(code)}
    AND billingservice_date<=${q(day)} ORDER BY billingservice_date DESC LIMIT 1`);

  const ROUND_TRIPS = [
    { zone: 'America/Toronto', days: ['2026-12-04', '2026-12-07'], added: '2026-12-13', admitted: '2026-12-01' },
    { zone: 'America/Vancouver', days: ['2026-12-04', '2026-12-07'], added: '2026-12-13', admitted: '2026-12-01' },
    { zone: 'UTC', days: ['2026-12-04', '2026-12-07'], added: '2026-12-13', admitted: '2026-12-01' },
    // Daylight time ends on 1 November 2026 in both western zones: the third day is that day.
    { zone: 'America/Toronto', days: ['2026-10-31', '2026-11-02'], added: '2026-11-01', admitted: '2026-10-30', dst: true },
    // The first day the review reads is the latest, after the rate change; the day added is the change itself (#7283).
    { zone: 'America/Toronto', days: ['2026-12-07', '2026-12-04'], added: '2026-12-05', admitted: '2026-12-01', reversed: true },
  ];
  for (const trip of ROUND_TRIPS) {
    const all = [...trip.days, trip.added];
    await s.step(`${trip.zone} keeps ${all.join(', ')} through two returns, and the review and Save charge each day its own fees (#7299, #7283)`, async () => {
      // Page 1's history lists the patient's five most recent claims by service date, so the claims
      // the steps above dated today would push this trip's first day out of it. Start from none.
      removeClaims();
      const before = claims();
      const label = `hospital-billing-${trip.zone.replace(/\W+/g, '-').toLowerCase()}${trip.dst ? '-dst' : ''}${trip.reversed ? '-reversed' : ''}`;
      const { zone, masterPage, page } = await openInZone(s, trip.zone, label);
      try {
        const offsets = await page.evaluate(([first, last]) => [first, last]
          .map(day => new Date(`${day}T12:00:00`).getTimezoneOffset()), [trip.days[0], trip.days[1]]);
        if (trip.zone === 'UTC') h.assert(offsets.every(offset => offset === 0), 'The browser is not on UTC');
        else h.assert(offsets.every(offset => offset > 0), `The browser is not west of Greenwich in ${trip.zone}`);
        if (trip.dst) h.assert(offsets[0] !== offsets[1], `${trip.days.join(' and ')} are not either side of a daylight-time change`);

        await selectServiceDays(page, trip.days);
        h.assert(JSON.stringify(await boxDays(page)) === JSON.stringify(trip.days),
          `The calendar recorded ${await boxDays(page)}, not ${trip.days}`);
        const filled = await fillBill(page, { admission: trip.admitted, provider });
        if (filled.physician !== physician) await page.locator('select[name="xml_provider"]').selectOption(physician);
        await page.locator('input[name="serviceDate1"]').fill(feeCode);
        await page.locator('input[name="serviceUnit1"]').fill('1');
        for (const round of [1, 2]) {
          await next(page);
          h.assert(JSON.stringify(await reviewDays(page)) === JSON.stringify(trip.days),
            `Review ${round} lists ${await reviewDays(page)}, not ${trip.days}`);
          await confirmButton(page, 'Back to Edit', SAVE_ROUTE);
          await h.assertNotErrorPage(page, `shortcut page 1 after return ${round} in ${trip.zone}`);
          h.assert(JSON.stringify(await boxDays(page)) === JSON.stringify(trip.days),
            `Return ${round} brought back ${await boxDays(page)}, not ${trip.days}`);
          // Open the calendar and close it unchanged: closing rewrites the box from its selected days.
          await selectServiceDays(page, []);
          h.assert(JSON.stringify(await boxDays(page)) === JSON.stringify(trip.days),
            `Closing the calendar after return ${round} changed ${trip.days} to ${await boxDays(page)}`);
          h.assert(await page.locator('input[name="serviceDate1"]').inputValue() === feeCode,
            `Return ${round} lost the second service code`);
          await page.locator('input[name="xml_vdate"]').fill(trip.admitted);
          await page.keyboard.press('Escape');
          if (await page.locator('select[name="xml_provider"]').inputValue() !== physician) {
            await page.locator('select[name="xml_provider"]').selectOption(physician);
          }
        }
        await selectServiceDays(page, [trip.added]);
        h.assert(JSON.stringify(await boxDays(page)) === JSON.stringify(all),
          `Adding ${trip.added} left the box at ${await boxDays(page)}, not ${all}`);
        await next(page);
        h.assert(JSON.stringify(await reviewDays(page)) === JSON.stringify(all),
          `The review lists ${await reviewDays(page)}, not ${all}`);
        h.assert(JSON.stringify(claims()) === JSON.stringify(before), 'Next or Back to Edit wrote a claim');
        // #7283: the review charged every day the first day's fees, though Save stored each at its own.
        const ownFees = day => cents(rateOn(CODE, day)) + cents(rateOn(feeCode, day));
        const charges = await reviewCharges(page);
        h.assert(charges.claims === all.length && Object.keys(charges.days).length === all.length
          && all.every(day => charges.days[day] === ownFees(day)),
        `The review charges ${JSON.stringify(charges)}, not each day its own fees `
          + `${JSON.stringify(Object.fromEntries(all.map(day => [day, ownFees(day)])))} (cents)`);
        h.assert(charges.total === all.reduce((sum, day) => sum + ownFees(day), 0),
          `The review totals the bill at ${charges.total} cents, not the sum of its days`);

        const closed = page.waitForEvent('close', { timeout: 20000 });
        closed.catch(() => {});
        h.relabelStrictPage(page, CLOSING_WINDOW);
        const since = s.recorder.requestFailures.length;
        await h.withExpectedDialogs(page, async () => {
          await page.locator('input[type="submit"][name="button"][value="Save"]').click({ noWaitAfter: true });
          await expectValue(sql, `SELECT COUNT(*) FROM billing_on_cheader1 WHERE demographic_no=${patient}`,
            String(before.length + all.length), `Save did not write one claim for each of ${all}`);
        });
        await closed;
        h.excuseAbandonedScriptLoads(s.recorder, since, CLOSING_WINDOW);

        const saved = claims().filter(id => !before.includes(id));
        const headers = saved.map(id => sql.rows(`SELECT billing_date, admission_date, total FROM billing_on_cheader1
          WHERE id=${Number(id)}`)[0]);
        h.assert(JSON.stringify(headers.map(([day]) => day)) === JSON.stringify(all),
          `The saved claims are dated ${headers.map(([day]) => day)}, not ${all}`);
        saved.forEach((id, index) => {
          const day = all[index];
          const [, admitted, total] = headers[index];
          const expected = { [CODE]: rateOn(CODE, day), [feeCode]: rateOn(feeCode, day) };
          const items = sql.rows(`SELECT service_code, fee, ser_num, service_date FROM billing_on_item
            WHERE ch1_id=${Number(id)} ORDER BY id`);
          h.assert(admitted === trip.admitted, `The ${day} claim's admission date is ${admitted}, not ${trip.admitted}`);
          h.assert(items.length === 2 && items.every(([code, fee, units, served]) => served === day
            && Number(units) === 1 && cents(fee) === cents(expected[code.trim()])),
          `The ${day} claim's items are ${JSON.stringify(items)}, not ${CODE} and ${feeCode} at their ${day} fees ${JSON.stringify(expected)}`);
          h.assert(cents(total) === cents(expected[CODE]) + cents(expected[feeCode]) && cents(total) === charges.days[day],
            `The ${day} claim totals ${total}, not its own fees as the review charged them`);
        });
        h.assert(new Set(saved.map((id, index) => rateOn(feeCode, all[index]))).size > 1,
          `The ${all} claims do not span a fee change, so they cannot show each day keeps its own fee`);

        const again = await ui.clickOpensPopup(masterPage, masterPage.locator('#hospitalBillingLink'), {
          context: zone, recorder: s.recorder, label: `${label}-history`, timeout: 20000,
        });
        const history = await again.locator('tr').evaluateAll((rows, ids) => rows
          .filter(row => row.cells.length === 6 && ids.includes(row.cells[0].textContent.trim()))
          .map(row => Array.from(row.cells, cell => cell.textContent.trim())), saved);
        h.assert(history.length === saved.length, `Page 1's history lists ${history.length} of the ${saved.length} saved claims`);
        saved.forEach((id, index) => {
          const row = history.find(cells => cells[0] === id);
          h.assert(row && row[1] === all[index] && row[2] === trip.admitted
            && row[3].includes(CODE) && row[3].includes(feeCode),
          `The history row for the ${all[index]} claim is ${JSON.stringify(row)}`);
        });
      } finally {
        await zone.close();
      }
    });
  }

  // #7300: a code with no fee on one of the chosen days, as before its first fee, was left off that
  // day's claim without a word, and a bill of that code alone saved an empty claim.
  const ADMITTED = '2026-12-01';
  await s.step('a code with no fee on a chosen day is named by the review, which offers no Save, and a replayed Save writes nothing (#7300)', async () => {
    removeClaims();
    const { zone, page } = await openInZone(s, 'America/Toronto', 'hospital-billing-unpriced');
    try {
      const days = ['2026-12-07', '2026-12-04'];
      await selectServiceDays(page, days);
      h.assert(JSON.stringify(await boxDays(page)) === JSON.stringify(days),
        `The calendar recorded ${await boxDays(page)}, not ${days}`);
      const filled = await fillBill(page, { admission: ADMITTED, provider });
      if (filled.physician !== physician) await page.locator('select[name="xml_provider"]').selectOption(physician);
      await page.locator('input[name="serviceDate1"]').fill(unpricedCode);
      await page.locator('input[name="serviceUnit1"]').fill('2');
      await next(page);
      const body = await page.locator('body').innerText();
      h.assert(body.includes(`service code ${unpricedCode} has no fee on 2026-12-04.`) && body.includes('No fee on 2026-12-04')
        && !body.includes('has no fee on 2026-12-07'),
      `The Confirmation does not name ${unpricedCode} on 4 December, and that day alone, as a code with no fee`);
      const buttons = await confirmationButtons(page);
      h.assert(JSON.stringify(buttons) === JSON.stringify(['Back to Edit']),
        `The Confirmation of a bill it cannot price offers ${JSON.stringify(buttons)}, not Back to Edit alone`);
      // Each day is still charged what can be priced on it: on 4 December, A007A alone.
      const shown = await reviewCharges(page);
      const priced = { '2026-12-07': cents(rateOn(CODE, '2026-12-07')) + 2 * cents(rateOn(unpricedCode, '2026-12-07')),
        '2026-12-04': cents(rateOn(CODE, '2026-12-04')) };
      h.assert(shown.claims === 2 && Object.keys(shown.days).length === 2
        && Object.entries(priced).every(([day, amount]) => shown.days[day] === amount),
      `The refused review charges ${JSON.stringify(shown)}, not ${JSON.stringify(priced)} (cents)`);
      h.assert(claims().length === 0, 'Next wrote a claim for a bill it cannot price');

      // A Save sent without the button, as a replayed or crafted request is, is refused by the service too.
      const fields = await page.evaluate(() => Array.from(document.forms.titlesearch.elements)
        .filter(field => field.name && field.type === 'hidden')
        .map(field => [field.name, field.name === 'submitType' ? 'Save' : field.value]));
      const token = (fields.find(([name]) => name === 'CSRF-TOKEN') || [])[1];
      h.assert(token, 'The Confirmation form carries no CSRF token to replay its Save with');
      const replay = await zone.request.post(h.appUrl(s.config.baseUrl, '/billing/CA/ON/BillingShortcutPg2Save'), {
        data: new URLSearchParams([...fields, ['button', 'Save']]).toString(),
        headers: { 'Content-Type': 'application/x-www-form-urlencoded', 'CSRF-TOKEN': token },
        maxRedirects: 0,
        failOnStatusCode: false,
      });
      const answer = await replay.text();
      h.assert(replay.status() === 200
        && answer.includes('Nothing was saved: a service code on this hospital bill cannot be billed on one of its service dates'),
      `A replayed Save answered ${replay.status()} without saying that nothing was saved`);
      h.assert(claims().length === 0 && sql.value(`SELECT COUNT(*) FROM billing_on_item
        WHERE service_code IN (${q(unpricedCode)}, ${q(zeroCode)})`) === '0', 'A replayed Save wrote a claim');

      // Moved to a day the code has a fee on, with a 0.00 code typed in lower case in row 4 below a
      // blank row 3, the bill saves every code, each day at its own fees.
      await confirmButton(page, 'Back to Edit', SAVE_ROUTE);
      await h.assertNotErrorPage(page, 'shortcut page 1 after a review it could not price');
      h.assert(JSON.stringify(await boxDays(page)) === JSON.stringify(days),
        `Back to Edit brought back ${await boxDays(page)}, not ${days}`);
      h.assert(await page.locator('input[name="serviceDate1"]').inputValue() === unpricedCode
        && await page.locator('input[name="serviceUnit1"]').inputValue() === '2', 'Back to Edit lost the code with no fee');
      const corrected = ['2026-12-07', '2026-12-05'];
      await selectServiceDays(page, [corrected[1]], { deselect: [days[1]] });
      h.assert(JSON.stringify(await boxDays(page)) === JSON.stringify(corrected),
        `Moving 4 December to 5 December left the box at ${await boxDays(page)}, not ${corrected}`);
      h.assert(await page.locator('input[name="serviceDate2"]').inputValue() === '', 'Row 3 is not blank');
      await page.locator('input[name="serviceDate3"]').fill(zeroCode.toLowerCase());
      await page.locator('input[name="serviceUnit3"]').fill('1');
      await page.locator('input[name="xml_vdate"]').fill(ADMITTED);
      await page.keyboard.press('Escape');
      if (await page.locator('select[name="xml_provider"]').inputValue() !== physician) {
        await page.locator('select[name="xml_provider"]').selectOption(physician);
      }
      await next(page);
      const fixed = await page.locator('body').innerText();
      h.assert(!fixed.includes('Error:'), `The corrected bill's review still shows ${fixed.match(/Error:[^\n]*/)}`);
      const saveButtons = await confirmationButtons(page);
      h.assert(JSON.stringify(saveButtons) === JSON.stringify(['Back to Edit', 'Save', 'Save and Back']),
        `The corrected bill's Confirmation offers ${JSON.stringify(saveButtons)}`);
      h.assert(JSON.stringify(await reviewDays(page)) === JSON.stringify(corrected),
        `The corrected review lists ${await reviewDays(page)}, not ${corrected}`);
      const expectedItems = day => ({ [CODE]: [cents(rateOn(CODE, day)), 1],
        [unpricedCode]: [2 * cents(rateOn(unpricedCode, day)), 2], [zeroCode]: [0, 1] });
      const dayCharge = day => Object.values(expectedItems(day)).reduce((sum, [amount]) => sum + amount, 0);
      const charges = await reviewCharges(page);
      h.assert(charges.claims === 2 && Object.keys(charges.days).length === 2
        && corrected.every(day => charges.days[day] === dayCharge(day))
        && charges.total === dayCharge(corrected[0]) + dayCharge(corrected[1]),
      `The corrected review charges ${JSON.stringify(charges)}, not each day its own fees`);

      const closed = page.waitForEvent('close', { timeout: 20000 });
      closed.catch(() => {});
      h.relabelStrictPage(page, CLOSING_WINDOW);
      const since = s.recorder.requestFailures.length;
      await h.withExpectedDialogs(page, async () => {
        await page.locator('input[type="submit"][name="button"][value="Save"]').click({ noWaitAfter: true });
        await expectValue(sql, `SELECT COUNT(*) FROM billing_on_cheader1 WHERE demographic_no=${patient}`, '2',
          'Save did not write one claim for each corrected day');
      });
      await closed;
      h.excuseAbandonedScriptLoads(s.recorder, since, CLOSING_WINDOW);
      const byCode = entries => JSON.stringify(entries.sort(([a], [b]) => a.localeCompare(b)));
      claims().forEach((id, index) => {
        const day = corrected[index];
        const [billed, total] = sql.rows(`SELECT billing_date, total FROM billing_on_cheader1 WHERE id=${Number(id)}`)[0];
        const items = sql.rows(`SELECT service_code, fee, ser_num, service_date FROM billing_on_item
          WHERE ch1_id=${Number(id)} ORDER BY id`);
        h.assert(billed === day && items.every(([, , , served]) => served === day),
          `Claim ${index + 1} is dated ${billed} with items dated ${items.map(item => item[3])}, not ${day}`);
        h.assert(byCode(items.map(([code, fee, units]) => [code.trim(), [cents(fee), Number(units)]]))
          === byCode(Object.entries(expectedItems(day))),
        `The ${day} claim's items are ${JSON.stringify(items)}, not ${JSON.stringify(expectedItems(day))} (cents, units)`);
        h.assert(cents(total) === charges.days[day], `The ${day} claim totals ${total}, not the review's charge`);
      });
    } finally {
      await zone.close();
    }
  });

  // Page 1's grid posts each ticked code with the fee page 1 read today, and the service billed that
  // fee on every day, so a day before a rate change was charged the new rate, a day before a code's
  // first fee was charged a fee it did not have, and a fee that had ended was still billed. Each
  // ticked code is now priced as a typed one is, at the fee in force on each day.
  await s.step('codes ticked in page 1\'s grid are charged each day\'s own fee, and one with no fee or an ended fee on a day is named (#7283, #7300)', async () => {
    removeClaims();
    const billForm = new URL(await master.locator('#hospitalBillingLink').getAttribute('href'), master.url())
      .searchParams.get('billForm') || '';
    [feeCode, unpricedCode, endedCode].forEach(code => inGrid(billForm, code));
    const { zone, page } = await openInZone(s, 'America/Toronto', 'hospital-billing-grid');
    try {
      const tick = code => page.locator(`input[type="checkbox"][name="code_xml_${code}"]`);
      for (const code of [feeCode, unpricedCode, endedCode]) {
        h.assert(await tick(code).count() === 1, `Page 1's grid does not offer ${code} (billForm "${billForm}")`);
      }
      const today = isoDay(new Date());
      const posted = await page.locator(`input[name="price_xml_${feeCode}"]`).inputValue();
      h.assert(cents(posted) === cents(rateOn(feeCode, today)) && cents(posted) !== cents(rateOn(feeCode, '2026-12-04')),
        `Page 1 posts ${feeCode} at ${posted}, not today's fee ${rateOn(feeCode, today)}, which differs from 4 December's`);

      const days = ['2026-12-07', '2026-12-04'];
      await selectServiceDays(page, days);
      h.assert(JSON.stringify(await boxDays(page)) === JSON.stringify(days),
        `The calendar recorded ${await boxDays(page)}, not ${days}`);
      const filled = await fillBill(page, { admission: ADMITTED, provider });
      if (filled.physician !== physician) await page.locator('select[name="xml_provider"]').selectOption(physician);
      for (const code of [feeCode, unpricedCode, endedCode]) await tick(code).check();
      await page.locator(`input[name="unit_xml_${feeCode}"]`).fill('2');
      await next(page);
      const body = await page.locator('body').innerText();
      h.assert(body.includes(`service code ${unpricedCode} has no fee on 2026-12-04.`) && body.includes('No fee on 2026-12-04')
        && !body.includes(`service code ${unpricedCode} has no fee on 2026-12-07`),
      `The Confirmation does not name the ticked ${unpricedCode} on 4 December alone as a code with no fee`);
      h.assert(body.includes(`service code ${endedCode} is not billable on 2026-12-07: its fee's termination date is 2026-12-06.`)
        && body.includes('Not billable on 2026-12-07') && !body.includes(`service code ${endedCode} is not billable on 2026-12-04`),
      `The Confirmation does not name the ticked ${endedCode} on 7 December alone as a code whose fee has ended`);
      const buttons = await confirmationButtons(page);
      h.assert(JSON.stringify(buttons) === JSON.stringify(['Back to Edit']),
        `The Confirmation of a bill it cannot price offers ${JSON.stringify(buttons)}, not Back to Edit alone`);
      h.assert(claims().length === 0, 'Next wrote a claim for a bill it cannot price');

      // Untick the two the review named: the bill then saves each day at that day's fees.
      await confirmButton(page, 'Back to Edit', SAVE_ROUTE);
      await h.assertNotErrorPage(page, 'shortcut page 1 after a review of ticked codes');
      for (const code of [feeCode, unpricedCode, endedCode]) {
        h.assert(await tick(code).isChecked(), `Back to Edit lost the tick on ${code}`);
      }
      h.assert(await page.locator(`input[name="unit_xml_${feeCode}"]`).inputValue() === '2',
        `Back to Edit lost ${feeCode}'s count`);
      await tick(unpricedCode).uncheck();
      await tick(endedCode).uncheck();
      await page.locator('input[name="xml_vdate"]').fill(ADMITTED);
      await page.keyboard.press('Escape');
      if (await page.locator('select[name="xml_provider"]').inputValue() !== physician) {
        await page.locator('select[name="xml_provider"]').selectOption(physician);
      }
      await next(page);
      const fixed = await page.locator('body').innerText();
      h.assert(!fixed.includes('Error:'), `The ticked bill's review still shows ${fixed.match(/Error:[^\n]*/)}`);
      const expectedItems = day => ({ [CODE]: [cents(rateOn(CODE, day)), 1], [feeCode]: [2 * cents(rateOn(feeCode, day)), 2] });
      const dayCharge = day => Object.values(expectedItems(day)).reduce((sum, [amount]) => sum + amount, 0);
      const charges = await reviewCharges(page);
      h.assert(charges.claims === 2 && days.every(day => charges.days[day] === dayCharge(day))
        && charges.total === dayCharge(days[0]) + dayCharge(days[1]),
      `The ticked bill's review charges ${JSON.stringify(charges)}, not each day its own fees`);

      const closed = page.waitForEvent('close', { timeout: 20000 });
      closed.catch(() => {});
      h.relabelStrictPage(page, CLOSING_WINDOW);
      const since = s.recorder.requestFailures.length;
      await h.withExpectedDialogs(page, async () => {
        await page.locator('input[type="submit"][name="button"][value="Save"]').click({ noWaitAfter: true });
        await expectValue(sql, `SELECT COUNT(*) FROM billing_on_cheader1 WHERE demographic_no=${patient}`, '2',
          'Save did not write one claim for each day of the ticked bill');
      });
      await closed;
      h.excuseAbandonedScriptLoads(s.recorder, since, CLOSING_WINDOW);
      const byCode = entries => JSON.stringify(entries.sort(([a], [b]) => a.localeCompare(b)));
      claims().forEach((id, index) => {
        const day = days[index];
        const [billed, total] = sql.rows(`SELECT billing_date, total FROM billing_on_cheader1 WHERE id=${Number(id)}`)[0];
        const items = sql.rows(`SELECT service_code, fee, ser_num, service_date FROM billing_on_item
          WHERE ch1_id=${Number(id)} ORDER BY id`);
        h.assert(billed === day && items.every(([, , , served]) => served === day),
          `Claim ${index + 1} is dated ${billed} with items dated ${items.map(item => item[3])}, not ${day}`);
        h.assert(byCode(items.map(([code, fee, units]) => [code.trim(), [cents(fee), Number(units)]]))
          === byCode(Object.entries(expectedItems(day))),
        `The ${day} claim's items are ${JSON.stringify(items)}, not ${JSON.stringify(expectedItems(day))} (cents, units)`);
        h.assert(cents(total) === charges.days[day], `The ${day} claim totals ${total}, not the review's charge`);
      });
    } finally {
      await zone.close();
    }
  });

  // A private bill's unit count that is not a number, and a code stored with a blank fee, failed the
  // review with an error page that named neither; the review now names each and offers no Save.
  await s.step('a private bill\'s unit count that is not a number, and a code stored with a blank fee, are named by the review, which offers no Save', async () => {
    removeClaims();
    const { zone, page } = await openInZone(s, 'America/Toronto', 'hospital-billing-unreadable');
    try {
      const day = '2026-12-04';
      await selectServiceDays(page, [day]);
      const filled = await fillBill(page, { admission: ADMITTED, provider });
      if (filled.physician !== physician) await page.locator('select[name="xml_provider"]').selectOption(physician);
      await page.locator('input[name="serviceDate1"]').fill(blankCode);
      await page.locator('input[name="serviceUnit1"]').fill('1');
      await next(page);
      const body = await page.locator('body').innerText();
      h.assert(body.includes(`service code ${blankCode} has no fee on ${day}: its stored fee is not a number.`)
        && body.includes(`No fee on ${day}`),
      `The Confirmation does not name ${blankCode}, whose stored fee is blank, on ${day}`);
      h.assert(JSON.stringify(await confirmationButtons(page)) === JSON.stringify(['Back to Edit']),
        'The Confirmation of a code with a blank fee offers a Save');
      h.assert(claims().length === 0, 'Next wrote a claim for a code with a blank fee');

      await confirmButton(page, 'Back to Edit', SAVE_ROUTE);
      await h.assertNotErrorPage(page, 'shortcut page 1 after a review of a blank fee');
      await page.locator('input[name="serviceDate1"]').fill('');
      await page.locator('input[name="serviceUnit1"]').fill('');
      await page.locator('select[name="xml_billtype"]').selectOption('PAT | Bill Patient');
      await page.locator('input[name="serviceUnit0"]').fill('x');
      await page.locator('input[name="xml_vdate"]').fill(ADMITTED);
      await page.keyboard.press('Escape');
      if (await page.locator('select[name="xml_provider"]').inputValue() !== physician) {
        await page.locator('select[name="xml_provider"]').selectOption(physician);
      }
      await next(page);
      const units = await page.locator('body').innerText();
      h.assert(units.includes('service units must be decimal numbers of at most four characters'),
        `The Confirmation of a private bill with unit "x" does not say the unit must be a number: ${units.match(/Error:[^\n]*/)}`);
      h.assert(JSON.stringify(await confirmationButtons(page)) === JSON.stringify(['Back to Edit']),
        'The Confirmation of a unit that is not a number offers a Save');
      h.assert(claims().length === 0, 'Next wrote a claim for a unit that is not a number');
    } finally {
      await zone.close();
    }
  });

  // Cal.% mode "Only Above", the mode page 1 opens in, takes a percentage of the codes typed above a
  // percentage code, so one ticked in the grid had nothing to take it of: it was priced at 0.00 and
  // saved worth nothing, as in OSCAR 19. The review now names it and offers no Save; in mode "All" it
  // is a percentage of every fee code on the bill.
  await s.step('a percentage code ticked in page 1\'s grid is named by the review in Cal.% mode Only Above, and in mode All is saved as its percentage of every fee code', async () => {
    removeClaims();
    const billForm = new URL(await master.locator('#hospitalBillingLink').getAttribute('href'), master.url())
      .searchParams.get('billForm') || '';
    inGrid(billForm, percentageCode);
    const { zone, page } = await openInZone(s, 'America/Toronto', 'hospital-billing-percentage');
    try {
      const day = '2026-12-04';
      const tickBox = page.locator(`input[type="checkbox"][name="code_xml_${percentageCode}"]`);
      const mode = page.locator('select[name="rulePerc"]');
      h.assert(await tickBox.count() === 1, `Page 1's grid does not offer ${percentageCode} (billForm "${billForm}")`);
      h.assert(await mode.inputValue() === 'onlyAboveCode', `Page 1 opens in Cal.% mode ${await mode.inputValue()}, not Only Above`);
      await selectServiceDays(page, [day]);
      const filled = await fillBill(page, { admission: ADMITTED, provider });
      if (filled.physician !== physician) await page.locator('select[name="xml_provider"]').selectOption(physician);
      await page.locator('input[name="serviceDate1"]').fill(feeCode);
      await page.locator('input[name="serviceUnit1"]').fill('1');
      await tickBox.check();
      await next(page);
      const body = await page.locator('body').innerText();
      h.assert(body.includes(`percentage code ${percentageCode} is ticked in the code list, so Cal.% mode Only Above`)
        && body.includes('Not priced in Cal.% mode Only Above'),
      `The Confirmation does not name the ticked percentage code ${percentageCode}: ${body.match(/Error:[^\n]*/)}`);
      h.assert(JSON.stringify(await confirmationButtons(page)) === JSON.stringify(['Back to Edit']),
        'The Confirmation of a ticked percentage code it cannot price offers a Save');
      h.assert(claims().length === 0, 'Next wrote a claim for a percentage code it cannot price');

      await confirmButton(page, 'Back to Edit', SAVE_ROUTE);
      await h.assertNotErrorPage(page, 'shortcut page 1 after a review of a ticked percentage code');
      h.assert(await tickBox.isChecked(), `Back to Edit lost the tick on ${percentageCode}`);
      await mode.selectOption('allAboveCode');
      await page.locator('input[name="xml_vdate"]').fill(ADMITTED);
      await page.keyboard.press('Escape');
      if (await page.locator('select[name="xml_provider"]').inputValue() !== physician) {
        await page.locator('select[name="xml_provider"]').selectOption(physician);
      }
      await next(page);
      const priced = await page.locator('body').innerText();
      h.assert(!priced.includes('Error:'), `The review in Cal.% mode All still shows ${priced.match(/Error:[^\n]*/)}`);
      const base = cents(rateOn(CODE, day)) + cents(rateOn(feeCode, day));
      // The service rounds half up to the cent, as Math.round does for a positive amount.
      const premium = Math.round(base * 0.5);
      const shown = amount => (amount / 100).toFixed(2);
      h.assert(priced.includes(`Percentage : ${shown(base)} x 0.50 = ${shown(premium)}`),
        `The review in Cal.% mode All does not take 0.50 of ${shown(base)}: ${priced.match(/Percentage[^\n]*/)}`);
      const charges = await reviewCharges(page);
      h.assert(charges.claims === 1 && charges.total === base + premium,
        `The review charges ${JSON.stringify(charges)}, not ${base + premium} cents`);

      const closed = page.waitForEvent('close', { timeout: 20000 });
      closed.catch(() => {});
      h.relabelStrictPage(page, CLOSING_WINDOW);
      const since = s.recorder.requestFailures.length;
      await h.withExpectedDialogs(page, async () => {
        await page.locator('input[type="submit"][name="button"][value="Save"]').click({ noWaitAfter: true });
        await expectValue(sql, `SELECT COUNT(*) FROM billing_on_cheader1 WHERE demographic_no=${patient}`, '1',
          'Save did not write the claim with the percentage code');
      });
      await closed;
      h.excuseAbandonedScriptLoads(s.recorder, since, CLOSING_WINDOW);
      const [id] = claims();
      const [billed, total] = sql.rows(`SELECT billing_date, total FROM billing_on_cheader1 WHERE id=${Number(id)}`)[0];
      const byCode = entries => JSON.stringify(entries.sort(([a], [b]) => a.localeCompare(b)));
      const items = byCode(sql.rows(`SELECT service_code, fee, ser_num FROM billing_on_item WHERE ch1_id=${Number(id)}`)
        .map(([code, itemFee, units]) => [code.trim(), cents(itemFee), Number(units)]));
      const expected = byCode([[CODE, cents(rateOn(CODE, day)), 1], [feeCode, cents(rateOn(feeCode, day)), 1],
        [percentageCode, premium, 1]]);
      h.assert(billed === day && cents(total) === base + premium,
        `The claim is dated ${billed} and totals ${total}, not ${day} and ${shown(base + premium)}`);
      h.assert(items === expected, `The claim's items are ${items}, not ${expected} (code, cents, units)`);
    } finally {
      await zone.close();
    }
  });

  // Page 1's checks returned at the first date they read, the admission date when there was one, so
  // a later service date was never checked and the dx and referral checks after them never ran.
  await s.step('page 1 posts nothing for a future second date beside an admission date, a non-numeric dx code or a five-digit referral number', async () => {
    const day = offset => isoDay(new Date(Date.now() + offset * 24 * 3600 * 1000));
    const [past, future] = [day(-3), day(3)];
    const before = claims();
    const { zone, page } = await openInZone(s, 'America/Toronto', 'hospital-billing-page1-checks');
    try {
      await selectServiceDays(page, [past, future]);
      h.assert(JSON.stringify(await boxDays(page)) === JSON.stringify([past, future]),
        `The calendar recorded ${await boxDays(page)}, not ${past} and ${future}`);
      const filled = await fillBill(page, { admission: day(-5), provider });
      if (filled.physician !== physician) await page.locator('select[name="xml_provider"]').selectOption(physician);
      // Next's onsubmit alerts and returns false, so no request leaves page 1.
      const refused = async (what, alert) => {
        const posted = page.waitForRequest(SAVE_ROUTE, { timeout: 2000 }).then(() => true, () => false);
        const dialogs = await h.withExpectedDialogs(page, () => nextButton(page).click());
        h.assert(dialogs.length === 1 && dialogs[0].type === 'alert' && dialogs[0].text === alert,
          `Next with ${what} should alert "${alert}" once; saw ${JSON.stringify(dialogs.map(d => d.text))}`);
        h.assert(!(await posted), `Page 1 posted ${what}`);
        h.assert(PAGE1.test(new URL(page.url()).pathname), `Page 1 left the page for ${what}`);
      };
      await refused(`the future day ${future} after ${past}, beside an admission date`,
        'Warning - Service/Admission Date is future dated!');
      await selectServiceDays(page, [], { deselect: [future] });
      h.assert(JSON.stringify(await boxDays(page)) === JSON.stringify([past]),
        `Clearing ${future} left the box at ${await boxDays(page)}`);
      await page.locator('input[name="dxCode"]').fill('25A');
      await refused('the dx code 25A', 'Wrong dx code!');
      await page.locator('input[name="dxCode"]').fill(DX);
      await page.locator('input[name="referralCode"]').fill('12345');
      await refused('the five-digit referral number 12345', 'Wrong referral code!');
      await page.locator('input[name="referralCode"]').fill('123456');
      await next(page);
      h.assert(/Confirmation/.test(await page.locator('body').innerText()),
        'Page 1 did not post once its dates, dx code and referral number were right');
      h.assert(JSON.stringify(claims()) === JSON.stringify(before), 'Next wrote a claim');
    } finally {
      await zone.close();
    }
  });
}

if (require.main === module) runWorkflow('billing-on-hospital-shortcut', workflow, { openPatient: true });

module.exports = { workflow, pickServiceDate, fillBill };
