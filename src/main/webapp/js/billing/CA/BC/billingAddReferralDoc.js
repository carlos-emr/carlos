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
 * Modifications by CARLOS Contributors, 2026: extracted from billingAddReferralDoc.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function forwardZero(str, len) {
        let returnZeroValue = '';
        for (let i = str.length; i < len; i++) {
            returnZeroValue += '0';
        }
        return returnZeroValue + str;
    }

    // Inside the Administration panel, registerFormSubmit posts this form by AJAX from its own submit
    // handler, which runs after this one; stopping the event here keeps a refused number from being posted.
    function refuseSubmit(event) {
        if (event) {
            event.preventDefault();
            event.stopImmediatePropagation();
        }
        return false;
    }

    function checkBillingNumber(event) {
        const referralField = document.AddReferralDocForm && document.AddReferralDocForm.referral_no;
        if (!referralField || referralField.value.length === 0) {
            window.alert('You must enter a Billing Number');
            return refuseSubmit(event);
        }
        if (referralField.value.length !== 5) {
            if (referralField.value.length < 5) {
                referralField.value = forwardZero(referralField.value, 5);
            } else {
                window.alert('Billing Number must be digits');
                return refuseSubmit(event);
            }
        }
        return true;
    }

    carlosPage.start('billing.bc.addReferralDoc', function (form) {
        form.addEventListener('submit', checkBillingNumber);
        // The Administration panel this page opens in defines registerFormSubmit; opened on its own, the form posts plainly.
        if (typeof window.registerFormSubmit === 'function') {
            window.registerFormSubmit('addReferralDocform', 'dynamic-content');
        }
    });
}());
