#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Rx "Add to Favorites" from a staged prescription card and from a custom card opened via Search, then
 * re-use of the saved favourite.
 *
 * User path: Schedule ▸ Master Record ▸ E-Chart ▸ Prescriptions "+" (the Rx page) ▸ Custom Drug ▸
 * dosing fields ▸ the card's "Add to Favorites" (browser prompt, POST rx/addFavorite) ▸ the side
 * panel's Favorites list ▸ discard the source card ▸ the saved favourite stages a card again (rx/stageFavorite); then Search for
 * a drug that does not exist ▸ Custom Drug link (rx/chooseDrug) ▸ the same card's "Add to
 * Favorites" (rx/addFavorite). Cancelling the name prompt must write nothing.
 * Asserts the favorites row each save writes (provider, name, the custom drug name, the instruction
 * text and repeats typed on the card), that the Rx page lists the favourite and re-staging
 * it reproduces the drug name and instruction on a new card, that a custom card can be favourited
 * without instructions, and that a refused prompt stores nothing.
 * rx-favorites-choose-drug seeds favourites by SQL and covers the Edit favourites page, copy and
 * sharing; rx-legacy-null-fields covers favouriting a saved drug from the history; neither adds a
 * favourite from a card.
 * Fixtures: the owned synthetic patient and marker-named favourites of the signed-in provider, and
 * session-only custom drug cards (nothing is saved to the chart). Cleanup deletes the favourites by
 * marker and asserts them gone. Implements gap-encounter "save a prescription as a favourite".
 */
const h = require('./lib/playwright-harness');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { stageCustomDrug } = require('./rx-stash-patient-isolation-playwright-checks');

const q = h.sqlString;

async function workflow(s) {
  const { sql, marker, provider, patient } = s;
  const cardDrug = `${marker}-card`;
  const cardFavourite = `${marker}-card-fav`;
  const customDrug = `${marker}-search`;
  const favouriteRows = name => sql.rows(`SELECT favoriteid, favoritename, customName, special, quantity, \`repeat\`
    FROM favorites WHERE provider_no=${q(provider)} AND favoritename=${q(name)}`);
  s.cleanup(() => {
    sql.execute(`DELETE FROM favorites WHERE provider_no=${q(provider)} AND favoritename LIKE ${q(`${marker}%`)}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM favorites WHERE favoritename LIKE ${q(`${marker}%`)}`) === '0',
      'Owned favourites were not removed');
  });

  const chart = await s.chart();
  let rx;
  let key;
  await s.step('E-Chart ▸ Prescriptions "+" opens Rx; a custom drug card takes dosing text', async () => {
    rx = await s.popup(chart, chart.locator('#menuTitleRx a').first(), 'rx-page');
    key = await stageCustomDrug(rx, cardDrug);
    await rx.locator(`#instructions_${key}`).fill('Take one tablet twice daily');
    await rx.locator(`#instructions_${key}`).blur();
    // Qty/price updates are covered separately; keep this scenario focused on favourite persistence.
    await rx.locator(`#repeats_${key}`).fill('2');
    await rx.locator(`#repeats_${key}`).blur();
    h.assert(await rx.locator(`#set_${key}`).count() === 1, 'The custom drug card was not staged');
  });

  await s.step('cancelling the favourite-name prompt writes nothing', async () => {
    const dialogs = await h.withExpectedDialogs(rx, () => rx.locator(`#set_${key} a[onclick^="addFav("]:visible`).first().click(),
      { accept: false });
    h.assert(dialogs.length === 1 && dialogs[0].type === 'prompt', 'Add to Favorites did not ask for a name');
    h.assert(sql.value(`SELECT COUNT(*) FROM favorites WHERE provider_no=${q(provider)} AND favoritename LIKE ${q(`${marker}%`)}`) === '0',
      'A cancelled favourite prompt stored a favourite');
  });

  await s.step('card ▸ Add to Favorites stores the favourite with the typed dosing text', async () => {
    const saved = rx.waitForResponse(r => new URL(r.url()).pathname.endsWith('/rx/addFavorite') && r.request().method() === 'POST');
    // Observe the navigation caused by THIS save. Waiting for a URL afterwards can match the
    // prescribing page already open before the save, before its redirect has even arrived.
    const returned = rx.waitForResponse(r => r.request().isNavigationRequest() && r.frame() === rx.mainFrame()
      && new URL(r.url()).pathname.endsWith('/rx/choosePatient')
      && new URL(r.url()).searchParams.get('demographicNo') === String(patient), { timeout: 30000 });
    returned.catch(() => {});
    const dialogs = await h.withExpectedDialogs(rx, async () => {
      await rx.locator(`#set_${key} a[onclick^="addFav("]:visible`).first().click();
      h.assert((await saved).ok(), 'rx/addFavorite was refused');
      h.assert((await returned).status() === 200, 'The favourite save did not return the prescribing page');
    }, { accept: true, promptText: cardFavourite });
    h.assert(dialogs.length === 1 && dialogs[0].type === 'prompt', 'Add to Favorites did not ask for a name');
    await expectValue(sql, `SELECT COUNT(*) FROM favorites WHERE provider_no=${q(provider)} AND favoritename=${q(cardFavourite)}`, '1',
      'Add to Favorites stored no favourite for the signed-in provider');
    const [row] = favouriteRows(cardFavourite);
    h.assert(row[2] === cardDrug, 'The favourite lost the custom drug name');
    h.assert(row[3] === 'Take one tablet twice daily', 'The favourite lost the instruction typed on the card');
    h.assert(row[5] === '2', 'The favourite lost the repeats typed on the card');
  });

  await s.step('the prescribing page lists the favourite and choosing it stages a new card with the same drug and dosing', async () => {
    await rx.waitForURL(url => url.pathname.endsWith('/rx/choosePatient')
      && url.searchParams.get('demographicNo') === String(patient), { timeout: 30000 });
    await rx.locator('#searchString').waitFor({ state: 'visible', timeout: 30000 });
    // The initial stash is also loaded asynchronously. It must be present before counting new
    // cards, or that initial response could be mistaken for the favourite we are about to stage.
    await rx.locator(`#drugName_${key}`).waitFor({ state: 'attached', timeout: 30000 });
    // Rx deliberately deduplicates the same medication in the stash. Discard the source through
    // its own X before reusing the favourite, so a successful reuse really must insert a card.
    await rx.locator(`#set_${key} a[onclick^='removePrescribingDrug']`).first().click();
    await rx.locator(`#drugName_${key}`).waitFor({ state: 'detached', timeout: 30000 });
    // The prescribing page lists each favourite as a button (SideLinksEditFavorites2.jsp, since #6099), no longer a link.
    const link = rx.locator(`button.rx-favorite-template[title="${cardFavourite}"]`).first();
    await link.waitFor({ state: 'attached', timeout: 20000 });
    const before = await rx.locator("[id^='drugName_']").evaluateAll(els => els.map(el => el.id));
    const [staged] = await Promise.all([
      rx.waitForResponse(r => new URL(r.url()).pathname.endsWith('/rx/stageFavorite') && r.request().method() === 'POST'),
      link.click(),
    ]);
    h.assert(staged.status() === 200, `rx/stageFavorite answered HTTP ${staged.status()}`);
    await rx.waitForFunction(ids => [...document.querySelectorAll("[id^='drugName_']")]
      .some(el => !ids.includes(el.id)), before, { timeout: 30000 });
    const added = await rx.locator("[id^='drugName_']").evaluateAll((els, ids) => els.map(el => el.id)
      .filter(id => !ids.includes(id)), before);
    h.assert(added.length === 1, `Choosing the favourite staged ${added.length} new cards`);
    const newKey = added[0].slice('drugName_'.length);
    h.assert(await rx.locator(`#drugName_${newKey}`).inputValue() === cardDrug, 'The new card lost the favourite drug');
    h.assert(await rx.locator(`#instructions_${newKey}`).inputValue() === 'Take one tablet twice daily',
      'The new card lost the favourite instruction');
    h.assert(await rx.locator(`#repeats_${newKey}`).inputValue() === '2', 'The new card lost the favourite repeats');
  });

  await s.step('Search ▸ Custom Drug opens both cards on Rx and the new card can be favourited without instructions', async () => {
    const page = await s.context.newPage();
    await h.gotoApp(page, s.config.baseUrl, `/rx/searchDrug?demographicNo=${patient}&searchString=${encodeURIComponent(`${customDrug}-nosuchdrug`)}`);
    await page.waitForLoadState('networkidle', { timeout: 30000 });
    await h.withExpectedDialogs(page, async () => {
      const [chosen] = await Promise.all([
        page.waitForResponse(r => new URL(r.url()).pathname.endsWith('/rx/chooseDrug')),
        page.locator('a[href="javascript:customWarning();"]').click(),
      ]);
      h.assert(chosen.ok(), 'Choosing a custom drug failed');
    }, { accept: true });
    const names = page.locator('#drugForm [id^="drugName_"]');
    await names.nth(1).waitFor({state: 'visible'});
    h.assert(await names.first().inputValue() === cardDrug, 'Opening the custom card lost the previous card');
    await names.nth(1).fill(customDrug);
    await names.nth(1).blur();
    const empty = `${marker}-noinstr-fav`;
    await h.withExpectedDialogs(page, async () => {
      const [saved] = await Promise.all([
        page.waitForResponse(r => new URL(r.url()).pathname.endsWith('/rx/addFavorite')),
        page.locator('#drugForm a[onclick^="addFav("]:visible').last().click(),
      ]);
      h.assert(saved.ok(), 'Saving the custom favourite failed');
    }, { accept: true, promptText: empty });
    await expectValue(sql, `SELECT COUNT(*) FROM favorites WHERE provider_no=${q(provider)} AND favoritename=${q(empty)}`, '1',
      'A drug with no instructions could not be saved as a favourite');
    const [saved] = favouriteRows(empty);
    h.assert(saved[2] === customDrug && saved[3] === '', 'The instruction-free favourite changed name or instructions');
    await page.close();
  });
}

if (require.main === module) runWorkflow('gap-encounter-rx-add-favourite', workflow, { openPatient: true });
module.exports = { workflow };
