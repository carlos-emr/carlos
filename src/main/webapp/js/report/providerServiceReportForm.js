/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    window.carlosPage.start('report.providerServiceForm', function (form) {
        const fields = [form.elements.startDate, form.elements.endDate].filter(Boolean);

        function showValidity(field) {
            const valid = field.validity.valid;
            field.setAttribute('aria-invalid', String(!valid));
            const errorEl = document.getElementById(field.id + 'Error');
            if (errorEl) {
                errorEl.hidden = valid;
            }
            return valid;
        }

        function parseMonth(value) {
            const parts = /^(0[1-9]|1[0-2])\/([0-9]{4})$/.exec(value);
            if (!parts || Number(parts[2]) === 0) {
                return undefined;
            }
            const date = new Date();
            date.setFullYear(Number(parts[2]), Number(parts[1]) - 1, 1);
            date.setHours(0, 0, 0, 0);
            return date;
        }

        fields.forEach(function (field) {
            if (typeof window.flatpickr === 'function') {
                window.flatpickr(field, {
                    dateFormat: 'm/Y',
                    allowInput: true,
                    parseDate: parseMonth,
                    disableMobile: true,
                    errorHandler: function () {
                        field.setCustomValidity('Please enter a month as MM/YYYY.');
                        showValidity(field);
                    },
                    onChange: function (dates) {
                        if (dates.length) {
                            field.setCustomValidity('');
                        }
                        showValidity(field);
                    }
                });
            }
            field.addEventListener('blur', function () {
                showValidity(field);
            });
            field.addEventListener('input', function () {
                field.setCustomValidity('');
                showValidity(field);
            });
        });

        form.addEventListener('submit', function (event) {
            const valid = fields.map(showValidity).every(Boolean);
            if (!valid) {
                event.preventDefault();
                const firstInvalid = fields.find(function (field) {
                    return !field.validity.valid;
                });
                if (firstInvalid) {
                    firstInvalid.focus();
                }
            }
        });
    });
}());
