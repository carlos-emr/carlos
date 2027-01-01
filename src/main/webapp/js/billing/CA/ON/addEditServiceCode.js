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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/ON/addEditServiceCode.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function displayStyleText(value) {
        var tmp = value.split(',');
        var display = document.getElementById('displayStyle');
        if (display) {
            display.value = tmp[1];
        }
    }

    function setfocus() {
        var optionElements = document.getElementById('servicecode_style');
        if (optionElements && optionElements.selectedIndex >= 0) {
            displayStyleText(optionElements.options[optionElements.selectedIndex].value);
        }
        window.focus();
        if (document.forms[0] && document.forms[0].service_code) {
            document.forms[0].service_code.focus();
            document.forms[0].service_code.select();
        }
    }

    function onSearch() {
        return checkServiceCode();
    }

    function onSave() {
        var ret = checkServiceCode();
        if (ret === true) {
            ret = checkAllFields();
        }
        if (ret === true) {
            ret = window.confirm('Are you sure you want to save?');
        }
        return ret;
    }

    function checkServiceCode() {
        var b = true;
        if (document.forms[0].service_code.value.length !== 5 || !isServiceCode(document.forms[0].service_code.value)) {
            b = false;
            window.alert("You must type in a service code with 5 (upper case) letters/digits. The service code ends with 'A' or 'B'...");
        }
        return b;
    }

    function isServiceCode(s) {
        if (s.length === 0) return true;
        if (s.length !== 5) return false;
        if (s.charAt(0) < 'A' || s.charAt(0) > 'Z') return false;
        if (s.charAt(4) < 'A' || s.charAt(4) > 'Z') return false;

        for (var i = 1; i < s.length - 1; i++) {
            var c = s.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    function checkAllFields() {
        var b = true;
        var form = document.forms[0];
        if (form.value.value.length > 0 && form.percentage.value.length > 0) {
            b = false;
            window.alert('You can NOT type in a fee and a percentage at the same time. (leave one blank)');
        } else if (form.value.value.length > 0) {
            if (!isNumber(form.value.value)) {
                b = false;
                window.alert('You must type in a number in the field fee');
            }
        } else if (form.percentage.value.length > 0) {
            if (!isNumber(form.percentage.value)) {
                b = false;
                window.alert('You must type in a number in the field percentage');
            } else if (form.percentage.value > 1) {
                b = false;
                window.alert('The percentage should be less than 1.');
            }
            if (form.min.value.length > 0 && form.max.value.length > 0) {
                if (!isNumber(form.min.value) || !isNumber(form.max.value)) {
                    b = false;
                    window.alert('You must type in a number in the min/max fields.');
                }
            }
        } else if (form.value.value.length === 0 && form.percentage.value.length === 0) {
            b = false;
            window.alert('You must type in a number in the field fee');
        }

        if (form.billingservice_date.value.length < 10) {
            b = false;
            window.alert('You need to select a date from the calendar.');
        }
        return b;
    }

    function isNumber(s) {
        for (var i = 0; i < s.length; i++) {
            var c = s.charAt(i);
            if (c === '.') continue;
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    function upCaseCtrl(ctrl) {
        ctrl.value = ctrl.value.toUpperCase();
    }

    // Flatpickr normalizes impossible typed dates on blur. Keep its calendar separate
    // from the posted field so a refusal displays exactly what the user entered.
    function attachDatePicker(fieldId, calendarId, buttonId) {
        var field = document.getElementById(fieldId);
        var button = document.getElementById(buttonId);
        var calendar = document.getElementById(calendarId);
        if (!field || !button || !calendar || typeof flatpickr !== 'function') {
            return;
        }
        var picker = flatpickr(calendar, {
            dateFormat: 'Y-m-d',
            disableMobile: true,
            clickOpens: false,
            positionElement: field,
            ignoredFocusElements: [field, button],
            onChange: function (dates, value) {
                field.value = value;
            }
        });
        function openPicker() {
            var raw = field.value;
            var day = new Date(raw + 'T00:00:00Z');
            var valid = !Number.isNaN(day.getTime()) && day.toISOString().slice(0, 10) === raw;
            picker.setDate(valid ? raw : null, false);
            picker.open();
        }
        field.addEventListener('click', openPicker);
        button.addEventListener('click', openPicker);
    }

    carlosPage.start('billing.serviceCode', function () {
        setfocus();
        attachDatePicker('billingservice_date', 'issued-date-picker', 'open-issued-date-picker');
        attachDatePicker('termination_date', 'termination-date-picker', 'open-termination-date-picker');
    });

    carlosPage.on('blur', {
        'billing.serviceCode.upperCase': function (input) {
            upCaseCtrl(input);
        }
    });

    carlosPage.on('click', {
        'billing.serviceCode.search': function (button, event) {
            if (!onSearch()) {
                event.preventDefault();
            }
        },
        'billing.serviceCode.save': function (button, event) {
            if (!onSave()) {
                event.preventDefault();
            }
        }
    });

    carlosPage.on('change', {
        'billing.serviceCode.showEntry': function () {
            var showEntry = document.getElementById('showEntry');
            if (showEntry) {
                showEntry.click();
            }
        },
        'billing.serviceCode.styleChange': function (select) {
            if (select.selectedIndex >= 0) {
                displayStyleText(select.options[select.selectedIndex].value);
            }
        }
    });
}());
