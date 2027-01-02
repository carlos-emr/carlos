/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    const datePattern = /^[0-9]{4}-[0-9]{2}-[0-9]{2}$/;

    function isValidDate(value) {
        if (!datePattern.test(value)) {
            return false;
        }
        const parsed = new Date(value + 'T00:00:00Z');
        return !Number.isNaN(parsed.getTime()) && parsed.toISOString().substring(0, 10) === value;
    }

    window.carlosPage.start('report.patientList', function (reportForm) {
        if (typeof window.flatpickr === 'function') {
            window.flatpickr('#date_from', {dateFormat: 'Y-m-d', allowInput: true});
            window.flatpickr('#date_to', {dateFormat: 'Y-m-d', allowInput: true});
        }

        const dateFrom = document.getElementById('date_from');
        const dateTo = document.getElementById('date_to');
        if (!dateFrom || !dateTo) {
            return;
        }

        function validateDateRange() {
            dateFrom.setCustomValidity('');
            dateTo.setCustomValidity('');
            if (dateFrom.value && !isValidDate(dateFrom.value)) {
                dateFrom.setCustomValidity('Date From must be a valid date in YYYY-MM-DD format.');
            }
            if (dateTo.value && !isValidDate(dateTo.value)) {
                dateTo.setCustomValidity('Date To must be a valid date in YYYY-MM-DD format.');
            }
            if (isValidDate(dateFrom.value) && isValidDate(dateTo.value) && dateFrom.value > dateTo.value) {
                dateTo.setCustomValidity('Date To must be on or after Date From.');
            }
        }

        dateFrom.addEventListener('input', validateDateRange);
        dateTo.addEventListener('input', validateDateRange);
        reportForm.addEventListener('submit', function (event) {
            validateDateRange();
            if (!reportForm.checkValidity()) {
                event.preventDefault();
                reportForm.reportValidity();
            }
        });
    });
}());
