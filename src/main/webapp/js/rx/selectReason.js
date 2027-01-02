/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    carlosPage.start('rx.selectReason', function (root) {
        var settings = JSON.parse(root.dataset.settings || '{}');
        window.ctx = settings.contextPath || '';
    });

    carlosPage.on('click', {
        'rx.assignPatientDx': function (control) {
            var code = control.dataset.code || '';
            var name = control.dataset.name || '';
            var codeField = document.getElementById('codeTxt');
            var searchField = document.getElementById('jsonDxSearch');
            var description = document.getElementById('jsonDxSearchDescription');
            if (codeField) {
                codeField.value = code;
            }
            if (searchField) {
                searchField.value = code;
                searchField.title = code + ' - ' + name;
                searchField.style.color = 'black';
            }
            if (description) {
                description.textContent = name;
            }
        },
        'rx.toggleArchiveMenu': function (control) {
            var row = document.getElementById(control.dataset.targetId);
            if (row) {
                row.classList.toggle('rx-hidden');
            }
        }
    });

    // Typing a different code makes the shown registry description stale.
    document.addEventListener('input', function (event) {
        if (!event.target || event.target.id !== 'jsonDxSearch') {
            return;
        }
        var codeField = document.getElementById('codeTxt');
        var description = document.getElementById('jsonDxSearchDescription');
        if (codeField) {
            codeField.value = '';
        }
        event.target.title = '';
        if (description) {
            description.textContent = '';
        }
    });
}());
