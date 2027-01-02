/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/ON/billingONDisplay.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let config = {
        diagSearchUrl: '',
        refDocSearchUrl: '',
        codeSearchUrl: ''
    };

    function openRemote(name, url, width, height) {
        const args = 'width=' + width + ',height=' + height + ',resizable=yes,scrollbars=yes,status=0,top=60,left=30';
        const remote = window.open(url, name, args);
        if (remote !== null) {
            if (remote.opener === null) {
                remote.opener = window;
            }
            remote.focus();
        }
        return remote;
    }

    function validateNum(el) {
        if (!el) {
            return true;
        }
        const val = el.value;
        const text = '' + val;
        if (Number.isNaN(Number(val))) {
            window.alert('Item value must be numeric.');
            el.select();
            el.focus();
            return false;
        }
        if (Number(val) > 999.99) {
            window.alert('Item value must be below $1000');
            el.select();
            el.focus();
            return false;
        }
        const decLen = text.indexOf('.');
        if (decLen !== -1 && (text.length - decLen) > 3) {
            window.alert('Item value has a maximum of 2 decimal places');
            el.select();
            el.focus();
            return false;
        }
        return true;
    }

    function validateAllItems() {
        for (let i = 0; i <= 5; i++) {
            const field = document.getElementById('billingamount' + i);
            if (field && !validateNum(field)) {
                return false;
            }
        }
        return true;
    }

    window.carlosPage.start('billing.display', function (form) {
        config = {
            diagSearchUrl: form.dataset.diagSearchUrl || '',
            refDocSearchUrl: form.dataset.refDocSearchUrl || '',
            codeSearchUrl: form.dataset.codeSearchUrl || ''
        };
        if (typeof window.Calendar === 'object' && window.Calendar !== null
            && typeof window.Calendar.setup === 'function') {
            window.Calendar.setup({
                inputField: 'xml_appointment_date',
                ifFormat: '%Y-%m-%d',
                showsTime: false,
                button: 'xml_appointment_date_cal',
                singleClick: true,
                step: 1
            });
            window.Calendar.setup({
                inputField: 'xml_vdate',
                ifFormat: '%Y-%m-%d',
                showsTime: false,
                button: 'xml_vdate_cal',
                singleClick: true,
                step: 1
            });
        }
    });

    window.carlosPage.on('submit', {
        'billing.display.validateAll': function (_form, event) {
            if (!validateAllItems()) {
                event.preventDefault();
            }
        }
    });

    window.carlosPage.on('change', {
        'billing.display.validateNum': function (input) {
            validateNum(input);
        }
    });

    window.carlosPage.on('click', {
        'billing.display.searchDx': function () {
            const form = document.forms.serviceform;
            const nameVal = form && form.xml_diagnostic_detail ? form.xml_diagnostic_detail.value : '';
            const searchVal = form && form.xml_dig_search1 ? form.xml_dig_search1.value : '';
            openRemote(
                'att',
                config.diagSearchUrl + '?name=' + encodeURIComponent(nameVal) + '&search=' + encodeURIComponent(searchVal),
                600,
                600
            );
        },
        'billing.display.searchReferral': function (button) {
            const param = button.dataset.param || '';
            const param2 = button.dataset.param2 || '';
            const target0 = "document.forms[1].elements['" + param + "'].value";
            const target1 = "document.forms[1].elements['" + param2 + "'].value";
            openRemote(
                'att',
                config.refDocSearchUrl + '?param=' + encodeURIComponent(target0) + '&param2=' + encodeURIComponent(target1),
                600,
                600
            );
        },
        'billing.display.searchServiceCode': function (button) {
            const fieldName = button.dataset.field || '';
            const form = document.forms.serviceform;
            const fieldValue = form && form.elements[fieldName] ? form.elements[fieldName].value : '';
            const targetRef = "document.forms[1].elements['" + fieldName + "'].value";
            openRemote(
                'att',
                config.codeSearchUrl + '?name=' + encodeURIComponent(fieldValue)
                    + '&search=&name1=&name2=&nameF=' + encodeURIComponent(targetRef),
                600,
                600
            );
        }
    });
}());
