#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * billing-on-code-grid-double-click — issue #6946: double-clicking a service code from the eleventh
 * row of the Ontario bill form's code list put a corrupted code in the bill.
 *
 * WHY THIS CHECK EXISTS. Double-clicking a code in the bill form's code lists copies it into the
 * next empty service code box, a shortcut billing clerks use for codes the list does not tick (a
 * second unit row, say). The page cut the code out of the element's id, "sc" + row number + code,
 * by dropping three characters, so from row 10 on a digit of the row number stayed: the 11th row's
 * A007A went in as 0A007A, which the review page then refused as an unknown code. The code now
 * comes from the element's own data-service-code.
 *
 * User path: Schedule ▸ an appointment's billing link (billing, billRegion=ON; opened here by the
 * same URL, as lib/billing-on-bill-form.js does) ▸ the code lists ▸ double-click a code in the
 * first row, then one in the 11th row or later.
 *
 * Asserted:
 *   1. Double-clicking the first row's code fills the first service code box with that code.
 *   2. Double-clicking a code in row 11 or later fills the next box with that code, exactly as
 *      the list shows it.
 *
 * Fixtures: one owned appointment for the owned patient (lib/billing-on-bill-form.js), removed by
 * its cleanup. No bill is saved. Ontario installs whose service code lists have at least 11 rows in
 * one list (the packaged lists do).
 *
 * Expected: PASS. Without the fix step 2 fails: the box gets the code with a row digit in front.
 */
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const { openOntarioBillForm } = require('./lib/billing-on-bill-form');

async function workflow(s) {
  const { page } = await openOntarioBillForm(s, 'bill-form');
  // The first row in each table is its heading. Read each code's actual
  // position within its grid, including on the unfixed page.
  const mode = await page.locator('form[name="titlesearch"]').getAttribute('data-single-click');
  const codes = page.locator('div[id^="group"] table :is(button[data-service-code], span[ondblclick])');
  const positions = await codes.evaluateAll(nodes => nodes.flatMap((node, index) => {
    const row = node.closest('tr');
    const grid = node.closest('div[id^="group"]')?.id;
    const form = /^group[123]_(.+)$/.exec(grid || '')?.[1];
    const code = node.textContent.trim();
    return row && row.rowIndex > 0 && form && code
      ? [{ index, row: row.rowIndex - 1, grid, form, code }]
      : [];
  }));
  const late = positions.find(entry => entry.row >= 10);
  const first = late && positions.find(entry => entry.row === 0 && entry.grid === late.grid);
  if (!first || !late) throw new h.SkipCheck('No service code list on this install has 11 rows');
  // Show the form that holds both codes, as choosing it from the form list does, unless it is the
  // form the page opened with.
  if (!await page.locator(`[id="${late.grid}"]`).isVisible()) {
    await page.evaluate(form => window.toggleDiv(form, form, ''), late.form);
  }
  const codeControl = entry => codes.nth(entry.index);
  const box = n => page.locator(`input[name="serviceCode${n}"]`);
  const gridCheckbox = entry => codeControl(entry).locator('xpath=ancestor::tr[1]').getByRole('checkbox');
  const selectedCount = () => page.locator('input[name="services_checked"]').inputValue().then(Number);

  if (mode === 'true') {
    await s.step('repeated direct checkbox and code button clicks select and add each code only once', async () => {
      const count = await selectedCount();
      const checkbox = gridCheckbox(first);
      h.assert(!await checkbox.isChecked() && !await gridCheckbox(late).isChecked(), 'The test codes are already checked');
      await checkbox.dblclick();
      h.assert(await checkbox.isChecked() && await selectedCount() === count + 1, 'The direct double click reversed the first selection');
      h.assert(await box(0).inputValue() === first.code && await box(1).inputValue() === '', 'The direct double click did not insert exactly one code');
      await codeControl(late).dblclick();
      h.assert(await gridCheckbox(late).isChecked() && await selectedCount() === count + 2, 'The code button double click reversed the first selection');
      h.assert(await box(1).inputValue() === late.code && await box(2).inputValue() === '', 'The code button double click did not insert exactly one code');
    });
    await page.close();
    return;
  }

  await s.step('double-clicking the first row\'s code fills the first service code box', async () => {
    h.assert(await box(0).inputValue() === '' && await box(1).inputValue() === '', 'The new bill form\'s service code boxes are not empty');
    await codeControl(first).dblclick();
    h.assert(await box(0).inputValue() === first.code, `The first box holds "${await box(0).inputValue()}", not ${first.code}`);
  });

  await s.step(`double-clicking row ${late.row + 1}'s code fills the next box with that code`, async () => {
    await codeControl(late).dblclick();
    const value = await box(1).inputValue();
    h.assert(value === late.code, `Double-clicking ${late.code} in row ${late.row + 1} put "${value}" in the bill`);
  });
  if (mode === 'false') {
    await s.step('Tab, Enter and Space activate the code buttons in double-click mode', async () => {
      const count = await selectedCount();
      await gridCheckbox(first).focus();
      await page.keyboard.press('Tab');
      h.assert(await codeControl(first).evaluate(button => document.activeElement === button), 'Tab did not focus the code button');
      await page.keyboard.press('Enter');
      await codeControl(late).press('Space');
      h.assert(await box(2).inputValue() === first.code && await box(3).inputValue() === late.code
        && await box(4).inputValue() === '', 'Keyboard activation did not insert each exact code once');
      h.assert(await selectedCount() === count, 'Keyboard insertion also toggled a selection checkbox');
    });
  }
  await page.close();
}

if (require.main === module) runWorkflow('billing-on-code-grid-double-click', workflow);
module.exports = { workflow };
