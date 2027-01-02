/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    // The database compares group names case- and accent-insensitively (utf8mb4_general_ci), so the
    // page folds both the same way to warn about duplicates before the server refuses them. Lower
    // case, not upper case: toUpperCase() expands "ß" to "SS", which would block a name such as
    // "Strassé" next to "Straße" that the database treats as a different group. This is feedback
    // only; the server-side duplicate check in RBTGroupManager stays authoritative.
    function foldName(text) {
        return text.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();
    }

    function groupExists(textInput) {
        const folded = foldName(textInput);
        const rows = document.querySelectorAll('#groupListTbl tbody tr');
        for (const row of rows) {
            const firstCell = row.cells[0];
            const title = firstCell ? firstCell.getAttribute('title') : null;
            if (title && foldName(title.trim()) === folded) {
                return true;
            }
        }
        return false;
    }

    function validateGroupName(input) {
        const value = input.value.trim();
        const exists = value !== '' && groupExists(value);
        // The column holds 255 characters (code points), which is not what maxlength counts (UTF-16
        // units), so the limit is checked here and the server enforces the same count.
        const tooLong = Array.from(value).length > 255;
        input.classList.toggle('is-invalid', tooLong);

        const addButtons = document.querySelectorAll('.groupAdd');
        const warnings = document.querySelectorAll('.textExists');
        if (value !== '' && !exists && !tooLong) {
            addButtons.forEach((el) => {
                el.removeAttribute('disabled');
                el.classList.add('btn-success');
            });
            warnings.forEach((el) => {
                el.style.display = 'none';
            });
        } else if (exists) {
            addButtons.forEach((el) => {
                el.setAttribute('disabled', 'disabled');
                el.classList.remove('btn-success');
            });
            warnings.forEach((el) => {
                el.style.display = 'block';
            });
        } else {
            addButtons.forEach((el) => {
                el.setAttribute('disabled', 'disabled');
                el.classList.remove('btn-success');
            });
            warnings.forEach((el) => {
                el.style.display = 'none';
            });
        }
    }

    window.carlosPage.on('change', {
        'rbt.groups.validate': (input) => validateGroupName(input)
    });

    window.carlosPage.on('keyup', {
        'rbt.groups.validate': (input) => validateGroupName(input)
    });

    window.carlosPage.on('click', {
        'rbt.groups.add-selected': () => {
            const form = document.getElementById('templateToGroupForm');
            if (form) {
                form.submit();
            }
            const modalEl = document.getElementById('selectTemplatesModal');
            if (modalEl && window.bootstrap && window.bootstrap.Modal) {
                window.bootstrap.Modal.getOrCreateInstance(modalEl).hide();
            }
        },
        'rbt.groups.confirm-submit': (link, event) => {
            event.preventDefault();
            const message = link.dataset.confirmMessage || 'Are you sure?';
            if (window.confirm(message)) {
                const form = link.closest('form');
                if (form) {
                    form.submit();
                }
            }
        }
    });
}());
