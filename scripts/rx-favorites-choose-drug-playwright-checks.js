#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * The Rx favourites page, the drug chooser and the favourite/reprint/CPP mutators behave as
 * PR #3908's review pass left them (adapted from MagentaHealth/Open-O and the CARLOS
 * contributors credited on that PR):
 *
 *   1. The "Edit favourites" side link opens the favourites page. It used to open
 *      rx/updateFavorite, the favourite WRITE action, with no favourite to update; that action
 *      is POST-only now and the link goes through the rx/ViewEditFavorites2 read gate.
 *   2. Choosing a drug (here the custom-drug link on the results page) POSTs to rx/chooseDrug and
 *      lands on the main prescribing page. It used to be a GET link, staging a card outside CSRFGuard.
 *   3. rx/chooseDrug, the legacy rx/rePrescribe2 reprint path, rx/hideCpp and rx/reorderDrug
 *      refuse GET with 405 rather than mutating the chart.
 *   4. rx/useFavorite stages only the caller's own favourite: another provider's favourite is
 *      403, an unknown id 404, a malformed id 400, and the caller's own favourite is staged.
 *
 * The check owns one synthetic patient, the favourites it inserts, and any drug row it stages
 * (a stale legacy save must leave no prescription). It needs no DrugRef lookup.
 *
 * Environment (see docs/ui-tests/deb-install-validation.md section 6):
 *   BASE_URL, CHROME_PATH, TEST_USER, TEST_PASSWORD, TEST_PIN, MYSQL_*
 */

const h = require('./lib/playwright-harness');
const { randomBytes } = require('node:crypto');
const { runWorkflow } = require('./lib/workflow-session');
const { stageCustomDrugSettled, clearOwnedPrescriptionRows } = require('./rx-stash-patient-isolation-playwright-checks');
const { waitUntil } = require('./lib/concurrency-support');

/** A provider number no real login owns: the favourites table takes six characters. */
const FOREIGN_PROVIDER = 'FAKEPW';

async function openRx(session, demographicNo) {
  const page = await session.context.newPage();
  await h.gotoApp(page, session.config.baseUrl, `/rx/choosePatient?demographicNo=${demographicNo}`);
  await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
  await h.assertNotErrorPage(page, 'Rx page');
  await page.locator('#searchString').waitFor({ state: 'visible', timeout: 30000 });
  return page;
}

function insertFavorite(sql, providerNo, name) {
  // dispenseInternal is NOT NULL with no default: strict sql_mode refuses a row that omits it.
  const id = sql.value(`INSERT INTO favorites (provider_no, favoritename, customName, GCN_SEQNO, takemin,
    takemax, freqcode, duration, durunit, quantity, \`repeat\`, nosubs, prn, special, dispenseInternal)
    VALUES (${h.sqlString(providerNo)}, ${h.sqlString(name)}, ${h.sqlString(name)}, 0, 1, 1, 'OID', '30',
    'D', '30', 0, 0, 0, '', 0); SELECT LAST_INSERT_ID()`);
  h.assert(/^[1-9]\d*$/.test(id), `the favourite ${name} was not created`);
  return id;
}

/**
 * POST rx/useFavorite the way SearchDrug3's useFav2() does: the page's CSRF token in the
 * CSRF-TOKEN header, the AJAX marker, and the window's patient (CarlosAjax adds it to every Rx
 * request; staging is refused for a request that names no patient). Sent through the context's
 * request API, which shares the session cookie, so the refusals this check expects (403/404/400)
 * are not logged as resource failures on the strict page.
 */
async function useFavorite(session, page, demographicNo, favoriteId) {
  const token = await page.locator('input[name="CSRF-TOKEN"]').first().inputValue().catch(() => '');
  h.assert(token, 'the Rx page has no CSRF token to send');
  const response = await session.context.request.post(`${String(session.config.baseUrl).replace(/\/$/, '')}/rx/useFavorite`, {
    headers: { 'CSRF-TOKEN': token, 'X-Requested-With': 'XMLHttpRequest' },
    form: { parameterValue: 'useFav2', favoriteId, randomId: '424242', demographicNo: String(demographicNo) },
    maxRedirects: 0,
    timeout: 20000,
  });
  const text = await response.text().catch(() => '');
  return { status: response.status(), body: text.replace(/<[^>]*>/g, ' ').replace(/\s+/g, ' ').trim().slice(0, 400) };
}

/** Native form submission serializes textarea line breaks as CRLF; HTML textarea.value uses LF. */
function clinicalFieldDifferences(columns, actual, expected) {
  if (actual.length !== columns.length || expected.length !== columns.length) return ['column_count'];
  const canonical = (column, value) => column === 'special' && typeof value === 'string'
    ? value.replace(/\r\n/g, '\n') : value;
  return columns.filter((column, index) => canonical(column, actual[index]) !== canonical(column, expected[index]));
}

async function workflow(session) {
  const { sql, patient, provider, marker, config } = session;
  session.cleanup(() => sql.execute(`DELETE FROM favorites WHERE favoritename LIKE ${h.sqlString(`${marker}%`)}`));
  // Clean up the owned rows even if a stale legacy form unexpectedly saves.
  session.cleanup(() => clearOwnedPrescriptionRows(sql, patient, marker));

  await session.step('the Edit favourites side link opens the favourites page', async () => {
    const rx = await openRx(session, patient);
    const link = rx.locator('a[href*="/rx/ViewEditFavorites2"]').first();
    await link.waitFor({ state: 'visible', timeout: 20000 });
    h.assert(new URL(await link.getAttribute('href'), config.baseUrl).searchParams.get('demographicNo') === patient,
      'the Edit favourites link does not carry the open patient');
    await Promise.all([
      rx.waitForURL(/\/rx\/ViewEditFavorites2\?/, { timeout: 30000, waitUntil: 'domcontentloaded' }),
      link.click(),
    ]);
    await rx.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
    await h.assertNotErrorPage(rx, 'Edit favourites page');
    await rx.locator('form[name="DispForm"]').waitFor({ state: 'attached', timeout: 20000 });
    await rx.locator('form[action$="/rx/deleteFavorite2"] input[name="favoriteId"]')
      .waitFor({ state: 'attached', timeout: 20000 });
    await rx.close();
  });

  await session.step('renaming a favorite retains a recorded frequency outside the catalogue', async () => {
    const favorite = insertFavorite(sql, provider, `${marker}-recorded-frequency`);
    const name = `${marker}-recorded-frequency-renamed`;
    const frequency = 'every other Tuesday';
    sql.execute(`UPDATE favorites SET freqcode=${h.sqlString(frequency)} WHERE favoriteid=${favorite}`);
    const editor = await session.context.newPage();
    await h.gotoApp(editor, config.baseUrl, `/rx/ViewEditFavorites2?demographicNo=${patient}`);
    const rowName = await editor.locator(`input[name^="fldFavoriteId"][value="${favorite}"]`).getAttribute('name');
    const row = rowName.replace('fldFavoriteId', '');
    const select = editor.locator(`#fldFrequencyCode${row}`);
    h.assert(await select.inputValue() === frequency && await select.locator('option:checked').textContent() === frequency,
      'the recorded frequency was not rendered as the selected option');
    await editor.locator(`#fldFavoriteName${row}`).fill(name);
    await editor.locator(`a[onclick="javascript:ajaxUpdateRow(${row});"]`).click();
    await editor.locator(`#saveSuccess_${row}`).waitFor({ state: 'visible', timeout: 20000 });
    h.assert(sql.value(`SELECT COUNT(*) FROM favorites WHERE favoriteid=${favorite}
      AND favoritename=${h.sqlString(name)} AND freqcode=${h.sqlString(frequency)}`) === '1',
    'saving the favorite name did not retain the recorded frequency');
    await editor.close();
  });

  await session.step('favorite delete and copy refresh retain their originating patient across tabs', async () => {
    const otherPatient = sql.value(`INSERT INTO demographic (last_name, first_name, year_of_birth,
      month_of_birth, date_of_birth, sex, patient_status, provider_no, hc_type, province,
      roster_status, lastUpdateDate) VALUES (${h.sqlString(marker)}, 'FavoritesOther', '1980', '01',
      '02', 'F', 'AC', ${h.sqlString(provider)}, 'ON', 'ON', 'NR', NOW()); SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(otherPatient), 'the second patient was not created');
    session.cleanup(() => sql.execute(`DELETE FROM demographic WHERE demographic_no=${otherPatient}
      AND last_name=${h.sqlString(marker)}`));
    const favorite = insertFavorite(sql, provider, `${marker}-delete-context`);
    const editor = await session.context.newPage();
    await h.gotoApp(editor, config.baseUrl, `/rx/ViewEditFavorites2?demographicNo=${patient}`);
    const rowName = await editor.locator(`input[name^="fldFavoriteId"][value="${favorite}"]`).getAttribute('name');
    const row = rowName.replace('fldFavoriteId', '');
    const copy = await session.context.newPage();
    await h.gotoApp(copy, config.baseUrl, `/rx/copyFavorite?demographicNo=${patient}`);
    const other = await openRx(session, otherPatient);
    await h.withExpectedDialogs(editor, async () => {
      await Promise.all([
        editor.waitForURL(/\/rx\/deleteFavorite2/, { timeout: 30000, waitUntil: 'domcontentloaded' }),
        editor.locator(`a[href="javascript:deleteRow(${row});"]`).click(),
      ]);
    }, {accept: true});
    h.assert(sql.value(`SELECT COUNT(*) FROM favorites WHERE favoriteid=${favorite}`) === '0',
      'the owned favorite was not deleted');
    // Trigger the real provider-selection refresh without copying another provider's data.
    await Promise.all([
      copy.waitForURL(/\/rx\/copyFavorite2/, { timeout: 30000, waitUntil: 'domcontentloaded' }),
      copy.locator('select[name="ddl_provider"]').selectOption(''),
    ]);
    for (const page of [editor, copy]) {
      await h.assertNotErrorPage(page, 'favorite postback');
      const back = page.locator('input[value="Back to Search For Drug"]').first();
      // The search destination can be committed while secondary page resources
      // are still loading. Assert the usable Rx controls and patient instead
      // of waiting for the unrelated window load event.
      await Promise.all([
        page.waitForURL(/\/rx\/searchDrug\?/, { timeout: 30000, waitUntil: 'domcontentloaded' }),
        back.click({ noWaitAfter: true }),
      ]);
      await page.locator('#searchString').waitFor({ state: 'visible', timeout: 30000 });
      await h.assertNotErrorPage(page, 'drug search after favorites');
      h.assert(await page.locator('button.ChooseDrugName, a[href*="searchDrug?genericSearch="]').count() === 0,
        'Returning to search without a drug name loaded the entire catalogue');
      h.assert(new URL(page.url()).searchParams.get('demographicNo') === patient,
        'favorite postback switched its Back link to the other tab patient');
      await page.close();
    }
    await other.close();
  });

  await session.step('sharing and copying favorites use the logged-in destination and only public sources', async () => {
    const fixtures = [];
    for (const shared of [true, false]) {
      let id;
      for (let attempt = 0; attempt < 20; attempt++) {
        const candidate = `F${randomBytes(3).toString('hex').slice(0, 5)}`;
        if (sql.value(`SELECT COUNT(*) FROM provider WHERE provider_no=${h.sqlString(candidate)}`) === '0') {
          id = candidate;
          break;
        }
      }
      h.assert(id, 'could not allocate a synthetic favorite source provider');
      sql.execute(`INSERT INTO provider (provider_no, last_name, first_name, provider_type, specialty,
        sex, status, lastUpdateDate) VALUES (${h.sqlString(id)}, ${h.sqlString(marker)},
        '${shared ? 'Shared' : 'Private'}', 'doctor', '', 'U', '1', NOW())`);
      session.cleanup(() => sql.execute(`DELETE FROM favorites WHERE provider_no=${h.sqlString(id)}
        AND favoritename LIKE ${h.sqlString(`${marker}%`)};
        DELETE FROM favoritesprivilege WHERE provider_no=${h.sqlString(id)};
        DELETE FROM provider WHERE provider_no=${h.sqlString(id)} AND last_name=${h.sqlString(marker)}`));
      sql.execute(`INSERT INTO favoritesprivilege (provider_no,opentopublic,writeable)
        VALUES (${h.sqlString(id)},${shared ? '1' : '0'},0)`);
      const name = `${marker}-${shared ? 'public' : 'private'} <&>`;
      const favorite = insertFavorite(sql, id, name);
      fixtures.push({id, name, favorite});
    }
    const [shared, privateSource] = fixtures;
    const unselectedName = `${marker}-public-not-selected`;
    insertFavorite(sql, shared.id, unselectedName);
    const ownSharing = sql.rows(`SELECT id,opentopublic,writeable FROM favoritesprivilege
      WHERE provider_no=${h.sqlString(provider)}`);
    h.assert(ownSharing.length <= 1, 'the test provider has ambiguous sharing preferences');
    session.cleanup(() => {
      sql.execute(`DELETE FROM favoritesprivilege WHERE provider_no=${h.sqlString(provider)}`);
      for (const [id, open, writeable] of ownSharing) {
        h.assert(/^[0-9]+$/.test(id) && /^[01]$/.test(open) && /^[01]$/.test(writeable),
          'the sharing preference snapshot contains invalid values');
        sql.execute(`INSERT INTO favoritesprivilege(id,provider_no,opentopublic,writeable)
          VALUES (${id},${h.sqlString(provider)},${open},${writeable})`);
      }
    });
    const page = await session.context.newPage();
    await h.gotoApp(page, config.baseUrl, `/rx/copyFavorite?demographicNo=${patient}`);
    const initialShare = ownSharing.length ? ownSharing[0][1] : '0';
    h.assert(await page.locator(`input[name="rb_share"][value="${initialShare}"]`).isChecked(),
      'sharing controls did not display the logged-in provider preference');
    h.assert(await page.locator(`select[name="ddl_provider"] option[value="${privateSource.id}"]`).count() === 0,
      'the copy selector disclosed a private provider');
    const changedShare = initialShare === '0' ? '1' : '0';
    await page.locator(`input[name="rb_share"][value="${changedShare}"]`).check();
    const updated = page.waitForResponse(response => new URL(response.url()).pathname.endsWith('/rx/copyFavorite2')
      && response.request().method() === 'POST');
    await page.locator('input[value="Save sharing preference"]').click();
    h.assert((await updated).ok(), 'updating the caller sharing preference failed');
    await page.waitForLoadState('networkidle');
    h.assert(sql.value(`SELECT opentopublic FROM favoritesprivilege WHERE provider_no=${h.sqlString(provider)}`)
      === changedShare, 'the caller sharing preference was not saved');
    const refreshed = page.waitForResponse(response => new URL(response.url()).pathname.endsWith('/rx/copyFavorite2')
      && response.request().method() === 'POST');
    await page.locator('select[name="ddl_provider"]').selectOption(shared.id);
    h.assert((await refreshed).ok(), 'shared favorite list refresh failed');
    await page.waitForLoadState('networkidle');
    const rowInput = page.locator(`input[name^="fldFavoriteId"][value="${shared.favorite}"]`);
    const row = (await rowInput.getAttribute('name')).replace('fldFavoriteId', '');
    h.assert(await page.locator('input[name="countFavorites"]').inputValue() === '2',
      'the form did not render both shared favorites');
    h.assert((await page.locator(`label[for="selected${row}"]`).innerText()).includes(shared.name),
      'stored favorite text was not rendered faithfully');
    await page.locator(`input[name="selected${row}"]`).check();
    const copied = page.waitForResponse(response => new URL(response.url()).pathname.endsWith('/rx/copyFavorite2')
      && response.request().method() === 'POST');
    await page.locator('input[name="b_copy"]').click();
    h.assert((await copied).ok(), 'copying a shared favorite failed');
    await page.waitForLoadState('networkidle');
    h.assert((await page.locator('[role="status"]').innerText()).includes('1'),
      'copy did not acknowledge the selected favorite count');
    h.assert(sql.value(`SELECT COUNT(*) FROM favorites WHERE provider_no=${h.sqlString(provider)}
      AND favoritename=${h.sqlString(shared.name)}`) === '1', 'shared favorite was not copied to the logged-in provider');
    h.assert(sql.value(`SELECT COUNT(*) FROM favorites WHERE provider_no=${h.sqlString(provider)}
      AND favoritename=${h.sqlString(unselectedName)}`) === '0', 'copy included an unchecked favorite');
    const fields = 'customName,GCN_SEQNO,takemin,takemax,freqcode,duration,durunit,quantity,`repeat`,nosubs,prn,special';
    const original = sql.rows(`SELECT ${fields} FROM favorites WHERE favoriteid=${shared.favorite}`);
    const copy = sql.rows(`SELECT ${fields} FROM favorites WHERE provider_no=${h.sqlString(provider)}
      AND favoritename=${h.sqlString(shared.name)}`);
    h.assert(JSON.stringify(copy) === JSON.stringify(original), 'copy changed the favorite clinical fields');
    const snapshot = () => JSON.stringify({
      favorites: sql.rows(`SELECT favoriteid,provider_no,favoritename FROM favorites
        WHERE favoritename LIKE ${h.sqlString(`${marker}%`)} ORDER BY favoriteid`),
      sharing: sql.rows(`SELECT id,provider_no,opentopublic,writeable FROM favoritesprivilege
        WHERE provider_no IN (${[provider, shared.id, privateSource.id].map(h.sqlString).join(',')}) ORDER BY id`),
    });
    const before = snapshot();
    const token = await page.locator('input[name="CSRF-TOKEN"]').first().inputValue();
    h.assert(token, 'copy form has no CSRF token');
    const base = String(config.baseUrl).replace(/\/$/, '');
    const post = form => session.context.request.post(`${base}/rx/copyFavorite2`, {
      headers: {'CSRF-TOKEN': token, 'X-Requested-With': 'XMLHttpRequest'},
      form: {demographicNo: patient, ...form}, maxRedirects: 0,
    });
    const copyForm = {dispatch: 'copy', ddl_provider: shared.id, countFavorites: '1', selected0: '1',
      fldFavoriteId0: shared.favorite};
    const probes = [
      ['GET copy', () => session.context.request.get(`${base}/rx/copyFavorite2?${new URLSearchParams({demographicNo: patient, ...copyForm})}`, {maxRedirects: 0}), 405],
      ['GET sharing update', () => session.context.request.get(`${base}/rx/copyFavorite2?dispatch=update&rb_share=1&demographicNo=${patient}`, {maxRedirects: 0}), 405],
      ['private source list', () => session.context.request.get(`${base}/rx/copyFavorite?demographicNo=${patient}&ddl_provider=${privateSource.id}`, {maxRedirects: 0}), 403],
      ['private source copy', () => post({...copyForm, ddl_provider: privateSource.id, fldFavoriteId0: privateSource.favorite}), 403],
      ['foreign sharing target', () => post({dispatch: 'update', rb_share: '1', userProviderNo: privateSource.id}), 403],
      ['foreign copy destination', () => post({...copyForm, providerNo: privateSource.id}), 403],
      ['mixed source batch', () => post({...copyForm, countFavorites: '2', selected1: '1', fldFavoriteId1: privateSource.favorite}), 403],
    ];
    for (const [label, probe, status] of probes) {
      const response = await probe();
      h.assert(response.status() === status, `${label} answered HTTP ${response.status()}, expected ${status}`);
      h.assert(snapshot() === before, `${label} changed favorites or sharing preferences`);
    }
    await page.close();
  });

  await session.step('choosing a custom drug POSTs to rx/chooseDrug and opens a card on the main Rx page', async () => {
    const page = await session.context.newPage();
    await h.gotoApp(page, config.baseUrl, `/rx/searchDrug?demographicNo=${patient}`
      + `&searchString=${encodeURIComponent(`${marker}-nosuchdrug`)}`);
    await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
    await h.assertNotErrorPage(page, 'drug search results');
    const form = page.locator('form#chooseDrugForm[method="post"][action$="/rx/chooseDrug"]');
    await form.waitFor({ state: 'attached', timeout: 20000 });
    h.assert(await form.locator('input[name="demographicNo"]').inputValue() === patient,
      'the chooser form does not name the open patient');
    h.assert((await page.locator('a[href*="/rx/chooseDrug?"]').count()) === 0,
      'the results page still links to rx/chooseDrug with GET');
    const chosen = page.waitForResponse((response) => /\/rx\/chooseDrug(\?|$)/.test(response.url()), { timeout: 30000 });
    // The custom-drug link confirms first; accept it like the prescriber does. The link is a
    // javascript: URL, so its confirm opens after click() resolves: keep the expected-dialog
    // handler in place until the chooser has answered, or the strict page dismisses it.
    let response;
    await h.withExpectedDialogs(page, async () => {
      await page.locator('a[href="javascript:customWarning();"]').click();
      response = await chosen;
    }, { accept: true });
    h.assert(response.request().method() === 'POST', `rx/chooseDrug was requested with ${response.request().method()}`);
    h.assert(response.status() < 400, `rx/chooseDrug answered HTTP ${response.status()}`);
    const chosenCard = page.locator('#drugForm fieldset[id^="set_"]').filter({
      has: page.locator('[id^="drugName_"][data-custom-note="false"]'),
    }).last();
    await chosenCard.waitFor({state: 'visible'});
    const start = await chosenCard.locator('[name^="rxDate_"]').inputValue();
    h.assert(/^\d{4}-\d{2}-\d{2}$/.test(start)
      && await chosenCard.locator('[name^="writtenDate_"]').inputValue() === start,
      'The chooser must stage both a start date and a written date');
    h.assert(await page.locator('form#frm').count() === 0, 'Choosing a drug opened the retired editor');
    h.assert(await page.evaluate(() => RxPatientContext.demographicNo) === patient,
      'The prescribing page changed patients');
    await page.close();
  });

  await session.step('stale editor POSTs cannot save or change the cards on the prescribing page', async () => {
    const pad = await openRx(session, patient);
    const target = await stageCustomDrugSettled(pad, `${marker}-first`);
    const other = await stageCustomDrugSettled(pad, `${marker}-second`);
    const token = await pad.locator('input[name="CSRF-TOKEN"]').first().inputValue();
    const form = {demographicNo: patient, randomId: target, action: 'updateAndPrint',
      draftRevision: await pad.locator(`#draftRevision_${target}`).inputValue(), special: 'Changed directions'};
    for (const key of [target, other]) {
      form[`draftRevision_${key}`] = await pad.locator(`#draftRevision_${key}`).inputValue();
      form[`calculationAck_${key}`] = await pad.locator(`#calculationAck_${key}`).inputValue();
    }
    for (const route of ['writeScript', 'WriteScript']) {
      const response = await session.context.request.post(`${String(config.baseUrl).replace(/\/$/, '')}/rx/${route}`, {
        headers: {'CSRF-TOKEN': token, 'X-Requested-With': 'XMLHttpRequest'}, form, maxRedirects: 0,
      });
      h.assert(response.status() === 409 && (await response.text()).includes('NOT saved'),
        `rx/${route} did not explicitly refuse a stale legacy submission`);
    }
    h.assert(sql.value(`SELECT COUNT(*) FROM drugs WHERE demographic_no=${patient}`) === '0',
      'A retired editor submission persisted a medication');
    await h.gotoApp(pad, config.baseUrl, `/rx/writeScript?demographicNo=${patient}`);
    await pad.locator(`#drugName_${other}`).waitFor({state: 'attached'});
    h.assert(await pad.locator(`#drugName_${target}`).inputValue() === `${marker}-first`
      && await pad.locator(`#drugName_${other}`).inputValue() === `${marker}-second`
      && await pad.locator(`#instructions_${target}`).inputValue() !== form.special,
      'A stale submission changed the draft');
    await pad.close();
  });

  await session.step('an old stash bookmark opens the main page and removal keeps its card identity', async () => {
    const pad = await openRx(session, patient);
    const first = await stageCustomDrugSettled(pad, `${marker}-earlier`);
    const target = await stageCustomDrugSettled(pad, `${marker}-target`);
    const last = await stageCustomDrugSettled(pad, `${marker}-last`);
    const page = await session.context.newPage();
    await h.gotoApp(page, config.baseUrl, `/rx/stash?parameterValue=setStashIndex&randomId=${target}&demographicNo=${patient}`);
    await page.locator(`#drugName_${target}`).waitFor({state: 'attached'});
    h.assert(await page.locator(`#drugName_${target}`).inputValue() === `${marker}-target`,
      'The former stash link lost the selected card');
    await pad.locator(`#set_${first} a[onclick^="removePrescribingDrug"]`).click();
    await pad.locator(`#set_${first}`).waitFor({state: 'detached'});
    await page.locator(`#set_${target} a[onclick^="removePrescribingDrug"]`).click();
    await page.locator(`#set_${target}`).waitFor({state: 'detached'});
    const fresh = await openRx(session, patient);
    await fresh.locator(`#set_${last}`).waitFor({state: 'attached'});
    h.assert(await fresh.locator(`#set_${first}`).count() === 0, 'The first card reappeared');
    h.assert(await fresh.locator(`#set_${target}`).count() === 0, 'Delete retained the selected card');
    for (const window of [page, pad, fresh]) await window.close();
  });

  // Exercise each distinct sidebar fragment on its actual page. Hold the initial stash read
  // so favorite staging cannot race its response and append the same card twice.
  const sidebarPages = [
    ['allergies', `/rx/showAllergy?demographicNo=${patient}`],
    ['drug chooser', `/rx/searchDrug?demographicNo=${patient}&searchString=${encodeURIComponent(`${marker}-nosuchdrug`)}`],
    ['saved prescriptions', `/rx/ViewStaticScript2?demographicNo=${patient}`],
  ];
  for (const [label, url] of sidebarPages) {
    await session.step(`the ${label} favorite link restores the draft before staging exactly one card`, async () => {
      const name = `${marker}-sidebar-${sidebarPages.findIndex(entry => entry[0] === label)}`;
      const favoriteId = insertFavorite(sql, provider, name);
      // Each handoff owns an explicit pending draft. Earlier steps now save/remove their cards,
      // so relying on them to leave one behind masks whether this handoff preserves the draft.
      const page = await openRx(session, patient);
      const priorName = `${name}-pending`;
      // Staging's asynchronous requests must finish before the navigation below cancels them.
      const priorKey = await stageCustomDrugSettled(page, priorName);
      await h.gotoApp(page, config.baseUrl, url);
      await h.assertNotErrorPage(page, `${label} sidebar`);
      let releaseStash;
      const stashGate = new Promise(resolve => { releaseStash = resolve; });
      let receivedStash;
      const stashReceived = new Promise(resolve => { receivedStash = resolve; });
      let favoriteRequests = 0;
      const isFavorite = request => /\/rx\/useFavorite$/.test(new URL(request.url()).pathname)
        && new URLSearchParams(request.postData() || '').get('favoriteId') === favoriteId;
      page.on('request', request => { if (isFavorite(request)) favoriteRequests += 1; });
      // Staging a card re-runs the page's drug-interaction check (debounced 100 ms) on its own fetch.
      // Closing the page while that fetch is in flight aborts it, which the strict harness reports, so
      // the step waits for the check to settle before closing. networkidle does not cover it: it
      // resolves at once on a page that was already idle before the favourite was staged.
      const isInteractionCheck = request => /\/rx\/interactionWarnings$/.test(new URL(request.url()).pathname);
      let interactionChecks = 0;
      let interactionChange = Date.now();
      const interactionStarted = request => {
        if (isInteractionCheck(request)) { interactionChecks += 1; interactionChange = Date.now(); }
      };
      const interactionSettled = request => {
        if (isInteractionCheck(request)) { interactionChecks -= 1; interactionChange = Date.now(); }
      };
      page.on('request', interactionStarted);
      page.on('requestfinished', interactionSettled);
      page.on('requestfailed', interactionSettled);
      const routePattern = '**/rx/WriteScript*';
      await page.route(routePattern, async route => {
        const request = route.request();
        const params = new URLSearchParams(request.postData() || new URL(request.url()).search);
        if (params.get('parameterValue') === 'iterateStash') {
          receivedStash();
          await stashGate;
        }
        await route.continue();
      });
      try {
        // The Rx page's own sidebar lists favourites as buttons (SideLinksEditFavorites2.jsp, since #6099);
        // the other pages' sidebars still list them as links.
        await page.locator(`:is(a, button)[title="${name}"]`).click();
        await page.waitForURL(/\/rx\/choosePatient\?[^#]*usefav=true/, { timeout: 15000 });
        await Promise.race([stashReceived, page.waitForTimeout(15000).then(() => {
          throw new Error('favorite handoff did not request the initial draft');
        })]);
        await page.waitForTimeout(200);
        h.assert(favoriteRequests === 0, 'favorite staging started before the initial draft finished loading');
        const staged = page.waitForResponse(response => isFavorite(response.request()), { timeout: 20000 });
        releaseStash();
        h.assert((await staged).status() === 200, 'sidebar favorite was not staged successfully');
        await page.waitForLoadState('networkidle');
        const cards = await page.locator('input[id^="drugName_"]').evaluateAll(inputs =>
          inputs.map(input => ({ id: input.id, name: input.value })));
        h.assert(cards.filter(card => card.name === name).length === 1,
          'sidebar favorite did not produce exactly one visible card');
        h.assert(new Set(cards.map(card => card.id)).size === cards.length,
          'the initial draft response duplicated favorite card identifiers');
        h.assert(cards.some(card => card.id === `drugName_${priorKey}` && card.name === priorName),
          'favorite handoff discarded or changed its previously staged custom drug');
        await waitUntil(() => interactionChecks === 0 && Date.now() - interactionChange > 400,
          'the interaction check started by staging to finish');
      } finally {
        releaseStash();
        await page.unroute(routePattern);
        await page.close();
        // The step navigates this page right after staging (to the sidebar page, then through the
        // favourite link) and finally closes it. An interaction check still in flight then is
        // cancelled by the browser because its document went away, which the harness proves
        // (navigatedAway); drop only those. Any other failure of that request stays a finding.
        for (let i = session.recorder.requestFailures.length - 1; i >= 0; i--) {
          const entry = session.recorder.requestFailures[i];
          if (/\/rx\/interactionWarnings$/.test(new URL(entry.url).pathname) && /ERR_ABORTED/.test(entry.errorText || '')
            && typeof entry.navigatedAway === 'function' && entry.navigatedAway()) {
            session.recorder.requestFailures.splice(i, 1);
          }
        }
      }
    });
  }

  await session.step('chooseDrug, legacy reprint, hideCpp and reorderDrug refuse GET', async () => {
    const base = String(config.baseUrl).replace(/\/$/, '');
    const probes = [
      `/rx/chooseDrug?demographicNo=${patient}&BN=&drugId=`,
      `/rx/rePrescribe2?demographicNo=${patient}&drugList=1`,
      '/rx/hideCpp?prescriptId=1&value=true',
      '/rx/reorderDrug?prescriptId=1&position=1',
    ];
    const failures = [];
    for (const probe of probes) {
      const response = await session.context.request.fetch(`${base}${probe}`, { method: 'GET', maxRedirects: 0, timeout: 15000 });
      if (response.status() !== 405) failures.push(`${probe} answered HTTP ${response.status()}, not 405`);
    }
    h.assert(failures.length === 0, `mutator GET probe(s) not refused:\n    - ${failures.join('\n    - ')}`);
  });

  await session.step('useFavorite stages only the caller\'s own favourite', async () => {
    const own = insertFavorite(sql, provider, `${marker}-own`);
    const foreign = insertFavorite(sql, FOREIGN_PROVIDER, `${marker}-foreign`);
    const rx = await openRx(session, patient);

    const refused = await useFavorite(session, rx, patient, foreign);
    h.assert(refused.status === 403, `another provider's favourite answered HTTP ${refused.status}: ${refused.body}`);
    const missing = await useFavorite(session, rx, patient, '999999999');
    h.assert(missing.status === 404, `an unknown favourite answered HTTP ${missing.status}: ${missing.body}`);
    const malformed = await useFavorite(session, rx, patient, 'abc');
    h.assert(malformed.status === 400, `a malformed favourite id answered HTTP ${malformed.status}: ${malformed.body}`);

    const staged = await useFavorite(session, rx, patient, own);
    h.assert(staged.status === 200, `the caller's own favourite answered HTTP ${staged.status}: ${staged.body}`);
    // The stash belongs to the session, so a fresh Rx page for the patient shows the card under
    // the key the page asked for, named after the favourite.
    const again = await openRx(session, patient);
    const card = again.locator('#drugName_424242');
    await card.waitFor({ state: 'attached', timeout: 20000 });
    h.assert((await card.inputValue()).includes(`${marker}-own`),
      'the staged card is not the caller\'s favourite');
    await again.close();
    await rx.close();
  });
}

if (require.main === module) runWorkflow('rx-favorites-choose-drug', workflow);
module.exports = { workflow, clinicalFieldDifferences };
