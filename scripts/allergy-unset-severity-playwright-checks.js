#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * allergy-unset-severity — issue #6915: the allergy list answered HTTP 500 when any of the patient's
 * allergies had no severity, a letter, or a number outside 1-5.
 *
 * WHY THIS CHECK EXISTS. The allergy list picks each row's severity colour by reading the stored
 * severity code as a number. A code that is not one (NULL, empty, or a letter, as older imports and
 * other systems leave) or is out of range (6-9) threw, and the whole page failed: the prescriber saw
 * an error instead of the patient's allergies, the ones that matter included. The page now shows such
 * an allergy as Unknown, as its description already read, in the Unknown colour.
 *
 * User path: E-Chart ▸ Allergies (rx/showAllergy, popup) ▸ the All view.
 *
 * Asserted, on the harness's owned FAKE patient:
 *   1. The list opens without an error and lists every allergy, each odd severity shown as Unknown,
 *      and the Moderate allergy still shown as Moderate in its colour.
 *   2. The All view lists the inactive allergy with an odd severity too, greyed as inactive.
 *
 * Fixtures: seven allergies seeded by SQL: six active (severity NULL, empty, 'x', '9', the column's
 * default '0', and '2') and one inactive ('7'). Cleanup deletes the patient's allergies and their
 * partial_date rows and asserts none remain.
 *
 * Expected: PASS. Without the fix step 1 fails: the list answers HTTP 500.
 */
const h = require('./lib/playwright-harness');
const { clickAndAwaitReload } = require('./lib/playwright-ui');
const { runWorkflow } = require('./lib/workflow-session');

const MODERATE_COLOUR = 'rgb(255, 102, 0)'; // #FF6600
const UNKNOWN_COLOUR = 'rgb(224, 224, 224)'; // #E0E0E0
const INACTIVE_COLOUR = 'rgb(192, 192, 192)'; // #C0C0C0

async function workflow(s) {
  const { sql, patient, provider, marker } = s;
  const owned = `SELECT allergyid FROM allergies WHERE demographic_no=${patient}`;
  s.cleanup(() => {
    sql.execute(`DELETE FROM partial_date WHERE table_name=1 AND table_id IN (${owned});
      DELETE FROM allergies WHERE demographic_no=${patient}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM allergies WHERE demographic_no=${patient}`) === '0', 'Owned allergies were not removed');
  });
  const tag = marker.slice(-8).toUpperCase();
  const seed = (label, severity, archived = 0) => {
    const description = `${tag} ${label}`;
    const id = sql.value(`INSERT INTO allergies (demographic_no,entry_date,start_date,DESCRIPTION,TYPECODE,reaction,nonDrug,
        severity_of_reaction,onset_of_reaction,archived,position,lastUpdateDate,providerNo)
      VALUES (${patient},CURDATE(),'2024-03-04',${h.sqlString(description)},0,${h.sqlString(`${marker} FAKE rash`)},1,
        ${severity === null ? 'NULL' : h.sqlString(severity)},'1',${archived},0,NOW(),${h.sqlString(provider)});
      SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(id || ''), `The ${label} allergy fixture was not created`);
    return { id, description };
  };
  const odd = [seed('NO SEVERITY', null), seed('EMPTY SEVERITY', ''), seed('LETTER SEVERITY', 'x'),
    seed('OUT OF RANGE', '9'), seed('DEFAULT SEVERITY', '0')];
  const moderate = seed('MODERATE', '2');
  const inactive = seed('INACTIVE ODD', '7', 1);

  const chart = await s.chart();
  let page;
  const severityCell = id => page.locator(`#allergy_${id} td`).nth(6);
  const background = locator => locator.evaluate(cell => getComputedStyle(cell).backgroundColor);

  await s.step('the allergy list opens and shows each odd severity as Unknown', async () => {
    const [response] = await Promise.all([
      s.context.waitForEvent('response', { predicate: r => new URL(r.url()).pathname.endsWith('/rx/showAllergy'), timeout: 20000 }),
      (async () => { page = await s.popup(chart, chart.locator('a[onclick*="showAllergy"]').first(), 'allergy-list'); })(),
    ]);
    h.assert(response.status() === 200, `The allergy list answered HTTP ${response.status()}`);
    await h.assertNotErrorPage(page, 'allergy list');
    for (const allergy of odd) {
      const row = page.locator(`#allergy_${allergy.id}`);
      await row.waitFor({ state: 'visible', timeout: 20000 });
      h.assert((await row.locator('td').nth(3).innerText()).trim() === allergy.description, `The row for ${allergy.description} shows another allergy`);
      h.assert((await severityCell(allergy.id).innerText()).trim() === 'Unknown', `${allergy.description} does not read Unknown`);
      h.assert(await background(severityCell(allergy.id)) === UNKNOWN_COLOUR,
        `${allergy.description} is not in the Unknown colour (${await background(severityCell(allergy.id))})`);
    }
    h.assert((await severityCell(moderate.id).innerText()).trim() === 'Moderate', 'The Moderate allergy does not read Moderate');
    h.assert(await background(severityCell(moderate.id)) === MODERATE_COLOUR, 'The Moderate allergy lost its colour');
  });

  await s.step('the All view lists the inactive allergy with an odd severity, greyed', async () => {
    await clickAndAwaitReload(page, page.locator('span.view_menu a', { hasText: /^All$/ }));
    await h.assertNotErrorPage(page, 'allergy list, All view');
    const row = page.locator(`#allergy_${inactive.id}`);
    await row.waitFor({ state: 'visible', timeout: 20000 });
    h.assert(/^\s*Inactive\b/.test(await row.locator('td').first().innerText()), 'The inactive allergy is not marked Inactive');
    h.assert((await severityCell(inactive.id).innerText()).trim() === 'Unknown', 'The inactive allergy does not read Unknown');
    h.assert(await background(severityCell(inactive.id)) === INACTIVE_COLOUR, 'The inactive allergy is not greyed');
    h.assert(await page.locator(`#allergy_${odd[0].id}`).count() === 1, 'The All view does not list the active allergies');
  });
}

if (require.main === module) runWorkflow('allergy-unset-severity', workflow);
module.exports = { workflow };
