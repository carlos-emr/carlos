/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const fs = require('node:fs');
const path = require('node:path');

const web = path.resolve(__dirname, '../../src/main/webapp');
const listScript = fs.readFileSync(path.join(web, 'js/inboxhub/inboxhubListMode.js'), 'utf8');

async function loadInboxhubAssets(page) {
    for (const asset of [
        'jquery/jquery-3.7.1.min.js',
        'jquery/jquery-compat.js',
        'DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js',
        'DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js',
    ]) {
        await page.addScriptTag({path: path.join(web, 'library', asset)});
    }
}

module.exports = {listScript, loadInboxhubAssets};
