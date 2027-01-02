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
 * Client-side behavior for BC Labour and Birth Summary (2003 and 2008),
 * BC Health Passport (pages 1 and 2), BC-INR, and BC Client Chart Checklist forms.
 */
(function () {
    'use strict';

    const DT_CH = '/';
    const MIN_YEAR = 1900;
    const MAX_YEAR = 9900;

    function getForm(control) {
        return control.form || control.closest('form') || document.forms[0];
    }

    function parseJsonDataset(element, key, fallback) {
        const raw = element.dataset[key];
        if (!raw) {
            return fallback;
        }
        try {
            return JSON.parse(raw);
        } catch {
            return fallback;
        }
    }

    function resetForm(form) {
        form.target = '';
        form.action = 'form/SaveForm';
    }

    function isInteger(s) {
        for (let i = 0; i < s.length; i++) {
            const c = s.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    function stripCharsInBag(s, bag) {
        let result = '';
        for (let i = 0; i < s.length; i++) {
            const c = s.charAt(i);
            if (bag.indexOf(c) === -1) {
                result += c;
            }
        }
        return result;
    }

    function daysInFebruary(year) {
        return ((year % 4 === 0) && ((year % 100 !== 0) || (year % 400 === 0))) ? 29 : 28;
    }

    function daysInMonthArray() {
        const days = [];
        for (let i = 1; i <= 12; i++) {
            days[i] = 31;
            if (i === 4 || i === 6 || i === 9 || i === 11) {
                days[i] = 30;
            } else if (i === 2) {
                days[i] = 29;
            }
        }
        return days;
    }

    function isDate(dtStr) {
        const daysInMonth = daysInMonthArray();
        const pos1 = dtStr.indexOf(DT_CH);
        const pos2 = dtStr.indexOf(DT_CH, pos1 + 1);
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
        const month = Number.parseInt(strMonth, 10);
        const day = Number.parseInt(strDay, 10);
        const year = Number.parseInt(strYr, 10);
        if (month < 1 || month > 12) {
            return 'month';
        }
        if (day < 1 || day > 31 || (month === 2 && day > daysInFebruary(year)) || day > daysInMonth[month]) {
            return 'day';
        }
        if (strYear.length !== 4 || year === 0 || year < MIN_YEAR || year > MAX_YEAR) {
            return 'year';
        }
        if (dtStr.indexOf(DT_CH, pos2 + 1) !== -1 || !isInteger(stripCharsInBag(dtStr, DT_CH))) {
            return 'date';
        }
        return true;
    }

    function valDate(dateBox, invalidPrefix) {
        if (!dateBox) {
            return true;
        }
        try {
            const dateString = dateBox.value;
            if (dateString === '') {
                return true;
            }
            const dt = dateString.split('/');
            const orderString = dt[1] + '/' + dt[0] + '/' + dt[2];
            const pass = isDate(orderString);
            if (pass !== true) {
                window.alert('Invalid ' + pass + ' in field ' + dateBox.name);
                dateBox.focus();
                return false;
            }
        } catch {
            window.alert(invalidPrefix + dateBox.name);
            dateBox.focus();
            return false;
        }
        return true;
    }

    function valTime(timeBox, invalidPrefix) {
        if (!timeBox) {
            return true;
        }
        try {
            const timeString = timeBox.value;
            if (timeString === '') {
                return true;
            }
            const dt = timeString.split(':');
            const h = Number(dt[0]);
            const m = Number(dt[1]);
            const pass = dt.length === 2 && dt[0] !== '' && dt[1] !== ''
                && h >= 0 && h <= 23 && m >= 0 && m <= 59;
            if (!pass) {
                window.alert('Invalid data in field ' + timeBox.name);
                timeBox.focus();
                return false;
            }
        } catch {
            window.alert(invalidPrefix + timeBox.name);
            timeBox.focus();
            return false;
        }
        return true;
    }

    function fieldNamesForRange(prefix, start, end) {
        const names = [];
        for (let i = start; i <= end; i++) {
            names.push(prefix + i);
        }
        return names;
    }

    function bchpPage1DateNames() {
        return [
            'pg1_formDate',
            ...fieldNamesForRange('pg1_date', 1, 14),
            ...fieldNamesForRange('pg1_fluDate', 1, 7),
            ...fieldNamesForRange('pg1_pneumoVaccDate', 1, 7),
            ...fieldNamesForRange('pg1_tdDate', 1, 7),
            ...fieldNamesForRange('pg1_hepaDate', 1, 7),
            ...fieldNamesForRange('pg1_hepbDate', 1, 7),
            ...fieldNamesForRange('pg1_otherDate', 1, 7)
        ];
    }

    function bchpPage2DateNames() {
        const names = [
            ...fieldNamesForRange('pg2_date', 1, 14),
            ...fieldNamesForRange('pg2_fluDate', 1, 7)
        ];
        for (let group = 1; group <= 5; group++) {
            names.push(...fieldNamesForRange('pg2_other' + group + 'Date', 1, 7));
        }
        return names;
    }

    function checkAllDates(form) {
        const mode = form.dataset.dateMode || '';
        const invalidPrefix = form.dataset.msgInvalidDatePrefix || '';
        if (mode === 'inr') {
            for (const element of form.elements) {
                if (/^(date|repeat)/.test(element.name || '') && !valDate(element, invalidPrefix)) {
                    return false;
                }
            }
            return true;
        }
        if (mode === 'checklist') {
            for (const element of form.elements) {
                if (/^(date|pg1_formDate$)/.test(element.name || '') && !valDate(element, invalidPrefix)) {
                    return false;
                }
            }
            return true;
        }
        let names = [];
        if (mode === 'birthsummo') {
            names = ['pg1_formDate', 'birFHR', ...fieldNamesForRange('birTimeDate', 1, 5)];
        } else if (mode === 'birthsummo2008') {
            names = fieldNamesForRange('birTimeDate', 1, 5);
        } else if (mode === 'bchppg1') {
            names = bchpPage1DateNames();
        } else if (mode === 'bchppg2') {
            names = bchpPage2DateNames();
        }
        for (const name of names) {
            if (!valDate(form.elements[name], invalidPrefix)) {
                return false;
            }
        }
        return true;
    }

    function checkAllTimes(form) {
        const mode = form.dataset.dateMode || '';
        if (mode !== 'birthsummo' && mode !== 'birthsummo2008') {
            return true;
        }
        const invalidPrefix = form.dataset.msgInvalidDatePrefix || '';
        for (const name of fieldNamesForRange('birTimeHour', 1, 5)) {
            if (!valTime(form.elements[name], invalidPrefix)) {
                return false;
            }
        }
        return true;
    }

    function calculateDiffDateTime(sDate, sTime, eDate, eTime, objHour, objMin) {
        const sParts = sDate.split('/');
        const eParts = eDate.split('/');
        const sTimeParts = sTime.split(':');
        const eTimeParts = eTime.split(':');

        const sdd = Number.parseInt(sParts[0], 10);
        const smm = Number.parseInt(sParts[1], 10) - 1;
        const syyyy = Number.parseInt(sParts[2], 10);
        const edd = Number.parseInt(eParts[0], 10);
        const emm = Number.parseInt(eParts[1], 10) - 1;
        const eyyyy = Number.parseInt(eParts[2], 10);

        const sHour = Number.parseInt(sTimeParts[0], 10);
        const sMin = Number.parseInt(sTimeParts[1], 10);
        const eHour = Number.parseInt(eTimeParts[0], 10);
        const eMin = Number.parseInt(eTimeParts[1], 10);

        const sDateObj = new Date(syyyy, smm, sdd, sHour, sMin, 0);
        const eDateObj = new Date(eyyyy, emm, edd, eHour, eMin, 0);
        const oneHour = 1000 * 60 * 60;
        const diffMs = eDateObj.getTime() - sDateObj.getTime();
        const hours = Math.floor(diffMs / oneHour);
        const mins = Math.ceil((diffMs % oneHour) / (1000 * 60));

        if (objHour) {
            objHour.value = hours;
        }
        if (objMin) {
            objMin.value = mins;
        }
        return mins;
    }

    function setCommentVisible(control, visible) {
        const targetId = control.dataset.commentTarget;
        if (!targetId) {
            return;
        }
        const element = document.getElementById(targetId);
        if (element) {
            element.style.visibility = visible ? 'visible' : 'hidden';
        }
    }

    carlosPage.start('bcPerinatal.form', (form) => {
        if (form.dataset.focusOnLoad === 'true') {
            window.focus();
        }
        const calendars = parseJsonDataset(form, 'calendars', []);
        if (window.Calendar && typeof window.Calendar.setup === 'function') {
            for (const entry of calendars) {
                const input = document.getElementById(entry.inputField);
                const button = document.getElementById(entry.button);
                if (input && button) {
                    window.Calendar.setup({
                        inputField: entry.inputField,
                        ifFormat: entry.ifFormat,
                        showsTime: Boolean(entry.showsTime),
                        button: entry.button,
                        singleClick: true,
                        step: 1
                    });
                }
            }
        }
    });

    carlosPage.on('click', {
        'bcPerinatal.save': (control, event) => {
            const form = getForm(control);
            const submitField = form.elements.submit;
            const savedSubmitValue = submitField ? submitField.value : null;
            resetForm(form);
            if (submitField) {
                submitField.value = 'save';
            }
            let ret = checkAllDates(form) && checkAllTimes(form);
            if (ret) {
                ret = window.confirm(form.dataset.msgWannaSave || '');
            }
            if (!ret) {
                resetForm(form);
                if (submitField && savedSubmitValue !== null) {
                    submitField.value = savedSubmitValue;
                }
                event.preventDefault();
            }
        },
        'bcPerinatal.saveExit': (control, event) => {
            const form = getForm(control);
            const submitField = form.elements.submit;
            const savedSubmitValue = submitField ? submitField.value : null;
            resetForm(form);
            if (submitField) {
                submitField.value = 'exit';
            }
            let ret = checkAllDates(form) && checkAllTimes(form);
            if (ret) {
                form.action = 'form/SaveFormAndClose';
                ret = window.confirm(form.dataset.msgSaveExit || '');
            }
            if (!ret) {
                resetForm(form);
                if (submitField && savedSubmitValue !== null) {
                    submitField.value = savedSubmitValue;
                }
                event.preventDefault();
            }
        },
        'bcPerinatal.exit': (_control, event) => {
            event.preventDefault();
            if (typeof window.onExit === 'function') {
                window.onExit();
            }
        },
        'bcPerinatal.print': (_control, event) => {
            event.preventDefault();
            window.print();
        },
        'bcPerinatal.syncDemo': (control, event) => {
            event.preventDefault();
            const form = getForm(control);
            const sync = parseJsonDataset(form, 'sync', {});
            for (const [name, value] of Object.entries(sync)) {
                const field = form.elements[name];
                if (field) {
                    field.value = value;
                }
            }
        },
        'bcPerinatal.popupFixed': (control, event) => {
            event.preventDefault();
            const href = control.getAttribute('href');
            if (!href) {
                return;
            }
            const height = control.dataset.popupHeight || '600';
            const width = control.dataset.popupWidth || '300';
            const features = 'height=' + height + ',width=' + width
                + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=10,screenY=0,top=0,left=0';
            window.open(href, 'planner', features);
        },
        'bcPerinatal.popup': (control, event) => {
            event.preventDefault();
            const href = control.getAttribute('href');
            if (!href) {
                return;
            }
            const features = 'height=700,width=960'
                + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=no,screenX=50,screenY=50,top=20,left=20';
            const popup = window.open(href, 'inr2', features);
            if (popup && popup.opener == null) {
                popup.opener = window.self;
            }
        }
    });

    carlosPage.on('dblclick', {
        'bcPerinatal.calToday': (control) => {
            const calDate = new Date();
            const month = calDate.getMonth() + 1;
            const monthText = month > 9 ? String(month) : ('0' + month);
            const day = calDate.getDate();
            const dayText = day > 9 ? String(day) : ('0' + day);
            control.value = dayText + '/' + monthText + '/' + calDate.getFullYear();
        },
        'bcPerinatal.calc1': (control) => {
            const form = getForm(control);
            calculateDiffDateTime(
                form.elements.birTimeDate2.value,
                form.elements.birTimeHour2.value,
                form.elements.birTimeDate3.value,
                form.elements.birTimeHour3.value,
                form.elements.birDurHour1,
                form.elements.birDurMin1
            );
        },
        'bcPerinatal.calc2': (control) => {
            const form = getForm(control);
            calculateDiffDateTime(
                form.elements.birTimeDate3.value,
                form.elements.birTimeHour3.value,
                form.elements.birTimeDate4.value,
                form.elements.birTimeHour4.value,
                form.elements.birDurHour2,
                form.elements.birDurMin2
            );
        },
        'bcPerinatal.calc3': (control) => {
            const form = getForm(control);
            calculateDiffDateTime(
                form.elements.birTimeDate4.value,
                form.elements.birTimeHour4.value,
                form.elements.birTimeDate5.value,
                form.elements.birTimeHour5.value,
                form.elements.birDurHour3,
                form.elements.birDurMin3
            );
        },
        'bcPerinatal.calcRup': (control) => {
            const form = getForm(control);
            const objHour = form.elements.birDurRupHour;
            const objMin = form.elements.birDurRupMin;
            calculateDiffDateTime(
                form.elements.birTimeDate1.value,
                form.elements.birTimeHour1.value,
                form.elements.birTimeDate4.value,
                form.elements.birTimeHour4.value,
                objHour,
                objMin
            );
            objHour.value = objHour.value + ':' + objMin.value;
        },
        'bcPerinatal.calcLOS': (control) => {
            const form = getForm(control);
            const admis = form.elements.admisDateTime.value;
            const discharge = form.elements.dischargeDateTime.value;
            calculateDiffDateTime(
                admis.length > 10 ? admis.substring(0, 10) : '',
                admis.length > 10 ? admis.substring(11) : '',
                discharge.length > 10 ? discharge.substring(0, 10) : '',
                discharge.length > 10 ? discharge.substring(11) : '',
                form.elements.conLos,
                null
            );
        },
        'bcPerinatal.calcPPLOS': (control) => {
            const form = getForm(control);
            const discharge = form.elements.dischargeDateTime.value;
            calculateDiffDateTime(
                form.elements.birTimeDate5.value,
                form.elements.birTimeHour5.value,
                discharge.length > 10 ? discharge.substring(0, 10) : '',
                discharge.length > 10 ? discharge.substring(11) : '',
                form.elements.ppLos,
                null
            );
        }
    });

    carlosPage.on('mouseenter', {
        'bcPerinatal.showComment': (control) => setCommentVisible(control, true)
    });

    carlosPage.on('mouseleave', {
        'bcPerinatal.hideComment': (control) => setCommentVisible(control, false)
    });

    window.carlosBcPerinatalOther = Object.freeze({checkAllDates});
}());
