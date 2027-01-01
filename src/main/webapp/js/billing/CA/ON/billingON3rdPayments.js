/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from billingON3rdPayments.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    /** @param status the status that the invoice gets with the payment, null to leave it as it is */
    function savePayment(status) {
        var date = document.getElementById('paymentDate');
        if (date.value === '') {
            alert('Payment Date is required');
            return;
        }
        // The calendar has marked the date as unreadable. It stops a form submission, not this request.
        if (!date.reportValidity()) {
            return;
        }
        var form = jQuery('#editPayment');
        jQuery.ajax({
            url: form.attr('action'),
            type: 'POST',
            async: false,
            timeout: 30000,
            data: form.serialize() + (status ? '&status=' + encodeURIComponent(status) : ''),
            dataType: 'json',
            success: function (data) {
                if (data == null) {
                    alert('Error happened after getting response!');
                    return;
                }
                if (data.ret == 0) {
                    alert('Save payments successfully!');
                } else {
                    alert(data.reason);
                }
                location.reload(true);
            },
            error: function () {
                alert('Error happened while saving payments!');
            }
        });
    }

    // Read-only and not disabled: the form sends every field of every row, and the rows are read by their position.
    function allowDiscount(selection, row) {
        document.getElementById('discount' + row).readOnly = selection.value !== 'payment';
    }

    function checkAmount(field) {
        if (field.value === '') {
            field.value = '0.00';
        } else if (!/^([1-9]\d{0,9}|0)(\.\d{1,2})?$/.test(field.value)) {
            field.value = '0.00';
            alert('Please enter digital numbers !');
        }
    }

    carlosPage.start('billing.thirdPartyPayments', function () {
        Calendar.setup({
            inputField: 'paymentDate',
            ifFormat: '%Y-%m-%d',
            showsTime: false,
            button: 'btn_date',
            singleClick: true,
            step: 1
        });
    });

    carlosPage.on('change', {
        'billing.thirdPartyPayments.allowDiscount': function (control) {
            allowDiscount(control, control.dataset.row);
        },
        'billing.thirdPartyPayments.checkAmount': function (control) {
            checkAmount(control);
        }
    });

    carlosPage.on('click', {
        'billing.thirdPartyPayments.save': function (control) {
            savePayment(control.dataset.status || null);
        }
    });

    carlosPage.on('dblclick', {
        'billing.thirdPartyPayments.today': function (control) {
            if (typeof window.calToday === 'function') {
                window.calToday(control);
            }
        }
    });
}());
