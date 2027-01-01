/**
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/ON/onSearch3rdBillAddr.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    const ALLOWED_FIELDS = new Set(['billTo', 'remitTo', 'billto', 'remitto']);
    const OPENER_FORM_FIELD_PATTERN = /^document\.forms\[(\d+)\]\.elements\['([A-Za-z0-9_]+)'\]\.value$/;
    let targetParam = '';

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

    function pickAddress(data) {
        const opener = carlosPage.opener();
        if (opener) {
            if (opener.updateElement !== undefined) {
                if (ALLOWED_FIELDS.has(targetParam)) {
                    opener.updateElement(targetParam, data);
                }
            } else {
                setOpenerProperty(opener, targetParam, data);
            }
        }
        window.close();
    }

    carlosPage.start('billing.thirdPartySearch', function (table) {
        targetParam = table.dataset.param || '';
    });

    carlosPage.on('click', {
        'billing.thirdPartySearch.pick': function (row) {
            pickAddress(row.dataset.billTo || '');
        }
    });

    carlosPage.on('keydown', {
        'billing.thirdPartySearch.pickKey': function (row, event) {
            if (event.key === 'Enter' || event.key === ' ') {
                event.preventDefault();
                pickAddress(row.dataset.billTo || '');
            }
        }
    });
}());
