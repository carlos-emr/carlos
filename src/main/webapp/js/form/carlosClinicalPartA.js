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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
/**
 * Shared client-side behaviour for Clinical Forms Part A:
 * formadfv2, formalpha, formCounseling, formimmunallergy, and formInvoice.
 */
(function () {
    'use strict';

    const DATE_SEP = '/';
    const MIN_YEAR = 1900;
    const MAX_YEAR = 9900;

    function isInteger(value) {
        for (let i = 0; i < value.length; i++) {
            const c = value.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    function stripCharsInBag(value, bag) {
        let out = '';
        for (let i = 0; i < value.length; i++) {
            const c = value.charAt(i);
            if (bag.indexOf(c) === -1) {
                out += c;
            }
        }
        return out;
    }

    function daysInFebruary(year) {
        return (year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0)) ? 29 : 28;
    }

    function daysInMonth(month, year) {
        if (month === 2) {
            return daysInFebruary(year);
        }
        if (month === 4 || month === 6 || month === 9 || month === 11) {
            return 30;
        }
        return 31;
    }

    function isDate(dtStr) {
        const pos1 = dtStr.indexOf(DATE_SEP);
        const pos2 = dtStr.indexOf(DATE_SEP, pos1 + 1);
        if (pos1 === -1 || pos2 === -1) {
            return 'format';
        }
        let strMonth = dtStr.substring(0, pos1);
        let strDay = dtStr.substring(pos1 + 1, pos2);
        const strYear = dtStr.substring(pos2 + 1);
        let strYr = strYear;
        if (strDay.charAt(0) === '0' && strDay.length > 1) {
            strDay = strDay.substring(1);
        }
        if (strMonth.charAt(0) === '0' && strMonth.length > 1) {
            strMonth = strMonth.substring(1);
        }
        for (let i = 1; i <= 3; i++) {
            if (strYr.charAt(0) === '0' && strYr.length > 1) {
                strYr = strYr.substring(1);
            }
        }
        const month = parseInt(strMonth, 10);
        const day = parseInt(strDay, 10);
        const year = parseInt(strYr, 10);
        if (Number.isNaN(month) || month < 1 || month > 12) {
            return 'month';
        }
        if (Number.isNaN(day) || day < 1 || day > 31 || day > daysInMonth(month, year)) {
            return 'day';
        }
        if (strYear.length !== 4 || Number.isNaN(year) || year === 0 || year < MIN_YEAR || year > MAX_YEAR) {
            return 'year';
        }
        if (dtStr.indexOf(DATE_SEP, pos2 + 1) !== -1 || !isInteger(stripCharsInBag(dtStr, DATE_SEP))) {
            return 'date';
        }
        return true;
    }

    function validateDateBox(dateBox, invalidDatePrefix) {
        if (!dateBox) {
            return true;
        }
        try {
            const dateString = dateBox.value;
            if (dateString === '') {
                return true;
            }
            const parts = dateString.split('/');
            const orderString = parts[1] + '/' + parts[2] + '/' + parts[0];
            const result = isDate(orderString);
            if (result !== true) {
                window.alert('Invalid ' + result + ' in field ' + dateBox.name);
                dateBox.focus();
                return false;
            }
        } catch (err) {
            window.alert((invalidDatePrefix || 'Catch Invalid Date in field ') + dateBox.name);
            dateBox.focus();
            return false;
        }
        return true;
    }

    function isNumber(field) {
        if (!field) {
            return true;
        }
        const value = field.value;
        for (let i = 0; i < value.length; i++) {
            const c = value.charAt(i);
            if (c === '.') {
                continue;
            }
            if (c < '0' || c > '9') {
                window.alert('Invalid ' + value + ' in field ' + field.name);
                field.focus();
                return false;
            }
        }
        return true;
    }

    function validateForm(form) {
        if (!form) {
            return true;
        }
        const dateFields = form.dataset.dateFields;
        if (dateFields) {
            const prefix = form.dataset.msgInvalidDatePrefix;
            const names = dateFields.split(',').map((name) => name.trim()).filter(Boolean);
            for (const name of names) {
                if (!validateDateBox(form.elements[name], prefix)) {
                    return false;
                }
            }
        }
        if (form.dataset.validateAgeFields === 'true') {
            for (const element of form.elements) {
                if (element.name && element.name.indexOf('age_') >= 0 && !isNumber(element)) {
                    return false;
                }
            }
        }
        return true;
    }

    function formOf(control) {
        return control.closest('form') || document.forms[0];
    }

    function resetTarget(form) {
        form.target = form.dataset.resetTarget === 'empty' ? '' : '_self';
    }

    function initCalendars(form) {
        if (!window.Calendar || !form.dataset.calendars) {
            return;
        }
        const entries = JSON.parse(form.dataset.calendars);
        for (const entry of entries) {
            if (document.getElementById(entry.inputField) && document.getElementById(entry.button)) {
                window.Calendar.setup({
                    inputField: entry.inputField,
                    ifFormat: entry.ifFormat || '%Y/%m/%d',
                    showsTime: false,
                    button: entry.button
                });
            }
        }
    }

    carlosPage.start('clinical-part-a', (form) => {
        if (form.dataset.resize) {
            const parts = form.dataset.resize.split('x');
            if (parts.length === 2) {
                window.resizeTo(Number(parts[0]), Number(parts[1]));
            }
        }
        if (form.dataset.focusWindow === 'true') {
            window.focus();
        }
        if (form.dataset.focusField && form.elements[form.dataset.focusField]) {
            form.elements[form.dataset.focusField].focus();
        }
        initCalendars(form);
    });

    carlosPage.on('click', {
        'clinical.save': (button, event) => {
            const form = formOf(button);
            if (!form) {
                return;
            }
            if (form.elements.submit) {
                form.elements.submit.value = 'save';
            }
            if (!validateForm(form)) {
                event.preventDefault();
                return;
            }
            resetTarget(form);
            form.action = "form/SaveForm";
            const msg = form.dataset.msgWannaSave;
            if (msg && !window.confirm(msg)) {
                event.preventDefault();
            }
        },
        'clinical.save-exit': (button, event) => {
            const form = formOf(button);
            if (!form) {
                return;
            }
            if (form.elements.submit) {
                form.elements.submit.value = 'exit';
            }
            if (!validateForm(form)) {
                event.preventDefault();
                return;
            }
            resetTarget(form);
            form.action = "form/SaveFormAndClose";
            const msg = form.dataset.msgSaveExit;
            if (msg && !window.confirm(msg)) {
                if (form.dataset.restoreOnCancel === 'true') {
                    if (form.elements.submit) {
                        form.elements.submit.value = 'save';
                    }
                    form.action = "form/SaveForm";
                }
                event.preventDefault();
            }
        },
        'clinical.exit': (button, event) => {
            event.preventDefault();
            const form = formOf(button);
            const msg = (form && form.dataset.msgNotSave)
                || 'Are you sure you wish to exit without saving your changes?';
            if (window.confirm(msg)) {
                window.close();
            }
        },
        'clinical.print': (button, event) => {
            event.preventDefault();
            window.print();
        },
        'clinical.check-radio': (control) => {
            const form = formOf(control);
            const group = control.dataset.group;
            if (!form || !group || !control.checked) {
                return;
            }
            for (const element of form.elements) {
                if (element.name && element.name.indexOf(group) === 0) {
                    element.checked = false;
                }
            }
            control.checked = true;
        }
    });

    carlosPage.on('change', {
        'clinical.check-number': (control) => {
            const form = formOf(control);
            if (!isNumber(control) && form && form.dataset.msgTypeNumber) {
                window.alert(form.dataset.msgTypeNumber);
            }
        }
    });

    window.carlosClinicalPartA = Object.freeze({validateForm});
}());
