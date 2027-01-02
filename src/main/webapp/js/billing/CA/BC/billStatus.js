/**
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
 * Modifications by CARLOS Contributors, 2027: derived from billing/CA/BC/billStatus.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function checkChecked() {
        const resubmitButton = document.getElementById('resubmitButton');
        const settleButton = document.getElementById('settleButton');
        if (!resubmitButton || !settleButton) {
            return;
        }
        const hasChecked = document.querySelectorAll('input[name^="billCheck"]:enabled:checked').length > 0;
        resubmitButton.disabled = !hasChecked;
        settleButton.disabled = !hasChecked;
    }

    function billTypeOnly(showElementName) {
        const form = document.serviceform;
        if (!form || !showElementName) {
            return;
        }
        form.showMSP.checked = false;
        form.showWCB.checked = false;
        form.showPRIV.checked = false;
        form.showICBC.checked = false;
        if (form.elements[showElementName]) {
            form.elements[showElementName].checked = true;
        }
    }

    function initBillStatus() {
        document.addEventListener('click', function (event) {
            if (!event.target) {
                return;
            }
            if (event.target.id === 'checkAll') {
                const isChecked = event.target.checked;
                document.querySelectorAll('input[name^="billCheck"]:enabled').forEach(function (el) {
                    el.checked = isChecked;
                });
                checkChecked();
            } else if (event.target.matches('input[name^="billCheck"]')) {
                checkChecked();
            }
        });
        document.addEventListener('change', function (event) {
            if (event.target && event.target.id === 'checkAll') {
                checkChecked();
            }
        });
        checkChecked();
        if (typeof window.flatpickr === 'function') {
            window.flatpickr('#xml_vdate', {dateFormat: 'Y-m-d', allowInput: true});
            window.flatpickr('#xml_appointment_date', {dateFormat: 'Y-m-d', allowInput: true});
        }
    }

    carlosPage.on('click', {
        'billing.bc.billStatus.billTypeOnly': function (control, event) {
            event.preventDefault();
            billTypeOnly(control.dataset.field);
        },
        'billing.bc.billStatus.fillEndDate': function (control, event) {
            event.preventDefault();
            if (document.serviceform && document.serviceform.xml_appointment_date) {
                document.serviceform.xml_appointment_date.value = control.dataset.date || '';
            }
        },
        'billing.bc.billStatus.setDemographic': function (control, event) {
            event.preventDefault();
            if (document.serviceform && document.serviceform.demographicNo) {
                document.serviceform.demographicNo.value = control.dataset.demoNo || '';
            }
        }
    });

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', initBillStatus);
    } else {
        initBillStatus();
    }
}());
