/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/BC/onSearch3rdBillAddr.jsp.
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    const ALLOWED_FIELDS = new Set(['billTo', 'remitTo', 'billto', 'remitto']);
    const OPENER_FORM_FIELD_PATTERN = /^document\.forms\[(\d+)\]\.elements\['([A-Za-z0-9_]+)'\]\.value$/;
    let targetParam = '';
    let targetParam2 = '';

    function setOpenerProperty(opener, path, value) {
        const match = OPENER_FORM_FIELD_PATTERN.exec(path);
        if (!match) {
            return;
        }
        const formIndex = Number(match[1]);
        const fieldName = match[2];
        if (!ALLOWED_FIELDS.has(fieldName)) {
            return;
        }
        const form = opener.document && opener.document.forms && opener.document.forms[formIndex];
        const field = form && form.elements && form.elements[fieldName];
        if (field) {
            field.value = value;
        }
    }

    function fillRecipientForm(opener, dataset) {
        const form = opener.document && opener.document.forms && opener.document.forms[0];
        if (!form) {
            return;
        }
        const attention = dataset.attention || '';
        const companyName = dataset.companyName || '';
        const atten = attention.length > 0 ? ' Attn: ' + attention : '';
        if (form.recipientName) {
            form.recipientName.value = companyName + atten;
        }
        if (form.recipientAddress) {
            form.recipientAddress.value = dataset.address || '';
        }
        if (form.recipientCity) {
            form.recipientCity.value = dataset.city || '';
        }
        if (form.recipientProvince) {
            form.recipientProvince.value = dataset.province || '';
        }
        if (form.recipientPostal) {
            form.recipientPostal.value = dataset.postcode || '';
        }
    }

    function pickAddress(row) {
        const opener = carlosPage.opener();
        if (opener) {
            if (targetParam) {
                const value = row.dataset.billTo || '';
                if (opener.updateElement !== undefined) {
                    if (ALLOWED_FIELDS.has(targetParam)) {
                        opener.updateElement(targetParam, value);
                    }
                } else {
                    setOpenerProperty(opener, targetParam, value);
                }
                if (targetParam2 && opener.updateElement === undefined) {
                    setOpenerProperty(opener, targetParam2, row.dataset.city || '');
                }
            } else {
                fillRecipientForm(opener, row.dataset);
            }
            opener.focus();
        }
        window.close();
    }

    carlosPage.start('billing.bcThirdPartySearch', function (table) {
        targetParam = table.dataset.param || '';
        targetParam2 = table.dataset.param2 || '';
    });

    carlosPage.on('click', {
        'billing.bcThirdPartySearch.pick': function (row) {
            pickAddress(row);
        }
    });

    carlosPage.on('keydown', {
        'billing.bcThirdPartySearch.pickKey': function (row, event) {
            if (event.key === 'Enter' || event.key === ' ') {
                event.preventDefault();
                pickAddress(row);
            }
        }
    });
}());
