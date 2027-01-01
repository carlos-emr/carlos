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
 * Modifications by CARLOS Contributors, 2026: extracted from billingAddCode.jsp and billingAddPrivateCode.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    // The server refuses the same prices (BcFeeScheduleService.isPrice).
    function isPrice(text) {
        const price = String(text ?? '').trim();
        return price.length <= 8 && /^(\d+(\.\d{1,2})?|\.\d{1,2})$/.test(price);
    }

    function checkUnits(form, event) {
        const valueField = document.BillingAddCodeForm && document.BillingAddCodeForm.value;
        if (!valueField || !isPrice(valueField.value)) {
            const message = form && form.dataset ? form.dataset.invalidPriceMessage : '';
            window.alert(message || 'Price has to be a numeric value.');
            if (valueField) {
                valueField.focus();
            }
            if (event) {
                event.preventDefault();
            }
            return false;
        }
        return true;
    }

    carlosPage.on('submit', {
        'billing.bc.fee.checkUnits': checkUnits
    });

    carlosPage.on('click', {
        'billing.bc.fee.back': function (button) {
            if (button.dataset.backUrl) {
                window.location.assign(button.dataset.backUrl);
            }
        }
    });
}());
