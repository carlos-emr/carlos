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

    function syncProviderSelect() {
        const selected = document.querySelector('input[name="reportAction"]:checked');
        const providerSelect = document.getElementById('providerview');
        if (selected && providerSelect) {
            providerSelect.disabled = selected.value !== 'vr';
        }
    }

    window.carlosPage.start('report.visitControl', function () {
        if (typeof window.flatpickr === 'function') {
            window.flatpickr('#xml_vdate', {dateFormat: 'Y-m-d', allowInput: true});
            window.flatpickr('#xml_appointment_date', {dateFormat: 'Y-m-d', allowInput: true});
        }

        if (typeof window.registerFormSubmit === 'function') {
            if (window.jQuery && window.jQuery.fn && typeof window.jQuery.fn.validate === 'function') {
                const hasOscarDate = Boolean(window.jQuery.validator
                    && window.jQuery.validator.methods
                    && window.jQuery.validator.methods.oscarDate);
                const dateRule = hasOscarDate ? {required: false, oscarDate: true} : {required: false};
                window.jQuery('#visitForm').validate({
                    rules: {
                        xml_vdate: dateRule,
                        xml_appointment_date: dateRule
                    }
                });
            }
            window.registerFormSubmit('visitForm', 'dynamic-content');
        }

        syncProviderSelect();
    });

    window.carlosPage.on('click', {
        'report.visitControl.toggleProvider': syncProviderSelect
    });
}());
