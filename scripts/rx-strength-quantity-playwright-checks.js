#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Issue #3876: Schedule > patient master record > E-Chart > Rx > Custom Drug >
 * Instructions > Save. Verify the parser's AJAX response, displayed quantity,
 * and persisted prescription. A custom drug has no product strength to divide
 * by, so a strength defaults to one unit per dose and a strength range keeps
 * its proportions; an explicit count, volume or gram per-dose amount keeps
 * its value, a vehicle volume is not a dose, and a concentration alone
 * calculates nothing. A card whose directions calculate nothing empties a
 * quantity that CARLOS filled in and says why, brings the default quantity
 * back when only the length of treatment is missing, and never touches a
 * quantity the prescriber typed (PR #7327). An amount typed
 * in units or IU is a dose only directly after Take, Apply or Rub well in, as
 * in OSCAR 19; without one, alone or as a step of a sequence, it calculates
 * nothing. The quantity
 * update after a 1000-unit dose derives the duration, a spaced range, written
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

/** Verifies parsed and displayed dose quantities before Save, then checks the persisted original prescription. */
async function workflow(s) {
  s.cleanup(() => clearOwnedPrescriptionRows(s.sql, s.patient, s.marker));
  const chart = await s.chart();
  const rx = await s.popup(chart, chart.locator('#menuTitleRx a').first(), 'rx-strength-quantity');
  // The first case edits the card at once; a late staging response would otherwise replace it.
  const key = await stageCustomDrugSettled(rx, `${s.marker}-strength`);
  const datedDirections = 'Take 1 tab po daily until 11/12';

  await s.step('a calendar date supplies no course length when the dispense quantity is blank', async () => {
    const quantity = rx.locator(`#quantity_${key}`);
    await quantity.fill('');
    const [response] = await Promise.all([
      rx.waitForResponse(r => isRxActionPost(r, '/rx/WriteScript', 'updateQty')),
      quantity.blur(),
    ]);
    h.assert(response.status() === 200, `Clearing quantity answered HTTP ${response.status()}`);
    const cleared = await response.json();
    h.assert(cleared.calQuantity === '0', `The cleared dispense count was ${cleared.calQuantity}`);
    await rx.waitForFunction(({ key, sequence }) =>
      document.getElementById(`calculationAck_${key}`).value === String(sequence),
    { key, sequence: cleared.calculationSequence });
    const parsed = await enterInstructions(rx, key, datedDirections);
    h.assert(sameDose(parsed.takeMin, 1) && sameDose(parsed.takeMax, 1) && parsed.frequency === 'OD'
      && parsed.duration === '0' && parsed.durationUnit === 'D' && parsed.calQuantity === '0',
    `Incorrect blank-card result for ${datedDirections}: ${JSON.stringify(parsed)}`);
    h.assert(await quantity.inputValue() === '' && await rx.locator(`#duration_${key}`).inputValue() === '0',
      'The blank card acquired a quantity or course length from the calendar date');
  });

  // The dose text used to render 1000 as "1,000", which made the quantity update throw; the
  // AJAX path swallowed it and the card never derived a duration from the typed quantity.
  await s.step('updating the quantity after a 1000-unit dose derives a 30-day duration', async () => {
    await rx.locator(`#instructions_${key}`).fill('Take 1000 units po daily');
    await Promise.all([
      rx.waitForResponse(r => isRxActionPost(r, '/rx/UpdateScript', 'parseInstructions')),
      rx.locator(`label[for="jsonDxSearch_${key}"]`).click(),
    ]);
    const quantity = rx.locator(`#quantity_${key}`);
    await quantity.fill('30000');
    const [response] = await Promise.all([
      rx.waitForResponse(r => isRxActionPost(r, '/rx/WriteScript', 'updateQty')),
      quantity.blur(),
    ]);
    h.assert(response.status() === 200, `Quantity update answered HTTP ${response.status()}`);
    const updated = await response.json();
    h.assert(sameDose(updated.takeMax, 1000) && String(updated.duration) === '30' && updated.durationUnit === 'D'
      && String(updated.calQuantity) === '30000', `Incorrect derived duration: ${JSON.stringify(updated)}`);
    await rx.waitForFunction(({ key, text }) => document.getElementById(`duration_${key}`).value === text,
      { key, text: '30' });
  });

  await s.step('a typed quantity stays, with a note to check it, when the directions cannot be counted', async () => {
    const quantity = rx.locator(`#quantity_${key}`);
    await quantity.fill('45');
    await Promise.all([
      rx.waitForResponse(r => isRxActionPost(r, '/rx/WriteScript', 'updateQty')),
      quantity.blur(),
    ]);
    const parsed = await enterInstructions(rx, key, 'Use as discussed');
    h.assert(parsed.calQuantity === '0' && parsed.clearCalculatedQuantity === false,
      `Uncountable directions replaced a typed quantity: ${JSON.stringify(parsed)}`);
    await rx.locator(`#rxCalculationStatus_${key}`).filter({ hasText: /^Check the quantity, not calculated: / }).waitFor();
    h.assert(await quantity.inputValue() === '45', 'The typed quantity changed');
    h.assert(await rx.locator(`#set_${key}`).getAttribute('data-calculation-blocked') === null,
      'The note about the quantity blocks Save');
  });

  // [instruction, takeMin, takeMax, calQuantity, frequency = 'TID', duration = '7', durationUnit = 'D']
  // The first case replaces the typed quantity by a calculated one. After it, a '' calQuantity means that nothing
  // was calculated and the page must empty the field, and '30' the default quantity.
  const cases = [
    ['1000 mg po tid x 7 days', 1, 1, '21'],
    ['Take 5mg po tid x 7 days', 1, 1, '21'],
    ['Take 5 mL po tid x 7 days', 5, 5, '105'],
    ['Take 5mL po tid x 7 days', 5, 5, '105'],
    ['Take 5-10mL po tid x 7 days', 5, 10, '210'],
    // An amount typed in units or IU is a dose only directly after Take, Apply or Rub well in, as in
    // OSCAR 19; without one the prescriber sets the quantity (PR #7327).
    ['Take 20 units po tid x 7 days', 20, 20, '420'],
    ['20 units po tid x 7 days', 0, 0, ''],
    ['Apply 2g BID x 7 days', 2, 2, '28', 'BID'],
    ['Rub well in 2 g BID x 7 days', 2, 2, '28', 'BID'],
    ['Apply 1/2g BID x 7 days', 0.5, 0.5, '7', 'BID'],
    ['2g TOP. BID x 7 days', 2, 2, '28', 'BID'],
    ['Take 20 IU SC BID x 7 days', 20, 20, '280', 'BID'],
    ['20 IU SC BID x 7 days', 0, 0, '', 'BID'],
    ['10-20IU IM BID x 7 days', 0, 0, '', 'BID'],
    ['10 units SC QHS x 7 days then 12 units SC QHS x 7 days', 0, 0, '', 'QHS', '14'],
    ['20 mEq IV daily x 3 days', 20, 20, '60', 'OD', '3'],
    ['20 IU per dose PO BID x 7 days', 0, 0, '', 'BID'],
    ['20IU/dose SL BID x 7 days', 0, 0, '', 'BID'],
    ['20 IU qhs x 7 days', 0, 0, '', 'QHS'],
    ['20IU IV qhs x 7 days', 0, 0, '', 'QHS'],
    ['Take 17 g per dose PO daily x 7 days', 17, 17, '119', 'OD'],
    ['Take 17g/dose PO daily x 7 days', 17, 17, '119', 'OD'],
    ['500 mg per dose PO BID x 7 days', 1, 1, '14', 'BID'],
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
    ['Take 0.5mL po OD x 7 days', 0.5, 0.5, '4', 'OD'],
    ['Take 1 tablet PO OD once daily x 7 days', 1, 1, '7', 'OD'],
    // A supply followed by another dose must clear both dose fields and calculate nothing.
    ['7 tablets (1 daily) x 7 days', 0, 0, '', ''],
    ['7 tablets (daily dose: 1 tablet) x 7 days', 0, 0, '', ''],
    ['Take 1 tablet every 6 hours as needed for 7 days. Do not take more than 2 tablets per day.', 1, 1, '', 'Q6H'],
    ['7 tablets (1 PO OD) x 7 days', 0, 0, '', ''],
    ['Take 1 tablet PO (twice daily) x 7 days', 1, 1, '14', 'BID'],
    ['Take 1 tablet PO (2 times daily) x 7 days', 1, 1, '14', 'BID'],
    ['Take 1 tablet every 6 hours as needed for 7 days. Maximum 2 tablets per 24 hours.', 1, 1, '', 'Q6H'],
    ['0.5IU SC OD x 7 days', 0, 0, '', 'OD'],
    ['5/6 tab PO daily x 6 days', 5 / 6, 5 / 6, '5', 'OD', '6'],
    ['5/3 tab PO TID x 1 days', 5 / 3, 5 / 3, '5', 'TID', '1'],
    ['500-1000 mg po tid x 7 days', 1, 2, '42'],
    ['1000 mg (2 tabs) po tid x 7 days', 2, 2, '42'],
    ['Take 1 1/2 TID x 10 days', 1.5, 1.5, '45', 'TID', '10'],
    ['1 g IV in 100 mL Q8H x 7 days', 1, 1, '21', 'Q8H'],
    ['Take 2 tablets (1000 mg) po tid x 7 days', 2, 2, '42'],
    ['1000 mg po 1-2 tid x 7 days', 1, 2, '42'],
    ['Take 1 - 2 tabs po bid x 7 days', 1, 2, '28', 'BID'],
    ['Take 1 tab 3 times daily x 7 days', 1, 1, '21'],
    ['Take 1 tab 2x daily x 7 days', 1, 1, '14', 'BID'],
    ['Take 1 tab PO BID x 5/7', 1, 1, '10', 'BID', '5'],
    ['1 tab po bid x 7 days, take with food', 1, 1, '14', 'BID'],
    ['Take 1 tablet PO BID x 6 days', 1, 1, '12', 'BID', '6'],
    ['Take 1 tablet PO 2 or 3 times a week for 4 weeks', 1, 1, '', '', '4', 'W'],
    ['Take 1 tablet PO 3 times a week for 4 weeks', 1, 1, '12', '3 TIMES WEEKLY', '4', 'W'],
    ['Take 1 tab po on alternate days x 10 days with food', 1, 1, '', '', '10'],
    ['Take 2 tabs BID x 5 days then 1 tab BID x 5 days', 2, 2, '30', 'BID', '10'],
    ['Take 2 tabs po bid x 3 days then 1 tab po bid x 3 days then stop', 2, 2, '18', 'BID', '6'],
    ['Take 2 grams po tid x 7 days', 1, 1, '21'],
    ['Apply 2 grams BID x 7 days', 2, 2, '28', 'BID'],
    ['Amoxicillin 250 mg/5 mL: take 7.5 mL po tid x 10 days', 7.5, 7.5, '225', 'TID', '10'],
    ['1000 international units po daily x 30 days', 1, 1, '30', 'OD', '30'],
    ['1000 mg (2 x 500 mg) po tid x 7 days', 2, 2, '42'],
    ['1000 mg po starting 3/15 bid x 30 days', 1, 1, '60', 'BID', '30'],
    ['1000 mg starting 3/15 PO BID x 30 days', 1, 1, '60', 'BID', '30'],
    ['1000 mg starting 3-15 PO BID x 30 days', 1, 1, '60', 'BID', '30'],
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
    ['Take 1 tablet daily for 7 days if BP 140-160, twice daily if BP above 160', 1, 1, '', ''],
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
    ['1000 mg po tid x 7 days', 1, 1, '21'],
  ];
  for (const [instruction, minimum, maximum, quantity, frequency = 'TID', duration = '7', durationUnit = 'D'] of cases) {
    const label = quantity === ''
      ? `parsing ${instruction} calculates nothing, empties the quantity and says why`
      : `parsing ${instruction} fills in ${quantity} units`;
    await s.step(label, async () => {
      await rx.locator(`#instructions_${key}`).fill(instruction);
      const [response] = await Promise.all([
        rx.waitForResponse(r => isRxActionPost(r, '/rx/UpdateScript', 'parseInstructions')),
        rx.locator(`label[for="jsonDxSearch_${key}"]`).click(),
      ]);
      h.assert(response.status() === 200, `Instruction parse answered HTTP ${response.status()}`);
      const parsed = await response.json();
      h.assert(sameDose(parsed.takeMin, minimum) && sameDose(parsed.takeMax, maximum)
        && String(parsed.frequency).toUpperCase() === frequency && String(parsed.duration) === duration
        && parsed.durationUnit === durationUnit && String(parsed.calQuantity) === quantity,
      `Incorrect parsed dose/quantity for ${instruction}: ${JSON.stringify(parsed)}`);
      // The page's handler always rewrites the card's minimum dose; once it has, the quantity
      // field holds the calculated or default value, or nothing.
      await rx.waitForFunction(({ key, minimum, duration }) => document.getElementById(`minimum_${key}`).value === minimum
        && document.getElementById(`duration_${key}`).value === duration,
      { key, minimum: String(parsed.takeMin), duration });
      h.assert(await rx.locator(`#quantity_${key}`).inputValue() === quantity,
        `Displayed quantity is not "${quantity}"`);
      const status = (await rx.locator(`#rxCalculationStatus_${key}`).innerText()).trim();
      h.assert(status === parsed.quantityNotice && status.startsWith('Quantity not calculated: ') === (quantity === ''),
        `The card shows "${status}" beside the quantity "${quantity}"`);
      h.assert(s.sql.value(`SELECT COUNT(*) FROM drugs WHERE demographic_no=${s.patient}`) === '0',
        'Editing instructions saved a prescription before Save');
    });
  }

  await s.step('Save stores one unit per dose and quantity 21 for the strength instruction', async () => {
    await saveOnly(rx);
    await rx.locator(`#set_${key}`).waitFor({ state: 'detached' });
    const rows = s.sql.rows(`SELECT takemin,takemax,freqcode,duration,durunit,quantity,special
      FROM drugs WHERE demographic_no=${s.patient} AND customName=${h.sqlString(`${s.marker}-strength`)}`);
    h.assert(rows.length === 1, 'Save did not create exactly one owned prescription');
    const [minimum, maximum, frequency, duration, unit, quantity, special] = rows[0];
    h.assert(Number(minimum) === 1 && Number(maximum) === 1 && frequency.toUpperCase() === 'TID'
      && duration === '7' && unit === 'D' && quantity === '21'
      && special.includes('1000 mg po tid x 7 days'), 'Saved dose, instructions, or quantity is incorrect');
  });
  await s.step('clarify an ambiguous eye direction and reopen the issued drop order for reprint', async () => {
    const name = `${s.marker}-drops`;
    const card = await stageCustomDrugSettled(rx, name);
    const directions = '1 drop OD QID x 7 days';
    await enterInstructions(rx, card, '1 drop OS, BID x 7 days. Monitor glucose OD');
    await rx.waitForFunction(key => document.getElementById(`quantity_${key}`).value === '14', card);
    h.assert(await rx.locator(`#route_${card}`).inputValue() === 'OS', 'The left-eye course lost its site');
    await enterInstructions(rx, card, 'Instill 1 drop in each eye BID x 7 days then instill 1 drop daily x 3 days');
    await rx.waitForFunction(key => document.getElementById(`quantity_${key}`).value === '34', card);
    const shared = await enterInstructions(rx, card, 'Instill 1 drop twice daily in the right and left eyes for 7 days');
    h.assert(shared.clearCalculatedQuantity === true, 'A shared eye label after the schedule selected a single eye');
    await rx.waitForFunction(key => document.getElementById(`quantity_${key}`).value === '', card);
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
      h.assert(separate.clearCalculatedQuantity === true && separate.calQuantity === '',
        'A single card cannot represent unequal doses for the two eyes');
      await rx.locator(`#rxCalculationStatus_${card}`).filter({ hasText: /separate directions/ }).waitFor();
      h.assert(await rx.locator(`#quantity_${card}`).inputValue() === '', 'Unequal doses retained the bilateral quantity');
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
    await rx.locator('#saveButton').click();
    const preview = await previewText(rx, [name, directions]);
    h.assert(preview.includes(name) && preview.includes(directions) && /(?:Qty|Quantity)\s*:\s*28\b/i.test(preview),
      'The saved print preview must show the original directions and a quantity of 28');
    const rows = s.sql.rows(`SELECT route,freqcode,duration,durunit,quantity,script_no FROM drugs
      WHERE demographic_no=${s.patient} AND customName=${h.sqlString(name)}`);
    h.assert(rows.length === 1 && rows[0].slice(0, 5).join('|') === 'OD|QID|7|D|28',
      'The stored order does not match the right eye, QID seven-day course');
    const scriptId = rows[0][5];
    h.assert(/^[1-9]\d*$/.test(scriptId), 'The saved right-eye course has no prescription number');
    await rx.reload({ waitUntil: 'domcontentloaded' });
    await rx.locator('a').filter({ hasText: /^Reprint$/ }).first().click();
    await rx.locator(`#reprint a[onclick*="reprint2('${scriptId}')"]`).first().click();
    const reopened = await previewText(rx, [name, directions]);
    h.assert(reopened.includes(name) && reopened.includes(directions) && /(?:Qty|Quantity)\s*:\s*28\b/i.test(reopened),
      'Reprinting the stored prescription lost the original directions or the calculated quantity');
  });
}

if (require.main === module) runWorkflow('rx-strength-quantity', workflow);
module.exports = { workflow };
