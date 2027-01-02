/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 */
(function () {
    'use strict';

    function showItem(id) {
        const el = document.getElementById(id);
        if (el) {
            el.style.display = '';
        }
    }

    function hideItem(id) {
        const el = document.getElementById(id);
        if (el) {
            el.style.display = 'none';
        }
    }

    function hideExtraName(ele) {
        if (!ele || ele.selectedIndex < 0) {
            return;
        }
        if (ele.options[ele.selectedIndex].value != -1) {
            hideItem('providerName');
        } else {
            showItem('providerName');
            const nameField = document.getElementById('providerName');
            if (nameField) {
                nameField.focus();
            }
        }
    }

    // Copies the chosen reason into the posted "reason" field, then lets the save go ahead (issue #4992).
    function process(formInject) {
        const otherReason = formInject.dataset.otherReason || '';
        for (var i = 0; i < formInject.reason_check.length; i++) {
            if (formInject.reason_check[i].checked) {
                if (formInject.reason_check[i].value == otherReason) {
                    const otherText = document.getElementById('reasonOtherText');
                    formInject.reason.value = otherText ? otherText.value : '';
                } else {
                    formInject.reason.value = formInject.reason_check[i].value;
                }
                break;
            }
        }
        return true;
    }

    carlosPage.start('rh.addInjection', function () {
        // Legacy globals expected by form/formScripts.js.
        window.choiceFormat = [6, 7, 8, 9, 12, 13];
        window.allNumericField = [14, 15];
        window.allMatch = null;
        window.resizeTo(768, 833);
        if (typeof Calendar !== 'undefined' && Calendar.setup
                && document.getElementById('prevDate') && document.getElementById('date')) {
            Calendar.setup({
                inputField: 'prevDate',
                ifFormat: '%Y-%m-%d',
                showsTime: false,
                button: 'date',
                singleClick: true,
                step: 1
            });
        }
        hideExtraName(document.getElementById('providerDrop'));
    });

    carlosPage.on('change', {
        'rh.provider-changed': function (select) {
            hideExtraName(select);
        }
    });

    carlosPage.on('submit', {
        'rh.submit-injection': function (form, event) {
            if (!process(form)) {
                event.preventDefault();
            }
        }
    });
}());
