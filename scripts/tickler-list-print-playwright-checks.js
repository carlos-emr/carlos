#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * tickler-list-print — issue #6945: printing the tickler list printed an empty page.
 *
 * WHY THIS CHECK EXISTS. The tickler list hides its search box when printed, so the printout is the
 * list itself. The search box's element was never closed, so the browser put the whole results
 * table inside it, and print hid the table with the search box: the printout came out blank, and
 * nothing on screen showed why. The search box now ends with its own form.
 *
 * User path: Schedule ▸ Tickler (tickler/ViewTicklerMain) ▸ search for the tickler ▸ print (the
 * check emulates print media, as the browser's print preview applies it).
 *
 * Asserted, on the harness's owned FAKE patient:
 *   1. On screen the results table is not inside the search box, and both are shown.
 *   2. In print the search box is hidden and the table, with the tickler's row and its message, is
 *      printed.
 *
 * Fixtures: one tickler for the owned patient (lib/concurrency-tickler.js seedTickler), removed by
 * cleanup with its comment and history rows. The saved list view is not changed.
 *
 * Expected: PASS. Without the fix step 1 fails (the table is inside the search box) and step 2
 * would print an empty table.
 */
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { runWorkflow } = require('./lib/workflow-session');
const { seedTickler } = require('./lib/concurrency-tickler');
const { waitForTicklerTable } = require('./tickler-forward-filters-playwright-checks');

const TIMEOUT = 30000;

/**
 * Shows the active ticklers of every provider, which includes the seeded one, whatever list view the
 * test user saved: the page restores a saved status, provider, assignee and MRP. Create Report reloads
 * the table with them and, unlike Save View, stores nothing. A choice the page does not offer (the
 * multisite assignee list, say) is left as it is.
 */
async function showEveryActiveTickler(page) {
  for (const [id, value] of [['ticklerview', 'A'], ['providerview', 'all'], ['assignedTo', 'all'], ['mrpview', 'all']]) {
    const select = page.locator(`select#${id}`);
    if (await select.count() === 1 && await select.locator(`option[value="${value}"]`).count() > 0) {
      await select.selectOption(value);
    }
  }
  await page.locator('#formSubmitBtn').click();
  await waitForTicklerTable(page);
}

async function workflow(s) {
  const tickler = seedTickler(s, 'printed tickler');
  let list;
  const row = () => list.locator('#ticklerResults tbody tr', { hasText: tickler.message }).first();

  await s.step('on screen the results table is shown outside the search box', async () => {
    const opened = await ui.clickOpensPopupOrNavigates(s.schedule, s.schedule.locator('a:has(#oscar_new_tickler)').first(),
      { context: s.context, recorder: s.recorder, label: 'tickler-list', timeout: TIMEOUT });
    list = opened.page;
    h.assert(h.pathOnly(list.url()).endsWith('/tickler/ViewTicklerMain'), 'The schedule Tickler link did not open the tickler list');
    await waitForTicklerTable(list);
    await showEveryActiveTickler(list);
    await list.locator('#ticklerResults_filter input[type="search"]').fill(tickler.message);
    await row().waitFor({ state: 'visible', timeout: TIMEOUT });
    h.assert(await list.locator('.searchBox').first().isVisible(), 'The search box is not shown on screen');
    h.assert(await list.locator('#ticklerResults').evaluate(table => !table.closest('.searchBox')),
      'The results table is inside the search box, so printing (which hides the search box) prints no list');
  });

  await s.step('in print the search box is hidden and the tickler is printed', async () => {
    await list.emulateMedia({ media: 'print' });
    try {
      h.assert(!await list.locator('.searchBox').first().isVisible(), 'The search box is printed');
      const height = await list.locator('#ticklerResults').evaluate(table => table.getBoundingClientRect().height);
      h.assert(height > 0, `The printed results table is ${height}px high`);
      h.assert(await row().isVisible(), 'The tickler\'s row is not printed');
      h.assert((await row().innerText()).includes(tickler.message), 'The printed row does not show the tickler\'s message');
    } finally {
      await list.emulateMedia({ media: 'screen' });
    }
  });
}

if (require.main === module) runWorkflow('tickler-list-print', workflow, { openPatient: true });
module.exports = { workflow };
