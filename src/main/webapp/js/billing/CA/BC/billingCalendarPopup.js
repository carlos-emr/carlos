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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/BC/billingCalendarPopup.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    carlosPage.start('billing.bc.calendarPopup', function () {
        window.focus();
    });

    carlosPage.on('click', {
        'billing.bc.calendarPopup.pick': function (link, event) {
            event.preventDefault();
            const mode = link.dataset.mode;
            const formatted = (link.dataset.year || '') + '-' + (link.dataset.month || '') + '-' + (link.dataset.day || '');
            const opener = carlosPage.opener();
            if (opener && opener.document) {
                if (mode === 'admission') {
                    const field = opener.document.BillingCreateBillingForm
                        && opener.document.BillingCreateBillingForm.xml_vdate;
                    if (field) {
                        field.value = formatted;
                    }
                } else if (mode === 'service') {
                    const field = opener.document.BillingCreateBillingForm
                        && opener.document.BillingCreateBillingForm.xml_appointment_date;
                    if (field) {
                        field.value = formatted;
                    }
                } else {
                    const formName = link.dataset.returnForm || '';
                    const itemName = link.dataset.returnItem || '';
                    const form = formName ? opener.document.forms[formName] : null;
                    const field = form && itemName ? form.elements[itemName] : null;
                    if (field) {
                        field.value = formatted;
                    }
                }
            }
            window.close();
        }
    });
}());
