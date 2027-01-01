/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    carlosPage.start('casemgmt.uploadimage', (body) => {
        window.self.focus();
        if (body.dataset.uploadSuccess === 'true') {
            if (window.opener && window.opener.location) {
                window.opener.location.reload();
            }
            window.self.close();
        }
    });

    carlosPage.on('submit', {
        'casemgmt.validatePhotoUpload': (form, event) => {
            const input = document.getElementById('clientImage');
            const file = input && input.files ? input.files[0] : null;
            if (!file) {
                window.alert(form.dataset.emptyMessage || 'Please specify a picture path and name for the upload.');
                event.preventDefault();
            }
        },
        'casemgmt.confirmClearPhoto': (form, event) => {
            if (!window.confirm(form.dataset.confirmMessage || 'Are you sure you want to remove the client photo?')) {
                event.preventDefault();
            }
        }
    });

    carlosPage.on('click', {
        'casemgmt.closeWindow': () => {
            window.self.close();
        }
    });
}());
