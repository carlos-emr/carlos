/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * A table that the user can sort, page and search with DataTables:
 *
 *   <table data-start="data-table" data-language='{"url": "/carlos/library/DataTables/i18n/fr-FR.json"}'>
 *
 * DataTables reads its options from the attributes of the table, such as data-page-length="25" and data-order="[]".
 * Alternatively pass data-language-url="/carlos/library/DataTables/i18n/fr-FR.json" for a language file URL.
 */
(function () {
    'use strict';

    carlosPage.start('data-table', (table) => {
        if (typeof window.jQuery !== 'function' || !window.jQuery.fn || typeof window.jQuery.fn.DataTable !== 'function') {
            return;
        }
        const options = table.dataset.languageUrl ? {language: {url: table.dataset.languageUrl}} : {};
        window.jQuery(table).DataTable(options);
    });
}());
