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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026: extracted from billingAccountReports.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function setUIState(form) {
        if (!form || !form.repType) {
            return;
        }
        const repType = form.repType.value;
        form.selProv.disabled = false;
        form.selPayee.disabled = false;
        form.selAccount.disabled = false;
        if (repType === 'REP_INVOICE' || repType === 'REP_ACCOUNT_REC' || repType === 'REP_REJ') {
            form.selProv.disabled = true;
            form.selPayee.disabled = true;
        }
    }

    function clearField(fieldName) {
        const form = document.forms[0];
        if (!form) {
            return;
        }
        if (fieldName === 'xml_appointment_date' && form.xml_appointment_date) {
            form.xml_appointment_date.value = '';
        } else if (fieldName === 'xml_vdate' && form.xml_vdate) {
            form.xml_vdate.value = '';
        }
    }

    carlosPage.on('change', {
        'billing.bc.accountReports.repTypeChange': function (select) {
            setUIState(select.form);
        }
    });

    carlosPage.on('click', {
        'billing.bc.accountReports.clearField': function (link, event) {
            event.preventDefault();
            clearField(link.dataset.field);
        },
        'billing.bc.accountReports.noop': function (_link, event) {
            event.preventDefault();
        }
    });

    carlosPage.start('billing.bc.accountReports', function (form) {
        setUIState(form);
        if (window.Calendar && typeof window.Calendar.setup === 'function') {
            window.Calendar.setup({
                inputField: 'xml_vdate',
                ifFormat: '%Y-%m-%d',
                showsTime: false,
                button: 'hlSDate',
                singleClick: true,
                step: 1
            });
            window.Calendar.setup({
                inputField: 'xml_appointment_date',
                ifFormat: '%Y-%m-%d',
                showsTime: false,
                button: 'hlADate',
                singleClick: true,
                step: 1
            });
        }
    });
}());
