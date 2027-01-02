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
/**
 * Client behavior for the Mental Health Referral, Assessment, and Outcome forms.
 */
(function () {
    'use strict';

    let settings = {};
    let mainTarget = "";

    const MIN_YEAR = 1900;
    const MAX_YEAR = 3100;

    function formOf(control) {
        return control?.form || control?.closest('form') || document.forms[0];
    }

    function submitInput(form) {
        return form.elements.namedItem('submit');
    }

    function popupFixedPage(vheight, vwidth, varpage) {
        const windowprop = 'height=' + vheight + ',width=' + vwidth
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=10,screenY=0,top=0,left=0';
        window.open('' + varpage, 'planner', windowprop);
    }

    function numvalidate(form) {
        const fields = settings.catalogueFields || [];
        for (const name of fields) {
            const field = form.elements.namedItem(name);
            if (field && field.value !== '' && isNaN(field.value)) {
                field.focus();
                window.alert(settings.numericAlert);
                return false;
            }
        }
        return true;
    }

    function daysInFebruary(year) {
        return (year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0)) ? 29 : 28;
    }

    function daysInMonth(year, month) {
        if (month === 2) return daysInFebruary(year);
        if (month === 4 || month === 6 || month === 9 || month === 11) return 30;
        return 31;
    }

    function isInteger(value) {
        return /^\d+$/.test(value);
    }

    function isDate(dtStr) {
        const parts = dtStr.split('/');
        if (parts.length !== 3) return 'format';
        const [strMonth, strDay, strYear] = parts;
        if (!isInteger(strMonth) || !isInteger(strDay) || !isInteger(strYear)) return 'date';
        const month = parseInt(strMonth, 10);
        const day = parseInt(strDay, 10);
        const year = parseInt(strYear, 10);
        if (month < 1 || month > 12) return 'month';
        if (day < 1 || day > 31 || day > daysInMonth(year, month)) return 'day';
        if (strYear.length !== 4 || year === 0 || year < MIN_YEAR || year > MAX_YEAR) return 'year';
        return true;
    }

    function valOutcomeDate(dateBox) {
        if (!dateBox) return true;
        try {
            const dateString = dateBox.value;
            if (dateString === '') return true;
            const dt = dateString.split('/');
            const pass = isDate(dt[1] + '/' + dt[2] + '/' + dt[0]);
            if (pass !== true) {
                window.alert('Invalid ' + pass + ' in field Termination Date');
                dateBox.focus();
                return false;
            }
        } catch {
            window.alert((settings.invalidDatePrefix || '') + dateBox.name);
            dateBox.focus();
            return false;
        }
        return true;
    }

    function checkAllDates(form) {
        if (settings.pageType !== 'outcome') return true;
        return valOutcomeDate(form.elements.namedItem('o_formDate'));
    }

    function insertCatalogue(form, group, num) {
        if (!group) return;
        for (let slot = 1; slot <= 3; slot++) {
            const field = form.elements.namedItem(group + slot);
            if (!field) {
                if (settings.unsupportedCaseAlert) {
                    window.alert(settings.unsupportedCaseAlert);
                }
                return;
            }
            if (field.value === '') {
                field.value = num;
                return;
            }
        }
    }

    carlosPage.start('mental-health-form', (form) => {
        settings = JSON.parse(form.dataset.settings || '{}');
        mainTarget = form.target;
        if (settings.rosterWarning) {
            window.alert(settings.rosterWarning);
        }
    });

    carlosPage.on('submit', {
        'mentalHealth.validate': (form, event) => {
            if (!numvalidate(form)) {
                event.preventDefault();
            }
        }
    });

    carlosPage.on('click', {
        'mentalHealth.save': (button, event) => {
            const form = formOf(button);
            submitInput(form).value = 'save';
            form.action = "form/SaveForm";
            form.target = mainTarget;
            if (!checkAllDates(form) || !window.confirm(settings.saveConfirm)) {
                event.preventDefault();
            }
        },
        'mentalHealth.saveExit': (button, event) => {
            const form = formOf(button);
            submitInput(form).value = 'exit';
            form.action = "form/SaveFormAndClose";
            form.target = mainTarget;
            if (!checkAllDates(form) || !window.confirm(settings.saveExitConfirm)) {
                event.preventDefault();
            }
        },
        'mentalHealth.exit': (button, event) => {
            event.preventDefault();
            if (window.confirm(settings.exitConfirm)) {
                window.close();
            }
        },
        'mentalHealth.insert': (link, event) => {
            event.preventDefault();
            insertCatalogue(formOf(link), link.dataset.group, link.dataset.num);
        }
    });

    window.carlosMentalHealthForm = Object.freeze({numvalidate, popupFixedPage});
}());
