/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/ON/billingONEditPrivateCode.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function editForm() {
        return document.forms.baseurl;
    }

    function isNumber(text) {
        for (let i = 0; i < text.length; i++) {
            const c = text.charAt(i);
            if (c === '.') continue;
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    function checkServiceCode() {
        const form = editForm();
        if (!form || form.elements.service_code.value.length === 0) {
            window.alert('You must type in a service code with letters/digits.');
            return false;
        }
        return true;
    }

    function checkAllFields() {
        let valid = checkServiceCode();
        const form = editForm();
        if (!form) {
            return false;
        }
        const fee = form.elements.value.value;
        if (fee.length === 0 || !isNumber(fee)) {
            valid = false;
            window.alert('You must type in a number in the field fee');
        }
        if (form.elements.billingservice_date.value.length < 10) {
            valid = false;
            window.alert('You need to select a date from the calendar.');
        }
        return valid;
    }

    function setFocus() {
        window.focus();
        const form = editForm();
        if (form && form.elements.service_code) {
            form.elements.service_code.focus();
            form.elements.service_code.select();
        }
    }

    window.carlosPage.start('billing.editPrivateCode', function () {
        setFocus();
        if (typeof window.flatpickr === 'function') {
            window.flatpickr('#billingservice_date', { dateFormat: 'Y-m-d', allowInput: true });
        }
    });

    window.carlosPage.on('blur', {
        'billing.editPrivateCode.upperCase': function (field) {
            field.value = field.value.toUpperCase();
        }
    });

    window.carlosPage.on('click', {
        'billing.editPrivateCode.search': function (_button, event) {
            if (!checkServiceCode()) {
                event.preventDefault();
            }
        },
        'billing.editPrivateCode.save': function (_button, event) {
            if (!checkAllFields() || !window.confirm('Are you sure you want to save?')) {
                event.preventDefault();
            }
        },
        'billing.editPrivateCode.delete': function (_button, event) {
            if (!checkServiceCode() || !window.confirm('Are you sure you want to Delete?')) {
                event.preventDefault();
            }
        },
        'billing.editPrivateCode.toggleGst': function (checkbox) {
            const flag = document.getElementById('gstFlag');
            if (flag) {
                flag.value = checkbox.checked ? '1' : '0';
            }
        }
    });
}());
