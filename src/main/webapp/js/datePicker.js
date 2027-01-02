/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * A date field initialized with Flatpickr:
 *
 *   <input type="text" data-start="date-picker" data-date-format="Y-m-d" data-allow-input="true">
 *
 * Defaults to dateFormat 'Y-m-d' and allowInput true (pass data-allow-input="false" to disable manual typing).
 */
(function () {
    'use strict';

    carlosPage.start('date-picker', (field) => {
        if (typeof window.flatpickr !== 'function') {
            return;
        }
        window.flatpickr(field, {
            dateFormat: field.dataset.dateFormat || 'Y-m-d',
            allowInput: field.dataset.allowInput !== 'false'
        });
    });
}());
