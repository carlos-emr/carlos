/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = {};

    function initImageManager(root) {
        try {
            settings = JSON.parse(root.dataset.settings || '{}');
        } catch (err) {
            settings = {};
        }

        if (window.jQuery && window.jQuery.fn && window.jQuery.fn.DataTable) {
            const table = document.getElementById('tblImage');
            if (table && !window.jQuery.fn.DataTable.isDataTable(table)) {
                window.jQuery(table).DataTable({
                    order: [[0, 'asc']],
                    paging: false
                });
            }
        }
    }

    window.carlosPage.start('eform.imageManager', initImageManager);

    window.carlosPage.on('click', {
        'eform.showImage': (link, event) => {
            event.preventDefault();
            window.open(
                link.href,
                link.dataset.window || 'ImagePreview',
                'toolbar=no,location=no,status=yes,menubar=no,scrollbars=yes,resizable=yes,width=700,height=600,left=200,top=0'
            );
        },
        'eform.deleteImage': async (button) => {
            if (!window.confirm(settings.confirmDeleteMessage || 'Are you sure you want to permanently delete this image?')) {
                return;
            }
            if (typeof window.carlosEformPostAction === 'function') {
                await window.carlosEformPostAction(
                    settings.deleteUrl,
                    {filename: button.dataset.filename || ''},
                    settings.contextPath || '',
                    settings.deleteTokenUnavailableMessage || 'Token unavailable'
                );
            }
        }
    });
}());
