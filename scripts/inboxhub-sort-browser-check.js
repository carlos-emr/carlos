/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// node scripts/inboxhub-sort-browser-check.js — shipped InboxHub list script and DataTables in Chromium.
const assert = require('node:assert/strict');
const {launchBrowser} = require('./lib/playwright-harness');
const {listScript, loadInboxhubAssets} = require('./lib/inboxhub-browser');

function row(id, name) {
    const date = '2026-12-0' + id;
    return `<tr id="labdoc_HL7_${id}"><td></td><td>${name}</td><td></td><td></td><td></td>
        <td data-order="${date}">${date}</td><td></td><td></td><td></td><td></td></tr>`;
}

async function checkSort() {
    const browser = await launchBrowser({chromePath: process.env.CHROME_PATH || process.env.CHROMIUM_PATH});
    try {
        const page = await browser.newPage();
        const errors = [];
        page.on('pageerror', error => errors.push(error.message));
        const rows = [
            row(1, '<a>*Zed</a>'), row(2, '<a>Éva</a>'), row(3, '<a>A &amp; B</a>'), row(4, ' '),
            row(5, '<a>a-B</a>'), row(6, '<a>&lt;Abc&gt;</a>'), row(7, '<a>!</a>'), row(8, ''),
        ];
        await page.setContent(`<table id="inbox_table"><thead><tr>${'<th></th>'.repeat(10)}</tr></thead>
            <tbody>${rows.join('')}</tbody></table>`);
        await loadInboxhubAssets(page);
        await page.addScriptTag({content: listScript});
        await page.evaluate(() => initInboxhubListTable(document.getElementById('inbox_table')));
        const ids = () => page.locator('#inbox_table tbody tr').evaluateAll(
            rows => rows.map(row => Number(row.id.slice('labdoc_HL7_'.length))));
        assert.deepEqual(await ids(), [8, 7, 6, 5, 4, 3, 2, 1]);

        // Count HTML parses separately from fixture setup. Sorting reads the decoded DOM.
        await page.evaluate(() => {
            window.parses = 0;
            const parse = DOMParser.prototype.parseFromString;
            DOMParser.prototype.parseFromString = function (...args) {
                window.parses++;
                return parse.apply(this, args);
            };
            window.table = jQuery('#inbox_table').DataTable();
            table.order([1, 'asc']).draw(false);
        });
        // 'Éva' still sorts as 'va', '*' is ignored, and '!' has an empty normalized
        // key distinct from raw blanks. Equal names retain their prior date order.
        assert.deepEqual(await ids(), [7, 5, 3, 6, 2, 1, 8, 4]);
        await page.evaluate(() => { table.order([1, 'desc']).draw(false); });
        assert.deepEqual(await ids(), [1, 2, 6, 5, 3, 7, 8, 4]);
        assert.equal(await page.evaluate(() => window.parses), 0);

        // Append the next page, acknowledge a row and update an existing cell.
        await page.evaluate(() => {
            const next = document.querySelector('#labdoc_HL7_1').cloneNode(true);
            next.id = 'labdoc_HL7_9';
            next.cells[1].textContent = 'Wind';
            table.row.add(next).draw(false);
        });
        assert.deepEqual(await ids(), [1, 9, 2, 6, 5, 3, 7, 8, 4]);
        await page.evaluate(() => {
            table.row('#labdoc_HL7_1').remove().draw(false);
            table.cell('#labdoc_HL7_9', 1).data('AA').draw(false);
        });
        assert.deepEqual(await ids(), [2, 6, 5, 3, 9, 7, 8, 4]);
        await page.evaluate(() => { table.order([1, 'asc']).draw(false); });
        assert.deepEqual(await ids(), [7, 9, 5, 3, 6, 2, 8, 4]);
        assert.deepEqual(errors, []);
    } finally {
        await browser.close();
    }
}

checkSort().catch(error => { console.error(error); process.exitCode = 1; });
