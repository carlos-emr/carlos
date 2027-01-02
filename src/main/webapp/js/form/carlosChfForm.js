/*
 * Copyright (c) 2007 Peter Hutten-Czapski based on OSCAR general requirements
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
 * Unobtrusive behaviour for the Congestive Heart Failure record (formchf.jsp).
 */
(function () {
    'use strict';

    const DATE_SEP = '/';
    const DATE_FIELDS = ['dateFlu', 'datePneumo', 'dateEcho', 'dateCXR', 'dateEKG', 'date1', 'date2', 'date3'];
    const SYMPTOM_PREFIXES = ['fatigue', 'dizzy', 'SOBOE', 'SOBresting', 'orthopnea', 'PND'];
    const NYHA_PREFIXES = ['', 'NYHAI', 'NYHAII', 'NYHAIII', 'NYHAIV'];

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
        const currentYear = new Date().getFullYear();
        const minYear = currentYear - 20;
        const maxYear = currentYear;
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
        if (strYear.length !== 4 || Number.isNaN(year) || year === 0 || year < minYear || year > maxYear) {
            return 'year';
        }
        if (dtStr.indexOf(DATE_SEP, pos2 + 1) !== -1 || !isInteger(stripCharsInBag(dtStr, DATE_SEP))) {
            return 'date';
        }
        return true;
    }

    function valDate(dateBox, invalidDatePrefix) {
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
            const pass = isDate(orderString);
            if (pass !== true) {
                window.alert('Invalid ' + pass + ' in field ' + dateBox.name + '\n Try YYYY/MM/DD');
                dateBox.focus();
                dateBox.blur();
                dateBox.select();
                return false;
            }
        } catch (err) {
            window.alert((invalidDatePrefix || 'Catch Invalid Date in field ') + dateBox.name + '\n Try YYYY/MM/DD');
            dateBox.focus();
            dateBox.blur();
            dateBox.select();
            return false;
        }
        return true;
    }

    function checkAllDates(form) {
        const prefix = form.dataset.msgInvalidDatePrefix;
        for (const name of DATE_FIELDS) {
            if (!valDate(form.elements[name], prefix)) {
                return false;
            }
        }
        return true;
    }

    function isNumber(field) {
        const value = field.value;
        for (let i = 0; i < value.length; i++) {
            const c = value.charAt(i);
            if (c === '.') {
                continue;
            }
            if (c < '0' || c > '9') {
                window.alert('Invalid ' + value + ' in field ' + field.name + '\nPlease only use numbers');
                field.focus();
                return false;
            }
        }
        return true;
    }

    function wtEnglish2Metric(source, target) {
        if (target && isNumber(source) && Number(source.value) > 5) {
            const weightM = Math.round(Number(source.value) * 10 * 0.4536) / 10;
            target.value = weightM;
        }
    }

    function checkIt(obj, pattern, message) {
        if (!obj || !pattern) {
            return true;
        }
        const testRegEx = new RegExp(pattern);
        if (!testRegEx.test(obj.value) && obj.value !== '') {
            window.alert(message || 'Invalid value');
            obj.focus();
            return false;
        }
        return true;
    }

    function setNYHA(form, num) {
        let maxSymptom = -1;
        for (let i = 0; i < SYMPTOM_PREFIXES.length; i++) {
            const box = form.elements[SYMPTOM_PREFIXES[i] + num];
            if (box && box.checked) {
                maxSymptom = i;
            }
        }
        for (let i = 1; i < NYHA_PREFIXES.length; i++) {
            const nyha = form.elements[NYHA_PREFIXES[i] + num];
            if (nyha) {
                nyha.checked = false;
            }
        }
        let targetIndex = 4;
        if (maxSymptom === -1) {
            targetIndex = 1;
        } else if (maxSymptom === 0 || maxSymptom === 1) {
            targetIndex = 2;
        } else if (maxSymptom === 2) {
            targetIndex = 3;
        }
        const selected = form.elements[NYHA_PREFIXES[targetIndex] + num];
        if (selected) {
            selected.checked = true;
        }
    }

    function setTarget(form, drugClass, num) {
        const select = form.elements[drugClass + 'sel' + num];
        if (!select || select.selectedIndex === 0) {
            return;
        }
        const option = select.options[select.selectedIndex];
        if (form.elements[drugClass + num]) {
            form.elements[drugClass + num].value = option.text;
        }
        const isTarget = option.value === 'Target';
        if (form.elements[drugClass + 'targetY' + num]) {
            form.elements[drugClass + 'targetY' + num].checked = isTarget;
        }
        if (form.elements[drugClass + 'targetN' + num]) {
            form.elements[drugClass + 'targetN' + num].checked = !isTarget;
        }
        select.value = '';
    }

    function normalizeChfSex(raw) {
        const value = String(raw == null ? '' : raw).trim().toUpperCase();
        if (value === 'M' || value === 'MALE') {
            return 'M';
        }
        if (value === 'F' || value === 'FEMALE') {
            return 'F';
        }
        return '';
    }

    function geteGFR(form, cr) {
        const year = new Date().getFullYear();
        const birthMatch = /^\s*(\d{4})/.exec(form.elements.birthDate ? String(form.elements.birthDate.value || '') : '');
        const age = birthMatch ? (year - Number(birthMatch[1])) : NaN;
        if (!Number.isFinite(age) || age < 18 || age > 85) {
            return '';
        }
        const crText = String(cr == null ? '' : cr).trim();
        const crNum = Number(crText);
        if (crText === '' || !Number.isFinite(crNum) || crNum <= 0) {
            return '';
        }
        // Do not assign to the hidden sex control unless the clinician explicitly confirms a discrepancy.
        const recordSex = normalizeChfSex(form.elements.sex ? form.elements.sex.value : '');
        const chartSex = normalizeChfSex(form.getAttribute('data-chart-sex'));
        let sex = recordSex;
        if (chartSex && chartSex !== recordSex) {
            const promptMessage = recordSex
                ? 'The sex recorded on this CHF form (' + recordSex + ') does not match the patient\'s chart sex (' + chartSex
                    + '). Older CHF forms could overwrite sex to F.\n\nClick OK to update this form\'s sex to '
                    + chartSex + ' and calculate eGFR using ' + chartSex + ', or Cancel to withhold automatic eGFR calculation.'
                : 'This CHF form does not have a valid sex recorded, while the patient\'s chart sex is ' + chartSex
                    + '.\n\nClick OK to set this form\'s sex to ' + chartSex + ' and calculate eGFR using '
                    + chartSex + ', or Cancel to withhold automatic eGFR calculation.';
            if (typeof window.confirm === 'function' && window.confirm(promptMessage)) {
                if (form.elements.sex) {
                    form.elements.sex.value = chartSex;
                }
                sex = chartSex;
            } else {
                return '';
            }
        }
        if (sex !== 'M' && sex !== 'F') {
            return '';
        }
        const femaleSex = sex === 'F';
        return Math.round(Math.min((186.0
            * Math.pow((crNum / 88.4), -1.154)
            * Math.pow(age, -0.203)
            * (femaleSex ? 0.742 : 1.0)), 90));
    }

    function formOf(control) {
        return control.closest('form') || document.forms[0];
    }

    function initCalendars() {
        if (!window.Calendar) {
            return;
        }
        const dflu = new Date();
        if (dflu.getMonth() < 10) {
            dflu.setMonth(10);
            dflu.setFullYear(dflu.getFullYear() - 1);
        }
        for (const id of DATE_FIELDS) {
            if (!document.getElementById(id) || !document.getElementById(id + '_cal')) {
                continue;
            }
            const options = {
                inputField: id,
                ifFormat: '%Y/%m/%d',
                showsTime: false,
                button: id + '_cal',
                singleClick: true,
                step: 1
            };
            if (id === 'dateFlu' || id === 'datePneumo') {
                options.date = dflu;
            }
            window.Calendar.setup(options);
        }
    }

    carlosPage.start('chf-form', () => {
        window.focus();
        initCalendars();
    });

    carlosPage.on('click', {
        'chf.save': (button, event) => {
            const form = formOf(button);
            if (!form) {
                return;
            }
            form.action = "form/SaveForm";
            form.target = '_self';
            if (form.elements.submit) {
                form.elements.submit.value = 'save';
            }
            if (!checkAllDates(form)) {
                event.preventDefault();
            }
        },
        'chf.save-exit': (button, event) => {
            const form = formOf(button);
            if (!form) {
                return;
            }
            form.action = "form/SaveFormAndClose";
            form.target = '_self';
            if (form.elements.submit) {
                form.elements.submit.value = 'exit';
            }
            if (!checkAllDates(form)) {
                event.preventDefault();
                return;
            }
            const msg = form.dataset.msgSaveExit;
            if (msg && !window.confirm(msg)) {
                event.preventDefault();
            }
        },
        'chf.exit': (button, event) => {
            event.preventDefault();
            const form = formOf(button);
            const msg = (form && form.dataset.msgNotSave)
                || 'Are you sure you wish to exit without saving your changes?';
            if (window.confirm(msg)) {
                window.close();
            }
        },
        'chf.print': (button, event) => {
            event.preventDefault();
            window.print();
        },
        'chf.set-nyha': (control) => {
            const form = formOf(control);
            if (form && control.dataset.visit) {
                setNYHA(form, control.dataset.visit);
            }
        },
        'chf.exclusive-group': (control) => {
            const form = formOf(control);
            const clearList = control.dataset.clear;
            if (!form || !clearList) {
                return;
            }
            for (const name of clearList.split(',')) {
                const target = form.elements[name.trim()];
                if (target) {
                    target.checked = false;
                }
            }
        },
        'chf.toggle-pair': (control) => {
            const form = formOf(control);
            const peerName = control.dataset.peer;
            if (form && peerName && form.elements[peerName]) {
                form.elements[peerName].checked = !control.checked;
            }
        }
    });

    carlosPage.on('change', {
        'chf.check-pattern': (control) => {
            checkIt(control, control.dataset.pattern, control.dataset.message);
        },
        'chf.weight-convert': (control) => {
            const form = formOf(control);
            if (form && control.dataset.target) {
                wtEnglish2Metric(control, form.elements[control.dataset.target]);
            }
        },
        'chf.creatinine-change': (control) => {
            const form = formOf(control);
            if (!form || !control.dataset.target) {
                return;
            }
            if (checkIt(control, control.dataset.pattern, control.dataset.message)) {
                const target = form.elements[control.dataset.target];
                if (target) {
                    target.value = geteGFR(form, control.value);
                }
            }
        },
        'chf.set-target': (control) => {
            const form = formOf(control);
            if (form && control.dataset.drugClass && control.dataset.visit) {
                setTarget(form, control.dataset.drugClass, control.dataset.visit);
            }
        }
    });
}());
