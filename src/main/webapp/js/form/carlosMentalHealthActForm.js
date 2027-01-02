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
/**
 * Client behavior for Ontario Mental Health Act statutory forms (Form 1, Form 14, and Form 42).
 */
(function () {
    'use strict';

    let settings = {};

    const MIN_YEAR = 1900;
    const MAX_YEAR = 3100;

    function formOf(control) {
        return control?.form || control?.closest('form') || document.forms[0];
    }

    function submitInput(form) {
        return form.elements.namedItem('submit');
    }

    function daysInFebruary(year) {
        return (year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0)) ? 29 : 28;
    }

    function daysInMonth(year, month) {
        if (month === 2) return daysInFebruary(year);
        if (month === 4 || month === 6 || month === 9 || month === 11) return 30;
        return 31;
    }

    function isValidCalendarDate(yearPart, monthPart, dayPart) {
        if (!/^\d+$/.test(yearPart) || !/^\d+$/.test(monthPart) || !/^\d+$/.test(dayPart)) {
            return false;
        }
        const month = parseInt(monthPart, 10);
        const day = parseInt(dayPart, 10);
        const year = parseInt(yearPart, 10);
        if (month < 1 || month > 12) return false;
        if (day < 1 || day > 31 || day > daysInMonth(year, month)) return false;
        if (yearPart.length !== 4 || year === 0 || year < MIN_YEAR || year > MAX_YEAR) return false;
        return true;
    }

    function valDate(dateBox) {
        if (!dateBox) {
            window.alert(settings.invalidDateMessage);
            return false;
        }
        const dateString = dateBox.value;
        if (dateString === '') {
            return true;
        }
        let dt = dateString.split('/');
        if (dt.length !== 3) {
            dt = dateString.split('-');
        }
        let pass = dt.length === 3 && dt.every((part) => /^\d+$/.test(part));
        if (pass) {
            const ymd = settings.dateOrder === 'dmyOrYmd' && dt[0].length !== 4
                ? [dt[2], dt[1], dt[0]]
                : dt;
            pass = isValidCalendarDate(ymd[0], ymd[1], ymd[2]);
        }
        if (!pass) {
            window.alert(settings.invalidDateMessage);
            dateBox.focus();
            return false;
        }
        return true;
    }

    function checkAllDates(form) {
        const fields = settings.dateFields || [];
        for (const name of fields) {
            if (!valDate(form.elements.namedItem(name))) {
                return false;
            }
        }
        return true;
    }

    carlosPage.start('mental-health-act-form', (form) => {
        settings = JSON.parse(form.dataset.settings || '{}');
    });

    carlosPage.on('click', {
        'mentalHealthAct.save': (button, event) => {
            const form = formOf(button);
            form.action = "form/SaveForm";
            form.target = '_self';
            submitInput(form).value = 'save';
            if (!checkAllDates(form)) {
                event.preventDefault();
            }
        },
        'mentalHealthAct.saveExit': (button, event) => {
            const form = formOf(button);
            form.action = "form/SaveFormAndClose";
            form.target = '_self';
            submitInput(form).value = 'exit';
            if (!checkAllDates(form) || !window.confirm(settings.saveExitConfirm)) {
                event.preventDefault();
            }
        },
        'mentalHealthAct.exit': (button, event) => {
            event.preventDefault();
            if (window.confirm(settings.exitConfirm)) {
                window.close();
            }
        },
        'mentalHealthAct.printPdf': (button, event) => {
            const form = formOf(button);
            switch (settings.formNumber) {
                case '1':
                    form.action = "form/SaveFormAndPrint?__title=MentalHealthForm1&__cfgfile=mentalHealthForm1Print&__cfgfile=mentalHealthForm1Print_2&__cfgfile=mentalHealthForm1Print_3&__template=mentalHealthForm1";
                    break;
                case '14':
                    form.action = "form/SaveFormAndPrint?__title=MentalHealthForm14 &__cfgfile=mentalHealthForm14Print&__template=mentalHealthForm14";
                    break;
                case '42':
                    form.action = "form/SaveFormAndPrint?__title=MentalHealthForm42&__cfgfile=mentalHealthForm42Print&__cfgfile=mentalHealthForm42Print_2&__template=mentalHealthForm42";
                    break;
                default:
                    event.preventDefault();
                    return;
            }
            submitInput(form).value = 'printall';
            form.target = '_self';
        }
    });
}());
