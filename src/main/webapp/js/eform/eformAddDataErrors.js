/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    document.addEventListener('click', (event) => {
        const trigger = event.target.closest('[data-action="hide-eform-errors"]');
        if (!trigger) {
            return;
        }
        event.preventDefault();
        const container = document.getElementById('hideshow');
        if (container) {
            container.style.display = 'none';
        }
    });
}());
