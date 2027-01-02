/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = {};

    function scrollToTop() {
        window.scrollTo({top: 0, behavior: 'smooth'});
    }

    function initEditor(root) {
        try {
            settings = JSON.parse(root.dataset.settings || '{}');
        } catch (err) {
            settings = {};
        }

        const inAdminPanel = Boolean(document.getElementById('dynamic-content'));
        const popupDisplay = document.getElementById('popupDisplay');
        const panelDisplay = document.getElementById('panelDisplay');
        if (inAdminPanel) {
            if (popupDisplay) {
                popupDisplay.style.display = 'none';
            }
            if (panelDisplay) {
                panelDisplay.style.display = 'inline';
            }
        } else if (settings.redirectOnStandaloneSuccess && settings.libraryUrl) {
            window.location.href = settings.libraryUrl;
            return;
        }

        if (typeof window.registerFormSubmit === 'function') {
            window.registerFormSubmit('editform', 'dynamic-content');
        }

        scrollToTop();
    }

    window.carlosPage.start('eform.editor', initEditor);

    window.carlosPage.on('click', {
        'eform.previewLastSaved': () => {
            if (!settings.previewUrl) {
                return;
            }
            window.open(
                settings.previewUrl,
                'PreviewForm',
                'toolbar=no,location=no,status=yes,menubar=no,scrollbars=yes,resizable=yes,width=700,height=600,left=300,top=100'
            );
        }
    });
}());
