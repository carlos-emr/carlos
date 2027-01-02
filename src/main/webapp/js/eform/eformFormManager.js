/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = {};

    function readSettings(root) {
        try {
            return JSON.parse(root.dataset.settings || '{}');
        } catch (err) {
            return {};
        }
    }

    function openPopup(url, name, width, height) {
        const features = 'toolbar=no,location=no,status=yes,menubar=no,scrollbars=yes,resizable=yes,width='
            + width + ',height=' + height + ',left=200,top=0';
        window.open(url, name, features);
    }

    function initManager(root) {
        settings = readSettings(root);
        if (typeof window.registerFormSubmit === 'function') {
            window.registerFormSubmit('eformImportForm', 'dynamic-content');
        }
        if (window.bootstrap) {
            root.querySelectorAll('[data-bs-toggle="popover"]').forEach((el) => {
                new window.bootstrap.Popover(el);
            });
            if (settings.openImport) {
                const importTab = root.querySelector('a[href="#import"]');
                if (importTab) {
                    window.bootstrap.Tab.getOrCreateInstance(importTab).show();
                }
            }
        }
        if (window.jQuery && window.jQuery.fn && window.jQuery.fn.DataTable) {
            const currentTable = document.getElementById('eformTbl');
            if (currentTable && !window.jQuery.fn.DataTable.isDataTable(currentTable)) {
                window.jQuery(currentTable).DataTable({
                    paging: false,
                    columnDefs: [{orderable: false, targets: [0]}]
                });
            }
        }
    }

    function initDeleted(root) {
        settings = readSettings(root);
        if (window.jQuery && window.jQuery.fn && window.jQuery.fn.DataTable) {
            const deletedTable = document.getElementById('tblDeletedEforms');
            if (deletedTable && !window.jQuery.fn.DataTable.isDataTable(deletedTable)) {
                window.jQuery(deletedTable).DataTable({
                    order: [[0, 'asc']]
                });
            }
        }
    }

    window.carlosPage.start('eform.manager', initManager);
    window.carlosPage.start('eform.managerDeleted', initDeleted);

    window.carlosPage.on('click', {
        'eform.preview': (link, event) => {
            event.preventDefault();
            openPopup(link.href, link.dataset.window || 'FormPreview',
                link.dataset.windowWidth || '900', link.dataset.windowHeight || '600');
        },
        'eform.deleteTemplate': async (control, event) => {
            event.preventDefault();
            if (!window.confirm(settings.confirmDeleteMessage || 'Are you sure you want to delete this eForm?')) {
                return;
            }
            if (typeof window.carlosEformPostAction === 'function') {
                await window.carlosEformPostAction(
                    settings.deleteUrl,
                    {fid: control.dataset.fid || ''},
                    settings.contextPath || '',
                    settings.deleteTokenUnavailableMessage || 'Token unavailable'
                );
            }
        },
        'eform.restoreTemplate': async (control, event) => {
            event.preventDefault();
            if (typeof window.carlosEformPostAction === 'function') {
                await window.carlosEformPostAction(
                    settings.restoreUrl,
                    {fid: control.dataset.fid || ''},
                    settings.contextPath || '',
                    settings.restoreTokenUnavailableMessage || 'Token unavailable'
                );
            }
        }
    });
}());
