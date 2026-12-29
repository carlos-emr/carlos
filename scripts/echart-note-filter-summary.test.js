/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

/*
 * The chart must say which note filter is in use: a shortened list looks like the whole record otherwise.
 * Runs the production page and scripts in a browser against a stand-in server.
 */
const {after, before, test} = require('node:test');
const assert = require('node:assert/strict');
const { launchTestChromium } = require('./lib/test-chromium');
const {openChart, chartNotesPanel, firstNotes} = require('./lib/echart-notes-page');

let browser;
before(async () => { browser = await launchTestChromium(); });
after(async () => { await browser?.close(); });

async function chart() {
  const opened = await openChart(browser, {
    notes: () => ({body: firstNotes()}),
    entry: params => ({body: params.get('ajaxview') ? chartNotesPanel() : ''}),
  });
  await opened.page.locator('#caseNote_note0').waitFor();
  opened.summary = opened.page.locator('#filteredresults');
  opened.tick = (name, value) => opened.page.locator(`#filter input[name="${name}"][value="${value}"]`).check();
  opened.press = async label => {
    const loads = () => opened.requests.filter(request => request.params.get('method') === 'viewNotesOpt').length;
    const before = loads();
    await opened.page.locator('#filter').getByRole('button', {name: label, exact: true}).click();
    await opened.page.locator('#caseNote_note0').waitFor();
    await assert.doesNotReject(async () => { while (loads() === before) await opened.page.waitForTimeout(20); });
  };
  return opened;
}

const text = async locator => (await locator.innerText()).replace(/\s+/g, ' ').trim();

test('an applied filter is named above the notes until it is reset', async () => {
  const {page, requests, errors, summary, tick, press} = await chart();
  assert.equal(await summary.isVisible(), false, 'an unfiltered chart shows no filter line');

  await page.locator('#notesFilterToggle').click();
  await tick('filter_providers', '900001');
  await tick('filter_providers', '900002');
  await tick('issues', '12');
  await tick('note_sort', 'providerName');
  assert.equal(await summary.isVisible(), false, 'a choice that is not applied yet filters nothing');
  await press('Apply filter');

  assert.deepEqual(requests.at(-1).params.getAll('filter_providers'), ['900001', '900002']);
  assert.equal(await page.locator('#filter').isVisible(), false, 'the panel closes');
  assert.equal(await summary.isVisible(), true, 'the filter in use is named');
  const shown = await text(summary);
  assert.match(shown, /Providers: FAKE-Smith, Anna; FAKE-Jones, <b>Ben<\/b> & Co/);
  assert.match(shown, /Issues: FAKE Diabetes/);
  assert.match(shown, /Sort: Provider/);
  assert.match(shown, /^A filter is in use\. Some notes may not be shown\./);
  assert.equal(await summary.locator('b b, img, script').count(), 0, 'names are text, never markup');

  await page.locator('#notesFilterToggle').click();
  await press('Reset Filter');
  assert.equal(requests.at(-1).params.has('filter_providers'), false);
  assert.equal(await summary.isVisible(), false, 'nothing is filtered any more');
  assert.deepEqual(errors, []);
  await page.close();
});

test('All is no filter, and a sort order alone hides no notes', async () => {
  const {page, summary, tick, press} = await chart();
  await page.locator('#notesFilterToggle').click();
  await tick('filter_providers', 'a');
  await tick('issues', 'a');
  await press('Apply filter');
  assert.equal(await summary.isVisible(), false);

  await page.locator('#notesFilterToggle').click();
  await tick('note_sort', 'providerName');
  await press('Apply filter');
  assert.equal(await text(summary), 'Sort: Provider');
  await page.close();
});

test('None with other issues shows only the notes without an issue, and is named so', async () => {
  const {page, summary, tick, press} = await chart();
  await page.locator('#notesFilterToggle').click();
  await tick('issues', '12');
  await tick('issues', 'n');
  await press('Apply filter');
  assert.match(await text(summary), /Issues: None$/);
  await page.close();
});

test('a choice that was not applied does not shorten the older notes loaded later', async () => {
  const {page, requests, tick, press} = await chart();
  await page.locator('#notesFilterToggle').click();
  await tick('filter_providers', '900001');
  await press('Apply filter');
  await page.locator('#notesFilterToggle').click();
  await tick('issues', '13');

  await page.evaluate(() => notesLoadAll());
  await page.locator('#caseNote_note0').first().waitFor();
  const older = requests.at(-1).params;
  assert.equal(older.get('offset'), '20');
  assert.deepEqual(older.getAll('filter_providers'), ['900001'], 'older notes keep the applied filter');
  assert.equal(older.has('issues'), false, 'a tick alone filters nothing');
  await page.close();
});

test('an issue chosen in the side column is named too', async () => {
  const {page, summary, requests} = await chart();
  await page.evaluate(() => { setIssueCheckbox('13'); return filter(false); });
  await summary.waitFor({state: 'visible'});
  assert.match(await text(summary), /Issues: FAKE Asthma$/);
  assert.deepEqual(requests.at(-1).params.getAll('issues'), ['13']);
  await page.evaluate(() => clearIssueFilter());
  await summary.waitFor({state: 'hidden'});
  await page.close();
});
