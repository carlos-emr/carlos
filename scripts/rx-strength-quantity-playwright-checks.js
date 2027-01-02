#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Issue #3876: Schedule > patient master record > E-Chart > Rx > Custom Drug >
 * Instructions > Save. Verify the parser's AJAX response, displayed quantity,
 * and persisted prescription. A custom name can supply the product strength.
 * Check the dose again when it changes, keep typed quantities, and reprint
 * the saved instructions and quantity. IU cannot be converted to a mass from
 * a name alone. Count named weekdays from the written start of treatment.
 * A card whose directions calculate nothing empties a
 * quantity that CARLOS filled in and says why, brings the default quantity
 * back when only the length of treatment is missing, and never touches a
 * quantity the prescriber typed (PR #7327). The quantity
 * update after a 1000 mL dose derives the duration, a spaced range, written
 * daily counts, the n/7 shorthand, a trailing ", take with food", a second
 * day word before the duration and a "then" taper are read; "grams" is the
 * same unit as "g", "international units" the same as "IU", and a method word
 * after a product name ("Amoxicillin 250 mg/5 mL: take 7.5 mL") opens the dose.
 * A product count in parentheses needs no form word, a date after the frequency
 * ("until 11/12", "starting 3/15") is neither a duration nor a dose, an amount
 * of time ("30 min before meals") is skipped for the dose written after it, and
 * a later taper segment keeps the first segment's method ("Apply ... then 2 g
 * daily") (PR #5077 review).
 * Uses an owned synthetic patient and removes its prescription rows after
 * the browser closes; do not run concurrently with other checks.
 */
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const { enterInstructions, previewText } = require('./rx-prescription-lifecycle-playwright-checks');
const { stageCustomDrugSettled, saveOnly, clearOwnedPrescriptionRows } = require('./rx-stash-patient-isolation-playwright-checks');

/** Compares a parsed dose with the expected value, allowing for the float the server sends for a fraction. */
function sameDose(parsed, expected) {
  return Math.abs(Number(parsed) - expected) < 1e-6;
}

/** True for the page's POST to the given Rx route whose form body carries the given action. */
function isRxActionPost(response, route, action) {
  const request = response.request();
  return request.method() === 'POST' && h.pathOnly(response.url()).endsWith(route)
    && new URLSearchParams(request.postData() || '').get('action') === action;
}

/** Wait for the card to apply this response, even if the dose and duration did not change. */
async function waitForCalculation(rx, key, result) {
  await rx.waitForFunction(({ key, sequence }) =>
    document.getElementById(`calculationAck_${key}`).value === String(sequence),
  { key, sequence: result.calculationSequence });
}

/** Wait for the acknowledgement so the next edit uses the version that accepted this quantity. */
async function typeQuantity(rx, key, text) {
  const field = rx.locator(`#quantity_${key}`);
  if (text === undefined) await field.focus();
  else await field.fill(text);
  const [response] = await Promise.all([
    rx.waitForResponse(r => isRxActionPost(r, '/rx/WriteScript', 'updateQty')
      && new URLSearchParams(r.request().postData()).get('randomId') === String(key)),
    field.blur(),
  ]);
  h.assert(response.status() === 200, `Quantity update answered HTTP ${response.status()}`);
  const updated = await response.json();
  await waitForCalculation(rx, key, updated);
  return updated;
}

async function waitForQuantityReview(rx, card) {
  // The editor pauses immediate Save clicks for one second after clearing a displayed amount.
  await rx.waitForFunction(key => {
    const cleared = document.getElementById('set_' + key)._rxClearedQuantityAt;
    return !cleared || Date.now() - cleared >= 1000;
  }, card);
}

/** Save and Print can be the first click after typing the new strength. */
async function renameProduct(rx, key, name, saveAndPrint = false) {
  const field = rx.locator(`#drugName_${key}`);
  const ack = rx.locator(`#calculationAck_${key}`);
  const previous = Number(await ack.inputValue());
  await field.fill(name);
  const [response, saved] = await Promise.all([
    rx.waitForResponse(r => {
      if (r.request().method() !== 'POST' || !h.pathOnly(r.url()).endsWith('/rx/WriteScript')) return false;
      const data = new URLSearchParams(r.request().postData());
      return data.get('parameterValue') === 'saveCustomName' && data.get('randomId') === String(key)
        && data.get('customName') === name;
    }),
    saveAndPrint && rx.waitForResponse(r => r.request().method() === 'POST'
      && h.pathOnly(r.url()).endsWith('/rx/WriteScript')
      && new URL(r.url()).searchParams.get('parameterValue') === 'updateSaveAllDrugs'),
    saveAndPrint ? rx.locator('#saveButton').click() : field.blur(),
  ]);
  h.assert(response.status() === 200, `Product rename answered HTTP ${response.status()}`);
  const result = await response.json();
  // Opening the saved preview resets the sequence on the new draft. Check the actual submitted version.
  const posted = saved && new URLSearchParams(saved.request().postData());
  const acknowledged = posted ? posted.get(`calculationAck_${key}`) : await ack.inputValue();
  if (posted) {
    h.assert(saved.status() === 200 && posted.get(`drugName_${key}`) === name
      && posted.get(`quantity_${key}`) === result.calQuantity, 'The immediate save sent stale product details');
  }
  h.assert(result.calculationSequence === previous + 1 && Number(acknowledged) === previous + 1
    && await field.inputValue() === name && await field.getAttribute('aria-invalid') !== 'true',
  'The card did not acknowledge the new product and its calculation together');
  return result;
}

/** Check the server response and both ends of the dose range on the actual card. */
async function checkDose(rx, key, result, directions, dose, quantity, typed = false) {
  h.assert(sameDose(result.takeMin, dose) && sameDose(result.takeMax, dose)
    && result.calQuantity === (typed ? '0' : quantity) && Boolean(result.clearCalculatedQuantity) === (!typed && quantity === ''),
  `Incorrect calculation for ${directions}: ${JSON.stringify(result)}`);
  for (const [field, expected] of Object.entries({ instructions: directions, minimum: String(dose),
    maximum: String(dose), quantity })) {
    h.assert(await rx.locator(`#${field}_${key}`).inputValue() === expected,
      `Expected ${field} "${expected}" for ${directions}`);
  }
}

/** Renew one saved medication, changing only the directions. Verify the card and the issued copy. */
async function checkMitteRenewal(s, rx, { original, amount, prn, edited, expected, days }) {
  const name = `${s.marker}-mitte-${days}`;
  const first = await stageCustomDrugSettled(rx, name);
  await typeQuantity(rx, first, amount);
  const initial = await enterInstructions(rx, first, original);
  await waitForCalculation(rx, first, initial);
  h.assert(initial.frequency === '6 times daily' && initial.prn === prn,
    `Incorrect original frequency or PRN flag for ${original}`);
  await saveOnly(rx);
  await rx.locator(`#set_${first}`).waitFor({ state: 'detached' });
  const owned = `demographic_no=${s.patient} AND customName=${h.sqlString(name)}`;
  const issued = s.sql.value(`SELECT drugid FROM drugs WHERE ${owned} AND archived=0`);
  h.assert(/^[1-9]\d*$/.test(issued), 'The original prescription was not saved');
  await rx.locator(`#reRxCheckBox_${issued}`).check();
  await rx.locator('#reRxConfirmBox input[name="stage"]').click();
  const card = rx.locator(`fieldset[data-drug-ref-id="${issued}"]`);
  const key = (await card.locator('[id^="instructions_"]').getAttribute('id')).slice('instructions_'.length);
  const quantity = rx.locator(`#quantity_${key}`);
  h.assert(await quantity.inputValue() === amount, 'ReRx did not carry the original dispensing amount');
  const result = await enterInstructions(rx, key, edited);
  await waitForCalculation(rx, key, result);
  h.assert(await quantity.inputValue() === expected && await rx.locator(`#frequency_${key}`).inputValue() === 'QID'
    && await rx.locator(`#duration_${key}`).inputValue() === days && !result.prn,
  `Incorrect ReRx calculation for ${edited}: ${JSON.stringify(result)}`);
  if (expected !== amount) {
    h.assert(await rx.locator(`#rxCalculationStatus_${key}`).textContent() === `Quantity updated (was ${amount}).`,
      'The renewed card lost its quantity change notice');
  }
  await saveOnly(rx);
  await card.waitFor({ state: 'detached' });
  const rows = s.sql.rows(`SELECT quantity,COALESCE(unitName,''),freqcode,duration,durunit,prn,special
    FROM drugs WHERE ${owned} AND archived=0 AND drugid<>${issued}`);
  h.assert(rows.length === 1 && rows[0].slice(0, 2).join(' ').trim() === expected
    && rows[0].slice(2, 6).join('|') === `QID|${days}|D|0` && rows[0][6].includes(edited),
  `The renewed prescription lost the count, schedule or written directions for ${edited}`);
}

/** Verifies parsed and displayed dose quantities before Save, then checks the persisted original prescription. */
async function workflow(s) {
  s.cleanup(() => clearOwnedPrescriptionRows(s.sql, s.patient, s.marker));
  const chart = await s.chart();
  const rx = await s.popup(chart, chart.locator('#menuTitleRx a').first(), 'rx-strength-quantity');
  // The first case edits the card at once; a late staging response would otherwise replace it.
  const key = await stageCustomDrugSettled(rx, `${s.marker}-manual`);
  const datedDirections = 'Take 1 tab po daily until 11/12';

  await s.step('a calendar date supplies no course length when the dispense quantity is blank', async () => {
    const quantity = rx.locator(`#quantity_${key}`);
    const cleared = await typeQuantity(rx, key, '');
    h.assert(cleared.calQuantity === '', `The cleared dispense count was ${cleared.calQuantity}`);
    const parsed = await enterInstructions(rx, key, datedDirections);
    await waitForCalculation(rx, key, parsed);
    h.assert(sameDose(parsed.takeMin, 1) && sameDose(parsed.takeMax, 1) && parsed.frequency === 'OD'
      && parsed.duration === null && parsed.durationUnit === null && parsed.calQuantity === '0',
    `Incorrect blank-card result for ${datedDirections}: ${JSON.stringify(parsed)}`);
    h.assert(await quantity.inputValue() === '' && await rx.locator(`#duration_${key}`).inputValue() === '',
      'The blank card acquired a quantity or course length from the calendar date');
  });

  await s.step('countable directions respect a deliberately cleared quantity', async () => {
    const directions = 'Take 1 tab BID x 7 days';
    const counted = await enterInstructions(rx, key, directions);
    await waitForCalculation(rx, key, counted);
    await checkDose(rx, key, counted, directions, 1, '', true);
    h.assert(/directions come to 14/.test(counted.quantityNotice), 'The count for the cleared field was lost');
    const echoed = await typeQuantity(rx, key);
    h.assert(echoed.quantityNotice === counted.quantityNotice
      && await rx.locator(`#rxCalculationStatus_${key}`).textContent() === counted.quantityNotice,
    'Leaving the unchanged quantity field cleared the discrepancy');
  });

  // The dose text used to render 1000 as "1,000", which made the quantity update throw; the
  // AJAX path swallowed it and the card never derived a duration from the typed quantity.
  await s.step('updating the quantity after a 1000 mL dose derives a 30-day duration', async () => {
    await enterInstructions(rx, key, 'Take 1000 mL po daily');
    const updated = await typeQuantity(rx, key, '30000');
    h.assert(sameDose(updated.takeMax, 1000) && String(updated.duration) === '30' && updated.durationUnit === 'D'
      && String(updated.calQuantity) === '30000', `Incorrect derived duration: ${JSON.stringify(updated)}`);
    await rx.waitForFunction(({ key, text }) => document.getElementById(`duration_${key}`).value === text,
      { key, text: '30' });
  });

  await s.step('a typed quantity stays, with a note to check it, when the directions cannot be counted', async () => {
    const quantity = rx.locator(`#quantity_${key}`);
    await typeQuantity(rx, key, '45');
    const parsed = await enterInstructions(rx, key, 'Use as discussed');
    h.assert(parsed.calQuantity === '0' && !parsed.clearCalculatedQuantity,
      `Uncountable directions replaced a typed quantity: ${JSON.stringify(parsed)}`);
    await rx.locator(`#rxCalculationStatus_${key}`).filter({ hasText: /^Check the quantity, not calculated: / }).waitFor();
    h.assert(await quantity.inputValue() === '45', 'The typed quantity changed');
    h.assert(await rx.locator(`#set_${key}`).getAttribute('data-calculation-blocked') === null,
      'The note about the quantity blocks Save');
    const directions = 'Take 1 tab BID x 7 days';
    const counted = await enterInstructions(rx, key, directions);
    await waitForCalculation(rx, key, counted);
    await checkDose(rx, key, counted, directions, 1, '45', true);
    h.assert(/directions come to 14/.test(counted.quantityNotice), 'The typed amount has no comparison to the count');
    const echoed = await typeQuantity(rx, key);
    h.assert(echoed.quantityNotice === counted.quantityNotice
      && await rx.locator(`#rxCalculationStatus_${key}`).textContent() === counted.quantityNotice,
    'Leaving the unchanged quantity field cleared the discrepancy');
  });

  // A separate card still belongs to the calculator. Leave the manually owned card alongside it until Save.
  const automatic = await stageCustomDrugSettled(rx, `${s.marker}-strength`);
  // [instruction, takeMin, takeMax, calQuantity, frequency = 'TID', duration = '7', durationUnit = 'D']
  // An empty result explicitly clears the previous quantity. A dose in mg alone gives no tablet count.
  const cases = [
    ['1000 mg po tid x 7 days', 0, 0, ''],
    ['Take 5mg po tid x 7 days', 0, 0, ''],
    ['1 tablet daily x 2 days then 2 tablets daily x 1 day. Max 2 tablets per phase', 1, 1, '4', 'OD', '3'],
    ['1 tablet daily x 2 days then 2 on day 3. Max 2 tablets per course', 1, 1, '', 'OD', '3'],
    ['Max 2 comprimés par phase. 1 tablet daily x 2 days then 2 on day 3', 1, 1, '4', 'OD', '3'],
    ['1 tablet q4 x 7 days', 1, 1, '', ''],
    ['1 tablet q4h x 7 days', 1, 1, '42', 'Q4H'],
    ['1 sachet le soir 1 mois à renouveler 1 fois', 1, 1, '30', 'QPM', '1', 'M'],
    ['Corvasal Coversyl 5 mg 1 comprimé le matin pendant 3 mois', 0, 0, '', '', '3', 'M'],
    ['Lasix Norvasc 1 tablet daily x 7 days', 0, 0, '', '', '7'],
    ['Lasix Furosemide 1 tablet daily x 7 days', 1, 1, '7', 'OD'],
    ['1 tab daily x 2 days, 1 day off x 3 cycles then 1 tab daily x 5 days, 2 days off x 2 cycles', 1, 1, '16', '', '23'],
    ['1 tab daily x 2 days, rest day 3, repeat this cycle twice more then 1 tab daily x 5 days', 1, 1, '11', '', '14'],
    ['1 tab morning x 2 days and 1 tab night x 2 days, rest day 3, repeat this cycle twice more', 1, 1, '12', 'BID', '9'],
    ['1 tab morning x 5 days and 1 tab night x 2 days, rest day 3, repeat this cycle twice more', 1, 1, '', '', null, null],
    ['1 tab each morning days 1-3. Also 1 at night days 2-4', 1, 1, '6', '', '4'],
    ['1 tab daily days 1-2, rest day 3, repeat this cycle twice more', 1, 1, '6', '2 DAYS OF 3', '9'],
    ['1 tab q8h for 36 h, first at start', 1, 1, '5', 'Q8H', '1.5'],
    ['Take 5 mL po tid x 7 days', 5, 5, '105'],
    ['Take 5mL po tid x 7 days', 5, 5, '105'],
    ['Take 5-10mL po tid x 7 days', 5, 10, '210'],
    // Small activity doses may be insulin. The method alone cannot establish a product count.
    ['Take 20 units po tid x 7 days', 0, 0, ''],
    ['20 units po tid x 7 days', 0, 0, ''],
    ['Apply 2g BID x 7 days', 2, 2, '28', 'BID'],
    ['Rub well in 2 g BID x 7 days', 2, 2, '28', 'BID'],
    ['Apply 1/2g BID x 7 days', 0.5, 0.5, '7', 'BID'],
    ['2g TOP. BID x 7 days', 2, 2, '28', 'BID'],
    ['Take 20 IU SC BID x 7 days', 0, 0, '', 'BID'],
    ['20 IU SC BID x 7 days', 0, 0, '', 'BID'],
    ['10-20IU IM BID x 7 days', 0, 0, '', 'BID'],
    ['10 units SC QHS x 7 days then 12 units SC QHS x 7 days', 0, 0, '', 'QHS', '14'],
    ['20 mEq IV daily x 3 days', 0, 0, '', 'OD', '3'],
    ['20 IU per dose PO BID x 7 days', 0, 0, '', 'BID'],
    ['20IU/dose SL BID x 7 days', 0, 0, '', 'BID'],
    ['20 IU qhs x 7 days', 0, 0, '', 'QHS'],
    ['20IU IV qhs x 7 days', 0, 0, '', 'QHS'],
    ['Take 17 g per dose PO daily x 7 days', 0, 0, '', 'OD'],
    ['Take 17g/dose PO daily x 7 days', 0, 0, '', 'OD'],
    ['500 mg per dose PO BID x 7 days', 0, 0, '', 'BID'],
    ['100IU/mL SC BID x 7 days', 0, 0, '', 'BID'],
    ['100IU/5mL IM BID x 7 days', 0, 0, '', 'BID'],
    ['100IU per mL SC BID x 7 days', 0, 0, '', 'BID'],
    ['100units/mL SC BID x 7 days', 0, 0, '', 'BID'],
    ['250mg/5mL PO TID x 7 days', 0, 0, ''],
    ['Take 250 mg per 5 mL TID x 7 days', 0, 0, ''],
    ['Mix medication in 100 mL BID x 7 days', 0, 0, '', 'BID'],
    ['100 mg/5mL PO 10mL TID x 7 days', 10, 10, '210'],
    ['1000 mg PO 2 tablets TID x 7 days', 2, 2, '42'],
    ['250mg/5mL PO 5-10 mL TID x 7 days', 5, 10, '210'],
    ['100units/mL SC 0.5mL BID x 7 days', 0.5, 0.5, '7', 'BID'],
    ['20units SC BID x 7 days', 0, 0, '', 'BID'],
    ['Take 0.5mL po OD x 7 days', 0.5, 0.5, '3.5', 'OD'],
    ['Take 1 tablet PO OD once daily x 7 days', 1, 1, '7', 'OD'],
    // A supply followed by another dose must clear both dose fields and calculate nothing.
    ['7 tablets (1 daily) x 7 days', 0, 0, '', ''],
    ['7 tablets (daily dose: 1 tablet) x 7 days', 0, 0, '', ''],
    ['Take 1 tablet every 6 hours as needed for 7 days. Do not take more than 2 tablets per day.', 1, 1, '14', 'Q6H'],
    ['7 tablets (1 PO OD) x 7 days', 0, 0, '', ''],
    ['Take 1 tablet PO (twice daily) x 7 days', 1, 1, '14', 'BID'],
    ['Take 1 tablet PO (2 times daily) x 7 days', 1, 1, '14', 'BID'],
    ['Take 1 tablet every 6 hours as needed for 7 days. Maximum 2 tablets per 24 hours.', 1, 1, '14', 'Q6H'],
    ['0.5IU SC OD x 7 days', 0, 0, '', 'OD'],
    ['5/6 tab PO daily x 6 days', 5 / 6, 5 / 6, '5', 'OD', '6'],
    ['5/3 tab PO TID x 1 days', 5 / 3, 5 / 3, '5', 'TID', '1'],
    ['500-1000 mg po tid x 7 days', 0, 0, ''],
    ['1000 mg (2 tabs) po tid x 7 days', 2, 2, '42'],
    ['Take 1 1/2 TID x 10 days', 1.5, 1.5, '45', 'TID', '10'],
    ['1 g IV in 100 mL Q8H x 7 days', 0, 0, '', 'Q8H'],
    ['Take 2 tablets (1000 mg) po tid x 7 days', 2, 2, '42'],
    ['1000 mg po 1-2 tid x 7 days', 1, 2, '42'],
    ['Take 1 - 2 tabs po bid x 7 days', 1, 2, '28', 'BID'],
    ['Take 1 tab 3 times daily x 7 days', 1, 1, '21'],
    ['Take 1 tab 2x daily x 7 days', 1, 1, '14', 'BID'],
    ['Take 1 tab PO BID x 5/7', 1, 1, '10', 'BID', '5'],
    ['1 tab po bid x 7 days, take with food', 1, 1, '14', 'BID'],
    ['Take 1 tablet PO BID x 6 days', 1, 1, '12', 'BID', '6'],
    ['Take 1 tablet PO 2 or 3 times a week for 4 weeks', 1, 1, '12', '3 TIMES WEEKLY', '4', 'W'],
    ['Take 1 tablet PO 3 times a week for 4 weeks', 1, 1, '12', '3 TIMES WEEKLY', '4', 'W'],
    ['Take 1 tab po on alternate days x 10 days with food', 1, 1, '5', 'EVERY 2 DAYS', '10'],
    ['Take 2 tabs BID x 5 days then 1 tab BID x 5 days', 2, 2, '30', 'BID', '10'],
    ['Take 2 tabs po bid x 3 days then 1 tab po bid x 3 days then stop', 2, 2, '18', 'BID', '6'],
    ['Take 2 grams po tid x 7 days', 0, 0, ''],
    ['Apply 2 grams BID x 7 days', 2, 2, '28', 'BID'],
    ['Amoxicillin 250 mg/5 mL: take 7.5 mL po tid x 10 days', 7.5, 7.5, '225', 'TID', '10'],
    ['1000 international units po daily x 30 days', 0, 0, '', 'OD', '30'],
    ['1000 mg (2 x 500 mg) po tid x 7 days', 2, 2, '42'],
    ['1000 mg po starting 3/15 bid x 30 days', 0, 0, '', 'BID', '30'],
    ['1000 mg starting 3/15 PO BID x 30 days', 0, 0, '', 'BID', '30'],
    ['1000 mg starting 3-15 PO BID x 30 days', 0, 0, '', 'BID', '30'],
    ['Take 1 tab po if SBP > 140 bid x 30 days', 1, 1, '60', 'BID', '30'],
    ['1000 mg = 2 tabs po bid x 7 days', 2, 2, '28', 'BID'],
    ['Take 1 tab po if SBP >= 140 BID x 30 days', 1, 1, '60', 'BID', '30'],
    ['Take 1 tab po if SBP greater than 140 bid x 30 days', 1, 1, '60', 'BID', '30'],
    // The date contributes no duration. The default quantity of 30 covers 30 once-daily doses (#6400).
    [datedDirections, 1, 1, '30', 'OD', '30'],
    ['Monitor glucose twice weekly; take 1 tablet BID for 7 days', 1, 1, '14', 'BID'],
    ['500 mg, dispense 21 tablets, take 1 tablet PO TID x 7 days', 1, 1, '21'],
    ['Take 1 tablet BID, dispense twice weekly for 4 weeks', 1, 1, '56', 'BID', '4', 'W'],
    ['1 tablet BID x 7 days. Monitor blood pressure twice weekly. Take with food.', 1, 1, '14', 'BID', '7'],
    ['Monitor glucose twice weekly. 1 BID x 7 days', 1, 1, '14', 'BID', '7'],
    ['Take 1 tablet daily for 7 days (check BP, then take 2 tablets daily for 7 days)', 1, 1, '21', 'OD', '14'],
    ['Take 1 tablet daily for 7 days if BP 140-160, twice daily if BP above 160', 1, 1, '', '', null, null],
    ['Take 1 tablet BID (dispense 7 tablets for 7 days)', 1, 1, '', 'BID'],
    ['Take 1 tablet BID (dispense 14 tablets for 7 days)', 1, 1, '14', 'BID'],
    ['Take 1 tablet BID x 7 days (check pressure twice weekly)', 1, 1, '14', 'BID', '7'],
    ['Take 1 tablet BID (check BP before each dose) x 7 days', 1, 1, '14', 'BID', '7'],
    ['Take 1 tablet BID for 7 days. SpO2 three times daily', 1, 1, '14', 'BID', '7'],
    ['Take 1 tablet BID for 7 days. BP checks 2 hours after dose twice weekly', 1, 1, '14', 'BID', '7'],
    ['Take 1 tablet BID x 7 days and check pressure twice weekly', 1, 1, '14', 'BID', '7'],
    ['Take 1 tablet BID x 7 days with BP monitoring twice weekly', 1, 1, '14', 'BID', '7'],
    ['Take 1 tablet BID x 7 days with glucose checks 4 times daily', 1, 1, '14', 'BID', '7'],
    ['Take 1 tablet BID for 7 days to be dispensed twice weekly', 1, 1, '14', 'BID', '7'],
    ['1 test strip, check glucose BID x 7 days', 1, 1, '14', 'BID', '7'],
    ['Take 1 tab 3x day x 4 days', 1, 1, '12', 'TID', '4'],
    // Without a length the default quantity returns. Only its estimated duration changes with frequency.
    ['Take 1 tab 3x day', 1, 1, '30', 'TID', '10'],
    ['Take 1 tab 4x day', 1, 1, '30', 'QID', '7'],
    ['Take 1 tab BID x 1.5 days', 1, 1, '3', 'BID', '1.5'],
    ['Take 1 tab 2x weekly x 14 days', 1, 1, '4', 'TWICE WEEKLY', '14'],
    ['Take 1 tab five times a day x 2 days', 1, 1, '10', '5 TIMES DAILY', '2'],
    ['Take 1 1/2 hr before meals 1 tab po bid x 7 days', 1, 1, '14', 'BID'],
    ['Take 30 min before meals 1 tab po bid x 7 days', 1, 1, '14', 'BID'],
    ['Apply 2 g bid x 2 weeks then 2 g daily x 2 weeks', 2, 2, '84', 'BID', '28'],
    ['1000 mg (1 tablet) po tid x 7 days', 1, 1, '21'],
  ];
  for (const [instruction, minimum, maximum, quantity, frequency = 'TID', duration = '7', durationUnit = 'D'] of cases) {
    const label = quantity === ''
      ? `parsing ${instruction} calculates nothing, empties the quantity and says why`
      : `parsing ${instruction} fills in ${quantity} units`;
    await s.step(label, async () => {
      await rx.locator(`#instructions_${automatic}`).fill(instruction);
      const [response] = await Promise.all([
        rx.waitForResponse(r => isRxActionPost(r, '/rx/UpdateScript', 'parseInstructions')),
        rx.locator(`label[for="jsonDxSearch_${automatic}"]`).click(),
      ]);
      h.assert(response.status() === 200, `Instruction parse answered HTTP ${response.status()}`);
      const parsed = await response.json();
      h.assert(sameDose(parsed.takeMin, minimum) && sameDose(parsed.takeMax, maximum)
        && String(parsed.frequency).toUpperCase() === frequency && parsed.duration === duration
        && parsed.durationUnit === durationUnit && String(parsed.calQuantity) === quantity,
      `Incorrect parsed dose/quantity for ${instruction}: ${JSON.stringify(parsed)}`);
      await waitForCalculation(rx, automatic, parsed);
      h.assert(await rx.locator(`#minimum_${automatic}`).inputValue() === String(parsed.takeMin)
        && await rx.locator(`#duration_${automatic}`).inputValue() === (duration ?? '')
        && await rx.locator(`#quantity_${automatic}`).inputValue() === quantity,
      `Incorrect displayed dose, duration or quantity for ${instruction}`);
      const status = (await rx.locator(`#rxCalculationStatus_${automatic}`).innerText()).trim();
      if (instruction === '1000 mg po tid x 7 days') {
        h.assert(/strength is not known/.test(status), 'A mass alone did not explain the missing product strength');
      }
      h.assert(status === (parsed.policyViolations.join(' ') || parsed.quantityNotice)
        && parsed.quantityNotice.startsWith('Quantity not calculated: ') === (quantity === ''),
        `The card shows "${status}" beside the quantity "${quantity}"`);
      h.assert(s.sql.value(`SELECT COUNT(*) FROM drugs WHERE demographic_no=${s.patient}`) === '0',
        'Editing instructions saved a prescription before Save');
    });
  }

  await s.step('Save stores the explicit tablet count and keeps the other typed quantity', async () => {
    await saveOnly(rx);
    await rx.locator(`#set_${automatic}`).waitFor({ state: 'detached' });
    h.assert(s.sql.value(`SELECT COUNT(*) FROM drugs WHERE demographic_no=${s.patient}
      AND customName=${h.sqlString(`${s.marker}-manual`)} AND quantity='45'`) === '1',
    'Save replaced the typed quantity with a calculated amount');
    const rows = s.sql.rows(`SELECT takemin,takemax,freqcode,duration,durunit,quantity,special
      FROM drugs WHERE demographic_no=${s.patient} AND customName=${h.sqlString(`${s.marker}-strength`)}`);
    h.assert(rows.length === 1, 'Save did not create exactly one owned prescription');
    const [minimum, maximum, frequency, duration, unit, quantity, special] = rows[0];
    h.assert(Number(minimum) === 1 && Number(maximum) === 1 && frequency.toUpperCase() === 'TID'
      && duration === '7' && unit === 'D' && quantity === '21'
      && special.includes('1000 mg (1 tablet) po tid x 7 days'), 'Saved dose, instructions, or quantity is incorrect');
  });

  await s.step('a repeat stays within its cycle and a typed quantity counts overlapping days once', async () => {
    const name = `${s.marker}-elapsed`;
    const card = await stageCustomDrugSettled(rx, name);
    const cycle = '1 tab daily days 1-2, rest day 3, repeat this cycle twice more. Then 1 tab daily x 5 days';
    const mixed = await enterInstructions(rx, card, cycle);
    await waitForCalculation(rx, card, mixed);
    h.assert(mixed.duration === '14' && mixed.durationUnit === 'D' && !mixed.frequency
      && await rx.locator(`#quantity_${card}`).inputValue() === '11', 'The repeat was applied to the following five days');
    const text = '1 tab each morning days 1-3. Also 1 at night days 2-4 then 1 tab daily';
    await waitForCalculation(rx, card, await enterInstructions(rx, card, text));
    const covered = await typeQuantity(rx, card, '10');
    h.assert(covered.duration === '8' && covered.durationUnit === 'D'
      && await rx.locator(`#duration_${card}`).inputValue() === '8', 'Shared treatment days were counted twice');
    await waitForQuantityReview(rx, card);
    await saveOnly(rx);
    await rx.locator(`#set_${card}`).waitFor({ state: 'detached' });
    const rows = s.sql.rows(`SELECT quantity,duration,durunit,special FROM drugs WHERE demographic_no=${s.patient}
      AND customName=${h.sqlString(name)} AND archived=0`);
    h.assert(rows.length === 1 && rows[0][0] === '10' && rows[0][1] === '8' && rows[0][2] === 'D'
      && rows[0][3].includes(text), 'The saved elapsed days or directions changed');
  });

  await s.step('a French taper keeps the overall end and clears a stale total when the last step is ambiguous', async () => {
    const card = await stageCustomDrugSettled(rx, `${s.marker}-ordinal`);
    const first = '1 comprimé matin midi et soir le premier jour puis 1 comprimé matin et soir le deuxième jour puis ';
    const complete = first + 'à partir du troisième jour 1 comprimé par jour pour un total de 10 jours';
    const result = await enterInstructions(rx, card, complete);
    await waitForCalculation(rx, card, result);
    h.assert(result.duration === '10' && result.durationUnit === 'D'
      && await rx.locator(`#quantity_${card}`).inputValue() === '13', 'The total included the first two days twice');
    const unclear = first + '1 comprimé par jour tous les jours pendant 10 jours';
    const changed = await enterInstructions(rx, card, unclear);
    await waitForCalculation(rx, card, changed);
    h.assert(await rx.locator(`#quantity_${card}`).inputValue() === '' && changed.quantityNotice.includes('pendant 10 jours')
      && !Number(changed.duration), 'The previous duration or quantity survived a disputed ending');
    h.assert(await rx.locator(`#rxCalculationStatus_${card} mark`).textContent() === 'pendant 10 jours',
      'The disputed duration was not highlighted');
    await typeQuantity(rx, card, '15');
    await waitForQuantityReview(rx, card);
    await saveOnly(rx);
    await rx.locator(`#set_${card}`).waitFor({ state: 'detached' });
    const saved = s.sql.rows(`SELECT quantity,special FROM drugs WHERE demographic_no=${s.patient}
      AND customName=${h.sqlString(s.marker + '-ordinal')} AND archived=0`);
    h.assert(saved.length === 1 && saved[0][0] === '15' && saved[0][1].includes(unclear),
      'Manual supply or original French directions lost after review');
  });

  await s.step('a bottle label stays separate from the administered volume and a typed package', async () => {
    const name = `${s.marker}-bottle`;
    const card = await stageCustomDrugSettled(rx, name);
    const text = 'solution buvable flacon de 60 millilitres 1 millilitre par jour pendant 3 semaines';
    const measured = await enterInstructions(rx, card, text);
    await waitForCalculation(rx, card, measured);
    h.assert(sameDose(measured.takeMax, 1) && String(measured.calQuantity) === '21',
      'The 60 mL bottle was used as a dose');
    await typeQuantity(rx, card, '1 bottle');
    const longer = text.replace('3 semaines', '4 semaines');
    const updated = await enterInstructions(rx, card, longer);
    await waitForCalculation(rx, card, updated);
    h.assert(await rx.locator(`#quantity_${card}`).inputValue() === '1 bottle', 'The manual bottle count changed');
    await saveOnly(rx);
    await rx.locator(`#set_${card}`).waitFor({ state: 'detached' });
    const rows = s.sql.rows(`SELECT quantity,unitName,special FROM drugs WHERE demographic_no=${s.patient}
      AND customName=${h.sqlString(name)} AND archived=0`);
    h.assert(rows.length === 1 && rows[0][0] === '1' && rows[0][1] === 'bottle' && rows[0][2].includes(longer),
      'The saved package or directions changed');
  });

  await s.step('ReRx keeps a seven-day Mitte when q4 times per day replaces six times daily', () =>
    checkMitteRenewal(s, rx, {
      original: 'Percocet 1 tab po 6 times per day - may release today', amount: '7 days', prn: false,
      edited: 'Percocet 1-2 tab po q4 times per day mitte 7 days', expected: '7 days', days: '7',
    }));

  await s.step('ReRx replaces 240 with 120 for a 30-day Mitte released every 28 days', () =>
    checkMitteRenewal(s, rx, {
      original: 'Percocet 1-2 tab po q6times per day prn', amount: '240', prn: true,
      edited: 'Percocet 1 tab po 4 times per day, mitte 30 days q28 days', expected: '120', days: '30',
    }));

  await s.step('a product measured in micrograms cannot supply a dose in IU', async () => {
    const name = `${s.marker} Levothyroxine 25 mcg`;
    const card = await stageCustomDrugSettled(rx, name);
    const comparable = 'Take 25 mcg daily x 30 days';
    await checkDose(rx, card, await enterInstructions(rx, card, comparable), comparable, 1, '30');
    const mismatch = 'Take 1000 IU daily x 30 days';
    for (const directions of ['Take 1000 IU (2 tabs) daily x 7 days', mismatch]) {
      const result = await enterInstructions(rx, card, directions);
      await checkDose(rx, card, result, directions, 0, '');
      h.assert(result.frequency === 'OD' && result.duration === (directions === mismatch ? '30' : '7')
        && /strength/i.test(result.quantityNotice)
        && await rx.locator(`#rxCalculationStatus_${card}`).innerText() === result.quantityNotice,
      'The card lost the course or did not explain the incompatible strength');
    }
    await saveOnly(rx);
    await rx.locator(`#set_${card}`).waitFor({ state: 'detached' });
    h.assert(s.sql.value(`SELECT COUNT(*) FROM drugs WHERE demographic_no=${s.patient}
      AND customName=${h.sqlString(name)} AND takemin=0 AND takemax=0 AND quantity IS NULL
      AND duration='30' AND freqcode='OD' AND special LIKE ${h.sqlString(`%${mismatch}%`)}
      AND special NOT LIKE '%Qty:%'`) === '1', 'An unsupported conversion reached the saved dose or quantity');
  });

  const massDirections = 'Take 1000 mg BID x 7 days';
  await s.step('a retyped quantity of 28 survives a change to 1000 mg with a review notice', async () => {
    const card = await stageCustomDrugSettled(rx, `${s.marker} manual 500 mg`);
    await checkDose(rx, card, await enterInstructions(rx, card, massDirections), massDirections, 2, '28');
    // Claim the exact generated value. Comparing just the two numbers cannot determine ownership.
    await rx.locator(`#quantity_${card}`).fill('');
    await typeQuantity(rx, card, '28');
    const name = `${s.marker} manual 1000 mg`;
    const renamed = await renameProduct(rx, card, name);
    await checkDose(rx, card, renamed, massDirections, 1, '28', true);
    h.assert(/check.*quantity/i.test(renamed.quantityNotice)
      && await rx.locator(`#rxCalculationStatus_${card}`).innerText() === renamed.quantityNotice,
    'The product change did not prompt review of the retained quantity');
    await saveOnly(rx);
    await rx.locator(`#set_${card}`).waitFor({ state: 'detached' });
    h.assert(s.sql.value(`SELECT COUNT(*) FROM drugs WHERE demographic_no=${s.patient}
      AND customName=${h.sqlString(name)} AND takemin=1 AND takemax=1 AND quantity='28'`) === '1',
    'Save lost the typed quantity or retained the old dose');
  });

  await s.step('count scheduled days and accept a manual quantity when a partial week has no start', async () => {
    const name = `${s.marker}-calendar`;
    const card = await stageCustomDrugSettled(rx, name);
    const partial = '1 drop OU BID on Mondays and Tuesdays for 10 days';
    for (const [text, quantity] of [
      [`${partial} starting Monday`, '16'],
      ['1 drop OU BID on Mondays and Fridays for 11 days starting Monday', '12'],
      ['1 drop OU BID on weekdays for 10 days starting Monday', '32'],
      ['1 drop OU BID on weekdays for 10 days starting Friday', '24'],
      ['1 drop OU BID on Mondays and Tuesdays for 14 days', '16'],
    ]) {
      const result = await enterInstructions(rx, card, text);
      await waitForCalculation(rx, card, result);
      await checkDose(rx, card, result, text, 1, quantity);
      h.assert(result.route === 'OU' && !result.policyViolations.length, `Unexpected eye clarification for ${text}`);
    }
    const unresolved = await enterInstructions(rx, card, partial);
    await waitForCalculation(rx, card, unresolved);
    await checkDose(rx, card, unresolved, partial, 1, '');
    h.assert(unresolved.duration === '10' && !unresolved.policyViolations.length
      && /days without a dose/.test(unresolved.quantityNotice),
    'An incomplete weekly schedule did not explain the missing count');

    // A missing start prevents a count. A genuinely ambiguous site or frequency also prevents Save.
    const ambiguous = await enterInstructions(rx, card, '1 drop OD x 7 days');
    await waitForCalculation(rx, card, ambiguous);
    await typeQuantity(rx, card, '12');
    const alerts = await h.withExpectedDialogs(rx, () => rx.locator('#saveOnlyButton').click());
    h.assert(alerts.length === 1 && alerts[0].type === 'alert' && /site and frequency/i.test(alerts[0].text)
      && s.sql.value(`SELECT COUNT(*) FROM drugs WHERE demographic_no=${s.patient} AND customName=${h.sqlString(name)}`) === '0',
    'Typing a quantity bypassed an ambiguous eye direction');
    const manual = await enterInstructions(rx, card, partial);
    await waitForCalculation(rx, card, manual);
    await checkDose(rx, card, manual, partial, 1, '12', true);
    h.assert(await rx.locator(`#set_${card}`).getAttribute('data-calculation-blocked') === null,
      'A missing calendar start blocked a manual quantity');
    await saveOnly(rx);
    await rx.locator(`#set_${card}`).waitFor({ state: 'detached' });
    h.assert(s.sql.value(`SELECT COUNT(*) FROM drugs WHERE demographic_no=${s.patient}
      AND customName=${h.sqlString(name)} AND quantity='12' AND special LIKE ${h.sqlString(`%${partial}%`)}`) === '1',
    'Save lost the uncounted weekly schedule or the manual quantity');
  });

  const name = `${s.marker}-drops`;
  const directions = '1 drop OD QID x 7 days';
  const card = await stageCustomDrugSettled(rx, name);
  await s.step('clarify an ambiguous eye direction before issuing the drop order', async () => {
    await enterInstructions(rx, card, '1 drop OS, BID x 7 days. Monitor glucose OD');
    await rx.waitForFunction(key => document.getElementById(`quantity_${key}`).value === '14', card);
    h.assert(await rx.locator(`#route_${card}`).inputValue() === 'OS', 'The left-eye course lost its site');
    // A leading product name must not obscure a bilateral site before the dose.
    for (const [text, route, quantity, clarify = false] of [
      ['1 drop per eye BID x 1 day. Maximum 2 drops per eye per day', 'OU', '4'],
      ['Maximum 2 gouttes par œil par jour. 1 goutte par œil BID pendant 1 jour', 'OU', '4'],
      ['1 drop per eye BID x 1 day. Maximum 2 drops in each eye per day', 'OU', '4'],
      ['Maximum 2 gouttes par jour dans chaque œil. 1 drop per eye BID x 1 day', 'OU', '4'],
      ['1 drop in right eye BID x 1 day. Éviter l’œil gauche. Max 2 drops in each eye per day', 'OD', '2'],
      ['1 drop per eye BID x 1 day. Exclude left eye. Max 2 drops in each eye per day', '', '', true],
      ['1 drop per eye BID x 1 day. Maximum 2 drops per administration', 'OU', '4'],
      ['1 drop per eye BID x 1 day. Maximum 2 drops at once', 'OU', '4'],
      ['OU 1 goutte BID x 7 jours', 'OU', '28'],
      ['Tobramycin in each eye 1 drop BID x 7 days', 'OU', '28'],
      ["tobramycine dans l'œil gauche 1 goutte matin et soir pendant 1 semaine", 'OS', '14'],
      ['tobramycine dans chaque œil 1 goutte matin et soir pendant 1 semaine', 'OU', '28'],
      ["tobramycine dans l'œil droit 1 goutte matin et soir pendant 1 semaine", 'OD', '14'],
      ["tobramycine dans l'œil gauche et l'œil droit 1 goutte matin et soir pendant 1 semaine", 'OU', '28'],
      ["tobramycine dans l'œil gauche ou l'œil droit 1 goutte matin et soir pendant 1 semaine", '', ''],
      ['1 drop BID x 7 days in the left eye and the right', 'OU', '28'],
      ["Instiller une goutte 2 fois par jour pendant 7 jours dans l’œil gauche et le droit", 'OU', '28'],
      ['1 gtt L & R eyes BID x 7j', 'OU', '28'],
      ['1 gtt L. & R. eyes BID x 7j', 'OU', '28'],
      ["dans l'œil gauche ou droit 1 goutte matin et soir pendant 1 semaine", '', '', true],
      ['1 drop OD QAM and 1 drop OS QHS x 7 days', 'OU', '14'],
      ['1 drop OD QAM and OS QHS x 7 days', '', '', true],
      ["Instiller 1 goutte dans l'œil droit le matin et dans l'œil gauche le soir pendant 7 jours", '', '', true],
    ]) {
      const result = await enterInstructions(rx, card, text);
      await waitForCalculation(rx, card, result);
      await checkDose(rx, card, result, text, 1, quantity);
      h.assert(result.route === route && await rx.locator(`#route_${card}`).inputValue() === route,
        `The returned or displayed route differed for ${text}`);
      const blocked = await rx.locator(`#set_${card}`).getAttribute('data-calculation-blocked');
      const expectedPolicy = clarify
        ? result.policyViolations.length === 1 && /separate directions/i.test(result.policyViolations[0])
        : result.policyViolations.length === 0;
      h.assert(expectedPolicy && blocked === (clarify ? 'true' : null),
        `Unexpected clarification for ${text}: ${JSON.stringify(result.policyViolations)} (blocked=${blocked})`);
    }
    await enterInstructions(rx, card, 'Instill 1 drop in each eye BID x 7 days then instill 1 drop daily x 3 days');
    await rx.waitForFunction(key => document.getElementById(`quantity_${key}`).value === '34', card);
    const sideLimit = 'Max 2 gouttes/jour dans l’œil gauche';
    const disputed = `1 drop per eye BID x 1 day. ${sideLimit}`;
    const review = await enterInstructions(rx, card, disputed);
    await waitForCalculation(rx, card, review);
    h.assert(review.clearCalculatedQuantity && !review.policyViolations.length
      && await rx.locator(`#quantity_${card}`).inputValue() === ''
      && await rx.locator(`#instructions_${card}`).inputValue() === disputed
      && await rx.locator(`#route_${card}`).inputValue() === 'OU'
      && await rx.locator(`#rxCalculationStatus_${card} mark`).textContent() === sideLimit,
    'A side in the limit changed the prescribed sites or lost the wording to review');
    const shared = await enterInstructions(rx, card, 'Instill 1 drop twice daily in the right and left eyes for 7 days');
    h.assert(shared.route === 'OU' && shared.calQuantity === '28', 'The shared schedule lost a treated eye');
    await rx.waitForFunction(key => document.getElementById(`quantity_${key}`).value === '28', card);
    await enterInstructions(rx, card, 'Instill 2 drops split evenly (1 drop in each eye) BID x 7 days');
    await rx.waitForFunction(key => document.getElementById(`quantity_${key}`).value === '28', card);
    h.assert(await rx.locator(`#route_${card}`).inputValue() === 'OU', 'Allocated drops lost their bilateral site');
    const taper = 'Instill 1 drop in each eye twice daily for 7 days then 1 drop daily for 3 days';
    // A drop count written after a taper is the whole course's total (0329612123): 28 + 6 = 34 is accepted, while the
    // second step's own 6, read as a step total before that change, now conflicts with the course and calculates nothing.
    await enterInstructions(rx, card, `${taper} (34 drops total)`);
    await rx.waitForFunction(key => document.getElementById(`quantity_${key}`).value === '34', card);
    const mismatch = await enterInstructions(rx, card, `${taper} (6 drops total)`);
    h.assert(mismatch.clearCalculatedQuantity === true, 'A total that conflicts with the whole taper course was accepted');
    await rx.waitForFunction(key => document.getElementById(`quantity_${key}`).value === '', card);
    await enterInstructions(rx, card, 'Instill 1 drop in both eyes twice daily for 7 days, then stop. Recheck in 2 weeks.');
    await rx.waitForFunction(key => document.getElementById(`quantity_${key}`).value === '28', card);
    await enterInstructions(rx, card, 'Instill 1 drop in the right eye 2× daily for 7 days');
    await rx.waitForFunction(key => document.getElementById(`quantity_${key}`).value === '14', card);
    await enterInstructions(rx, card, '1 drop in the right eye BID x 7 days then review in 2 weeks');
    await rx.waitForFunction(key => document.getElementById(`quantity_${key}`).value === '14', card);
    h.assert(await rx.locator(`#route_${card}`).inputValue() === 'OD', 'Review instructions changed the treated eye');
    await enterInstructions(rx, card, '1 drop in each eye BID x 7 days; dispense 28 drops total');
    await rx.waitForFunction(key => document.getElementById(`quantity_${key}`).value === '28', card);
    h.assert(await rx.locator(`#route_${card}`).inputValue() === 'OU', 'The bilateral course lost its site');
    const conflict = 'Instill 1 drop in each eye (3 drops total per dose) BID x 7 days';
    const rejected = await enterInstructions(rx, card, conflict);
    h.assert(rejected.clearCalculatedQuantity === true && rejected.calQuantity === '',
      'A contradictory per-eye total must clear the previous calculation');
    await rx.locator(`#rxCalculationStatus_${card}`).filter({ hasText: /total drop count/ }).waitFor();
    h.assert(await rx.locator(`#instructions_${card}`).inputValue() === conflict, 'The disputed allocation changed');
    h.assert(await rx.locator(`#quantity_${card}`).inputValue() === '', 'The disputed allocation retained a quantity');

    const single = '1 drop into the right eye BID x 7 days, do not use in left eye';
    await enterInstructions(rx, card, single);
    await rx.waitForFunction(key => document.getElementById(`quantity_${key}`).value === '14', card);
    h.assert(await rx.locator(`#route_${card}`).inputValue() === 'OD', 'A warning changed the treated eye');
    h.assert(await rx.locator(`#instructions_${card}`).inputValue() === single, 'The eye warning was lost');
    const wrongTotal = await enterInstructions(rx, card, '1 drop OD BID x 7 days (28 drops total) then stop');
    h.assert(wrongTotal.clearCalculatedQuantity === true && wrongTotal.calQuantity === '',
      'A conflicting course total must clear the previous calculation');
    await enterInstructions(rx, card, '1 drop OD BID x 7 days (14 drops total), then stop');
    await rx.waitForFunction(key => document.getElementById(`quantity_${key}`).value === '14', card);
    h.assert(await rx.locator(`#route_${card}`).inputValue() === 'OD', 'The course total changed the treated eye');

    // Exercise each placement of the shared eye label, including an implied second drop unit.
    for (const paired of [
      'Instill 1 drop in the right eye and 1 drop in the left eye twice daily for 7 days',
      'Instill 1 drop in the right eye and 1 in the left twice daily for 7 days',
      'Instill 1 drop in the right and 1 drop in the left eye twice daily for 7 days',
    ]) {
      await enterInstructions(rx, card, paired);
      await rx.waitForFunction(key => document.getElementById(`quantity_${key}`).value === '28', card);
      h.assert(await rx.locator(`#route_${card}`).inputValue() === 'OU', 'Two equal named doses lost the bilateral site');
      const split = paired.replace('and 1 drop', 'and 2 drops').replace('and 1 in', 'and 2 in');
      const separate = await enterInstructions(rx, card, split);
      // Three drops per administration, twice a day for seven days. Neither eye's dose applies to both.
      h.assert(separate.calQuantity === '42' && !separate.policyViolations.length,
        'The separate right and left doses did not add up to 42 drops');
      await rx.waitForFunction(key => document.getElementById(`quantity_${key}`).value === '42', card);
      h.assert(await rx.locator(`#instructions_${card}`).inputValue() === split, 'The unequal eye doses changed');
    }

    const weekly = await enterInstructions(rx, card, 'Instill 1 drop OD twice weekly x 4 weeks; review in 7 days');
    h.assert(weekly.frequency === 'twice weekly' && String(weekly.duration) === '4'
      && weekly.durationUnit === 'W' && String(weekly.calQuantity) === '8',
    'The review interval changed the twice-weekly course');
    await rx.waitForFunction(key => document.getElementById(`quantity_${key}`).value === '8', card);
    h.assert(await rx.locator(`#route_${card}`).inputValue() === 'OD', 'The weekly course lost its right-eye site');
    const ambiguous = '1 drop OD x 7 days';
    await enterInstructions(rx, card, ambiguous);
    await rx.locator(`#rxCalculationStatus_${card}`).filter({ hasText: /site and frequency/ }).waitFor();
    h.assert(await rx.locator(`#instructions_${card}`).inputValue() === ambiguous, 'The entered directions changed');
    h.assert(await rx.locator(`#quantity_${card}`).inputValue() === '', 'The earlier calculated quantity is still displayed');
    await enterInstructions(rx, card, directions);
    await rx.waitForFunction(key => document.getElementById(`quantity_${key}`).value === '28', card);
    for (const [field, expected] of Object.entries({route: 'OD', frequency: 'QID', duration: '7', quantity: '28'})) {
      h.assert(await rx.locator(`#${field}_${card}`).inputValue() === expected, `Incorrect ${field} on the prescription card`);
    }
  });

  await s.step('Save and Print on a strength edit replaces 28 tablets with 14 and keeps the other card', async () => {
    const original = `${s.marker} Metformin 500 mg`;
    const replacement = `${s.marker} Metformin 1000 mg`;
    const card = await stageCustomDrugSettled(rx, original);
    await checkDose(rx, card, await enterInstructions(rx, card, massDirections), massDirections, 2, '28');
    const incompatible = await renameProduct(rx, card, `${s.marker} Metformin 750 mg`);
    await checkDose(rx, card, incompatible, massDirections, 0, '');
    h.assert(/strength/i.test(incompatible.quantityNotice), 'The unusable strength has no explanation');
    await checkDose(rx, card, await renameProduct(rx, card, original), massDirections, 2, '28');
    const renamed = await renameProduct(rx, card, replacement, true);
    await checkDose(rx, card, renamed, massDirections, 1, '14');
    const checkPreview = async () => {
      const text = await previewText(rx, [name, directions, replacement, massDirections]);
      for (const [product, instruction, amount] of [[name, directions, '28'], [replacement, massDirections, '14']]) {
        const start = text.indexOf(product);
        const end = text.indexOf(s.marker, start + product.length);
        const order = text.slice(start, end < 0 ? undefined : end);
        h.assert(start >= 0 && order.includes(instruction) && /(?:Qty|Quantity)\s*:\s*(\d+)\b/i.exec(order)?.[1] === amount,
          `The print preview lost the directions or quantity ${amount} for ${product}`);
      }
      h.assert(!text.includes(original), 'The previous product is still on the prescription');
    };
    await checkPreview();
    const rows = s.sql.rows(`SELECT route,freqcode,duration,durunit,quantity,script_no FROM drugs
      WHERE demographic_no=${s.patient} AND customName=${h.sqlString(name)}`);
    h.assert(rows.length === 1 && rows[0].slice(0, 5).join('|') === 'OD|QID|7|D|28',
      'The stored order does not match the right eye, QID seven-day course');
    const scriptId = rows[0][5];
    h.assert(/^[1-9]\d*$/.test(scriptId), 'The saved right-eye course has no prescription number');
    const saved = s.sql.rows(`SELECT drugid,takemin,takemax,freqcode,duration,durunit,quantity,special FROM drugs
      WHERE demographic_no=${s.patient} AND script_no=${scriptId} AND customName=${h.sqlString(replacement)}`);
    h.assert(saved.length === 1 && Number(saved[0][1]) === 1 && Number(saved[0][2]) === 1
      && saved[0].slice(3, 7).join('|') === 'BID|7|D|14' && saved[0][7].includes(massDirections)
      && !saved[0][7].includes(original) && !/Qty\s*:\s*28\b/i.test(saved[0][7]),
    'The saved medication retained its previous strength, dose or quantity');
    await rx.reload({ waitUntil: 'networkidle' });
    const profile = await rx.locator(`#prescrip_${saved[0][0]}`).innerText();
    h.assert(profile.includes(replacement) && profile.includes(massDirections) && /Qty\s*:\s*14\b/i.test(profile),
      'The reopened profile lost the edited strength, directions or quantity');
    await rx.locator('a').filter({ hasText: /^Reprint$/ }).first().click();
    await rx.locator(`#reprint a[onclick*="reprint2('${scriptId}')"]`).first().click();
    await checkPreview();
  });
}

if (require.main === module) runWorkflow('rx-strength-quantity', workflow);
module.exports = { workflow };
