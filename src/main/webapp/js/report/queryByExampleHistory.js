/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    window.carlosPage.start('report.qbe.history', function (root) {
        if (typeof window.flatpickr !== 'function') {
            return;
        }
        const localeCode = root.dataset.flatpickrLanguage || 'en';
        let fromPicker = null;
        let toPicker = null;

        function syncFrom(selectedDates, dateStr, instance) {
            const fromDate = instance.selectedDates[0];
            if (!toPicker) {
                return;
            }
            const toDate = toPicker.selectedDates[0];
            if (fromDate) {
                toPicker.set('minDate', fromDate);
                if (toDate && toDate < fromDate) {
                    toPicker.setDate(fromDate, true);
                }
            } else {
                toPicker.set('minDate', null);
            }
        }

        function syncTo(selectedDates, dateStr, instance) {
            const toDate = instance.selectedDates[0];
            if (!fromPicker) {
                return;
            }
            const fromDate = fromPicker.selectedDates[0];
            if (toDate) {
                fromPicker.set('maxDate', toDate);
                if (fromDate && fromDate > toDate) {
                    fromPicker.setDate(toDate, true);
                }
            } else {
                fromPicker.set('maxDate', null);
            }
        }

        const fromPickerOptions = {
            dateFormat: 'Y-m-d',
            allowInput: true,
            onChange: syncFrom,
            onClose: syncFrom
        };
        const toPickerOptions = {
            dateFormat: 'Y-m-d',
            allowInput: true,
            onChange: syncTo,
            onClose: syncTo
        };

        const hasRequestedLocale = localeCode !== 'en'
            && window.flatpickr.l10ns
            && window.flatpickr.l10ns[localeCode];
        if (hasRequestedLocale) {
            fromPickerOptions.locale = localeCode;
            toPickerOptions.locale = localeCode;
        }

        fromPicker = window.flatpickr('#startDateInput', fromPickerOptions);
        toPicker = window.flatpickr('#endDateInput', toPickerOptions);
        window._FromPicker = fromPicker;
        window._ToPicker = toPicker;
    });

    window.carlosPage.on('click', {
        'report.qbe.addToFavorite': function (button) {
            const queryField = document.getElementById('newQuery');
            const form = document.getElementById('favouriteForm');
            if (queryField && form) {
                queryField.value = button.dataset.query || '';
                form.submit();
            }
        },
        'report.qbe.dismissAlert': function (button) {
            const alert = button.closest('.alert');
            if (alert) {
                alert.style.display = 'none';
            }
        }
    });
}());
