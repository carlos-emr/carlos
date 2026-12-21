#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * allergy-search-drug-class — issue #6915: the allergy search never offered a brand name's drug
 * class.
 *
 * WHY THIS CHECK EXISTS. Searching for an allergen lists brand names with their drug classes beside
 * them (the orange links), so a prescriber who knows only the product a patient reacted to can
 * record the allergy against the whole class, which is what drug-allergy checking then warns on.
 * The search found the classes, but the page read them from a name it could not see, so no class
 * link ever appeared and the class could be recorded only by knowing and searching its name.
 *
 * User path: E-Chart ▸ Allergies (rx/showAllergy, popup) ▸ Search: a brand name ▸ the orange class
 * link beside it ▸ reaction form ▸ Add Allergy.
 *
 * Asserted, on the harness's owned FAKE patient:
 *   1. The search lists the brand name with at least one drug-class link beside it.
 *   2. The class link opens the reaction form for that class, and Add Allergy records the class
 *      (TYPECODE 10, the class's DrugRef id and name).
 *
 * Fixtures: the allergy the check records. Cleanup deletes the patient's allergies and their
 * partial_date rows and asserts none remain. Needs DrugRef with AHFS classes (the packaged extract
 * carries them) and allergies.include_ahfs_class_in_results not set to false. Optional:
 * ALLERGY_CLASS_SEARCH_TERM, a brand name DrugRef files under a class (default amoxil).
 *
 * Expected: PASS. Without the fix step 1 fails: the brand names have no class link.
 */
const h = require('./lib/playwright-harness');
const { runWorkflow, expectValue } = require('./lib/workflow-session');

const TIMEOUT = 30000;
const searchTerm = process.env.ALLERGY_CLASS_SEARCH_TERM || 'amoxil';
h.assert(/^[A-Za-z][A-Za-z -]{2,40}$/.test(searchTerm), 'ALLERGY_CLASS_SEARCH_TERM must be a plain brand name');
const isPost = route => response => response.request().method() === 'POST' && new URL(response.url()).pathname.endsWith(route);

async function workflow(s) {
  const { sql, patient, marker } = s;
  const owned = `SELECT allergyid FROM allergies WHERE demographic_no=${patient}`;
  s.cleanup(() => {
    sql.execute(`DELETE FROM partial_date WHERE table_name=1 AND table_id IN (${owned});
      DELETE FROM allergies WHERE demographic_no=${patient}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM allergies WHERE demographic_no=${patient}`) === '0', 'Owned allergies were not removed');
  });

  const chart = await s.chart();
  const page = await s.popup(chart, chart.locator('a[onclick*="showAllergy"]').first(), 'allergy-list');
  // The class links follow the brand names they belong to, in the Brand Name section (type 13), or in
  // the one flat list when allergies.flat_results is on.
  const classLinks = page.locator('#searchResultsContainer a[data-type="10"][style*="orange"]');
  let chosen;

  await s.step(`searching ${searchTerm} offers the brand name's drug class beside it`, async () => {
    await page.locator('#searchString').fill(searchTerm);
    // The page opens with only Drug Classes ticked (setDefaults); brand names are searched only
    // when Brand Names is ticked as well.
    await page.locator('#type1').check();
    const [answer] = await Promise.all([page.waitForResponse(isPost('/rx/searchAllergy2'), { timeout: 60000 }),
      page.locator('#searchStringButton').click()]);
    h.assert(answer.status() === 200, `searchAllergy2 answered HTTP ${answer.status()}`);
    const brands = page.locator('#searchResultsContainer a[data-type="13"]');
    await brands.first().waitFor({ state: 'visible', timeout: TIMEOUT });
    h.assert(await classLinks.count() > 0,
      `The search for ${searchTerm} lists ${await brands.count()} brand name(s) and no drug-class link beside any of them`);
    const first = classLinks.first();
    chosen = { id: await first.getAttribute('data-id'), name: await first.getAttribute('data-desc') };
    h.assert(/^\d+$/.test(chosen.id || '') && chosen.name, `The class link carries no class: ${JSON.stringify(chosen)}`);
    h.assert((await first.innerText()).trim() === chosen.name, 'The class link does not show the class name');
    // The link sits beside a brand name: the nearest result link before it is a brand.
    const before = await first.evaluate(link => {
      const anchors = [...document.querySelectorAll('#searchResultsContainer a[data-id]')];
      const at = anchors.indexOf(link);
      return anchors.slice(0, at).reverse().find(a => a.dataset.type !== '10' || a.style.color !== 'orange')?.dataset.type;
    });
    h.assert(before === '13', `The class link follows a result of type ${before}, not a brand name`);
  });

  await s.step('the class link records the allergy against the class', async () => {
    const [opened] = await Promise.all([page.waitForResponse(isPost('/rx/addReaction2'), { timeout: TIMEOUT }), classLinks.first().click()]);
    h.assert(opened.status() === 200, `addReaction2 answered HTTP ${opened.status()}`);
    const form = page.locator('#RxAddAllergyForm');
    await form.waitFor({ state: 'visible', timeout: TIMEOUT });
    h.assert(await form.locator('input[name="name"]').inputValue() === chosen.name, 'The reaction form is not for the chosen class');
    await form.locator('#reactionDescription').fill(`${marker} class`);
    const [saved] = await Promise.all([
      page.waitForResponse(isPost('/rx/addAllergy2'), { timeout: TIMEOUT }),
      page.waitForEvent('framenavigated', { predicate: frame => frame === page.mainFrame(), timeout: TIMEOUT }),
      form.locator('input[type="submit"][value="Add Allergy"]').click(),
    ]);
    h.assert([302, 303].includes(saved.status()), `addAllergy2 answered HTTP ${saved.status()} instead of the success redirect`);
    await page.locator('#searchString').waitFor({ state: 'visible', timeout: TIMEOUT });
    await h.assertNotErrorPage(page, 'allergy list after the save');
    await expectValue(sql, `SELECT CONCAT(TYPECODE,'|',drugref_id,'|',DESCRIPTION) FROM allergies WHERE demographic_no=${patient}
      AND reaction=${h.sqlString(`${marker} class`)} AND archived=0`, `10|${chosen.id}|${chosen.name}`,
    'The class link did not record the allergy against the class');
  });
}

if (require.main === module) runWorkflow('allergy-search-drug-class', workflow);
module.exports = { workflow };
