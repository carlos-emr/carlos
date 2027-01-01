/**
 * Copyright (c) 2001-2002. Andromedia. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/BC/support/*.jsp.
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    const IDENTIFIER_PATTERN = /^[A-Za-z_][A-Za-z0-9_]*$/;
    let formName = '';
    let fieldName = '';
    let feeFieldName = '';
    let missingConfigMessage = 'Error: Missing form configuration. Cannot transfer the selected code.';

    function readConfig() {
        return IDENTIFIER_PATTERN.test(formName) && IDENTIFIER_PATTERN.test(fieldName);
    }

    function pickCode(code, fee, updateFee) {
        if (!readConfig()) {
            window.alert(missingConfigMessage);
            return;
        }
        const opener = carlosPage.opener();
        if (opener) {
            const targetForm = opener.document && opener.document[formName];
            if (targetForm && targetForm[fieldName]) {
                targetForm[fieldName].value = code;
            }
            if (updateFee) {
                if (targetForm && IDENTIFIER_PATTERN.test(feeFieldName) && targetForm[feeFieldName]) {
                    targetForm[feeFieldName].value = fee;
                }
                const valueEle = opener.document && opener.document.getElementById('billValue');
                if (valueEle) {
                    valueEle.value = fee;
                }
                const valDisp = opener.document && opener.document.getElementById('valueDisplay');
                if (valDisp) {
                    valDisp.textContent = fee;
                }
            }
            opener.focus();
        }
        window.close();
    }

    carlosPage.start('billing.supportPicker', function (table) {
        formName = table.dataset.formName || '';
        fieldName = table.dataset.fieldName || '';
        feeFieldName = table.dataset.feeFieldName || '';
        if (table.dataset.missingConfigMessage) {
            missingConfigMessage = table.dataset.missingConfigMessage;
        }
    });

    carlosPage.on('click', {
        'billing.supportPicker.pick': function (link, event) {
            event.preventDefault();
            pickCode(link.dataset.code || '', '', false);
        },
        'billing.supportPicker.pickFee': function (link, event) {
            event.preventDefault();
            pickCode(link.dataset.code || '', link.dataset.fee || '', true);
        }
    });
}());
