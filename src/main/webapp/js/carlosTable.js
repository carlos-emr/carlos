/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * A table that the user can sort, page and search with DataTables:
 *
 *   <table data-start="carlos.table" data-language='{"url": "/carlos/library/DataTables/i18n/fr-FR.json"}'>
 *
 * DataTables reads its options from the attributes of the table, such as data-page-length="25" and data-order="[]".
 */
(function () {
    'use strict';

    carlosPage.start('carlos.table', (table) => {
        window.jQuery(table).DataTable();
    });
}());
