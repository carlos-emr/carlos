/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: extracted from WEB-INF/jsp/admin/UsageReport.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    carlosPage.start('admin.usageReport', (root) => {
        if (typeof window.flatpickr === 'function') {
            window.flatpickr('#startDate', {dateFormat: 'Y-m-d', allowInput: true});
            window.flatpickr('#endDate', {dateFormat: 'Y-m-d', allowInput: true});
        }

        if (window.jQuery && window.jQuery.fn && typeof window.jQuery.fn.validate === 'function') {
            const hasOscarDate = Boolean(window.jQuery.validator
                && window.jQuery.validator.methods
                && window.jQuery.validator.methods.oscarDate);
            const dateRule = hasOscarDate ? {required: true, oscarDate: true} : {required: true};
            window.jQuery('#usageForm').validate({
                rules: {
                    startDate: dateRule,
                    endDate: dateRule
                }
            });
        }

        if (window.bootstrap && typeof window.bootstrap.Tooltip === 'function') {
            root.querySelectorAll('.tooltips a[data-bs-toggle="tooltip"]').forEach((el) => {
                new window.bootstrap.Tooltip(el);
            });
        }

        if (typeof window.registerFormSubmit === 'function') {
            window.registerFormSubmit('usageForm', 'dynamic-content');
        }
    });
}());
