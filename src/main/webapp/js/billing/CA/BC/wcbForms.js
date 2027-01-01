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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/BC/wcbForms.jsp.
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function openWcbWindow(url, windowName) {
        if (typeof window.popup === 'function') {
            window.popup(700, 960, url, windowName);
        } else {
            window.open(url, windowName, 'height=700,width=960,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes');
        }
    }

    carlosPage.on('click', {
        'billing.wcbForms.newForm': function (link, event) {
            event.preventDefault();
            const billForm = document.BillingCreateBillingForm;
            let physician = billForm && billForm.xml_provider ? billForm.xml_provider.value : '';
            if (!physician || physician === 'none') {
                physician = link.dataset.defaultProvider || '';
            }
            const demographicNo = link.dataset.demographicNo || '';
            const url = (link.dataset.formUrl || '')
                + '?demographic_no=' + encodeURIComponent(demographicNo)
                + '&formId=0&provNo=' + encodeURIComponent(physician)
                + '&parentAjaxId=forms&hideToBill=true';
            openWcbWindow(url, demographicNo + 'NEWWCB');
        },
        'billing.wcbForms.openForm': function (link, event) {
            event.preventDefault();
            openWcbWindow(link.getAttribute('href') || '', link.dataset.windowName || '_blank');
        },
        'billing.wcbForms.populate': function (link, event) {
            event.preventDefault();
            if (typeof window.checkifSet === 'function') {
                window.checkifSet(link.dataset.icd9 || '', link.dataset.feeItem || '', link.dataset.extraFeeItem || '');
            }
        }
    });
}());
