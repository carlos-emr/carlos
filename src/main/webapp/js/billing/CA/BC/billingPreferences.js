/**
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
 * Modifications by CARLOS Contributors, 2026: extracted from billingPreferences.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function defaultPayeeSelect() {
        const invoicePayeeInfoTA = document.getElementById('invoicePayeeInfo');
        const payeeProviderNoSelect = document.getElementById('payeeProviderNo');
        if (!invoicePayeeInfoTA || !payeeProviderNoSelect) {
            return;
        }
        if (payeeProviderNoSelect.value === 'CUSTOM') {
            invoicePayeeInfoTA.disabled = false;
        } else if (payeeProviderNoSelect.value === 'NONE') {
            invoicePayeeInfoTA.disabled = true;
            invoicePayeeInfoTA.value = '';
        } else {
            invoicePayeeInfoTA.disabled = true;
            Array.prototype.forEach.call(payeeProviderNoSelect.options, function (option) {
                if (option.value === payeeProviderNoSelect.value) {
                    invoicePayeeInfoTA.value = option.text;
                }
            });
        }
    }

    function updateDefaultProviderAlert(selected, defaultValue) {
        const alertEl = document.getElementById('default-provider-alert');
        if (!alertEl) {
            return;
        }
        // show override warning whenever a default provider is selected instead of clinic default.
        alertEl.style.display = (selected && selected !== defaultValue) ? '' : 'none';
    }

    carlosPage.on('change', {
        'billing.bc.preferences.payeeChange': defaultPayeeSelect
    });

    carlosPage.start('billing.bc.preferences', function (form) {
        defaultPayeeSelect();
        const defaultValue = form.dataset.clinicDefault || 'clinicdefault';
        const providerSelect = document.getElementById('defaultBillingProvider');
        if (providerSelect) {
            providerSelect.addEventListener('change', function () {
                updateDefaultProviderAlert(providerSelect.value, defaultValue);
            });
            updateDefaultProviderAlert(providerSelect.value, defaultValue);
        }
    });
}());
