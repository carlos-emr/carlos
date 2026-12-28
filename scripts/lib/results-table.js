/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');

/** Each result view owns one unpaged table. Rx keeps its inline sorter, even after a profile refresh. */
async function checkTableAssets(view, expected) {
  assert.equal(await view.locator('script[src$="/js/carlos-tables.js"]').count(), expected);
  assert.equal(await view.locator('link[href$="/css/carlos-tables.css"]').count(), expected);
  assert.equal(await view.locator('table[data-carlos-table]').count(), expected);
  const retired = await view.locator('html').evaluate(() => performance.getEntriesByType('resource')
    .some(resource => new URL(resource.name).pathname.includes('/commons/scripts/sort_table/')));
  assert.equal(retired, false, 'A retired table script was requested');
}

async function resultTable(view) {
  const table = view.locator('table[data-carlos-table][data-table-ready]');
  await table.waitFor({state: 'visible'});
  await checkTableAssets(view, 1);
  assert.equal(await table.locator('th[aria-sort]').count(), 0, 'Results must retain server order on load');
  assert.equal(await table.locator('tbody tr[hidden]').count(), 0, 'All rows must stay visible');
  return table;
}

module.exports = {checkTableAssets, resultTable};
