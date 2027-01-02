/*
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
(function () {
    'use strict';

    const DATE_SEPARATOR = '/';
    const MIN_YEAR = 1900;
    const MAX_YEAR = 9900;

    let activeForm = null;
    let defaultAction = '';
    let settings = {};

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
        return ((year % 4 === 0) && (!(year % 100 === 0) || (year % 400 === 0))) ? 29 : 28;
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

    function validateUsOrderDate(dtStr) {
        const pos1 = dtStr.indexOf(DATE_SEPARATOR);
        const pos2 = dtStr.indexOf(DATE_SEPARATOR, pos1 + 1);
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
        if (month < 1 || month > 12) {
            return 'month';
        }
        if (day < 1 || day > 31 || day > daysInMonth(month, year)) {
            return 'day';
        }
        if (strYear.length !== 4 || year === 0 || year < MIN_YEAR || year > MAX_YEAR) {
            return 'year';
        }
        if (dtStr.indexOf(DATE_SEPARATOR, pos2 + 1) !== -1 || !isInteger(stripCharsInBag(dtStr, DATE_SEPARATOR))) {
            return 'date';
        }
        return true;
    }

    function valDate(dateBox) {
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
            const pass = validateUsOrderDate(orderString);
            if (pass !== true) {
                window.alert('Invalid ' + pass + ' in field ' + dateBox.name);
                dateBox.focus();
                return false;
            }
        } catch (_ex) {
            window.alert((settings.msgInvalidDatePrefix || '') + dateBox.name);
            dateBox.focus();
            return false;
        }
        return true;
    }

    function checkAllDates() {
        return activeForm ? valDate(activeForm.dischargeDate) : true;
    }

    function onSave() {
        if (!activeForm) {
            return false;
        }
        activeForm.submit.value = 'save';
        activeForm.action = defaultAction;
        let ok = checkAllDates();
        if (ok) {
            ok = window.confirm(settings.msgWannaSave);
        }
        return ok;
    }

    function onSaveExit() {
        if (!activeForm) {
            return false;
        }
        activeForm.submit.value = 'exit';
        let ok = checkAllDates();
        if (ok) {
            activeForm.action = "form/SaveFormAndClose";
            ok = window.confirm(settings.msgSaveExit);
            if (!ok) {
                activeForm.submit.value = 'save';
                activeForm.action = defaultAction;
            }
        }
        return ok;
    }

    function onPrintPreview() {
        if (!activeForm) {
            return false;
        }
        activeForm.submit.value = 'save';
        let ok = checkAllDates();
        if (ok) {
            activeForm.action = defaultAction;
            ok = window.confirm(settings.msgSavePreview);
        }
        return ok;
    }

    carlosPage.start('discharge.form', function (form) {
        activeForm = form;
        defaultAction = form.action;
        settings = JSON.parse(form.dataset.settings || '{}');
    });

    carlosPage.on('click', {
        'discharge.save': function (_button, event) {
            if (!onSave()) {
                event.preventDefault();
            }
        },
        'discharge.save-exit': function (_button, event) {
            if (!onSaveExit()) {
                event.preventDefault();
            }
        },
        'discharge.print-preview': function (_button, event) {
            if (!onPrintPreview()) {
                event.preventDefault();
            }
        },
        'discharge.exit': function (_button, event) {
            event.preventDefault();
            if (typeof window.onExit === 'function') {
                window.onExit();
            }
        }
    });
}());
