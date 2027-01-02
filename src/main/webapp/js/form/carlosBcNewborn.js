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
 * Client-side behavior for the BC Newborn 2003 and BC Newborn 2008 form pages.
 */
(function () {
    'use strict';

    const DATE_SEPARATOR = '/';
    const MIN_YEAR = 1900;
    const MAX_YEAR = 9900;

    const DATE_FIELDS = {
        formbcnewbornpg1: ['pg1_eddByDate', 'pg1_formDate', 'pg1_delRomBirthDay', 'pg1_Date'],
        formbcnewbornpg2: [
            'ar2_9Date1', 'ar2_9Date2', 'ar2_9Date3', 'ar2_9Date4', 'ar2_9Date5', 'ar2_9Date6',
            'pg2_formDate',
            'ar2_10Date1', 'ar2_10Date2', 'ar2_10Date3',
            'ar2_10DateRes1', 'ar2_10DateRes2', 'ar2_10DateRes3',
            'pg2_11Date1', 'pg2_11Date2', 'pg2_11Date3', 'pg2_11Date4', 'pg2_11Date5',
            'pg2_11Date6', 'pg2_11Date7', 'pg2_11Date8', 'pg2_11Date9', 'pg2_11Date10',
            'pg2_11Date11', 'pg2_11Date12', 'pg2_11Date13',
            'ar2_12Date', 'ar2_13ExamDate'
        ],
        formbcnewbornpg3: [
            'ar2_9Date1', 'ar2_9Date2', 'ar2_9Date3', 'ar2_9Date4', 'ar2_9Date5', 'ar2_9Date6',
            'pg3_formDate',
            'ar2_10Date1', 'ar2_10Date2', 'ar2_10Date3',
            'ar2_10DateRes1', 'ar2_10DateRes2', 'ar2_10DateRes3',
            'pg3_11Date1', 'pg3_11Date2', 'pg3_11Date3', 'pg3_11Date4', 'pg3_11Date5',
            'pg3_11Date6', 'pg3_11Date7', 'pg3_11Date8', 'pg3_11Date9', 'pg3_11Date10',
            'pg3_11Date11', 'pg3_11Date12', 'pg3_11Date13',
            'ar2_12Date', 'ar2_13ExamDate'
        ],
        formBCNewBorn2008pg1: [],
        formBCNewBorn2008pg2: ['Section13Note1Date', 'Section13Note2Date', 'Section13Note3Date'],
        formBCNewBorn2008pg3: ['Section13Note1DatePg3', 'Section13Note2DatePg3', 'Section13Note3DatePg3']
    };

    const TIME_FIELDS = {
        formbcnewbornpg1: ['pg1_delRomBirthTime', 'pg1_routProEyeTime', 'pg1_routProVitTime', 'pg1_Time'],
        formbcnewbornpg2: ['ar2_9Test1Time'],
        formbcnewbornpg3: ['ar2_9Test1Time'],
        formBCNewBorn2008pg1: [],
        formBCNewBorn2008pg2: [],
        formBCNewBorn2008pg3: []
    };

    const VALIDATE_ON_SAVE_AND_PRINT = new Set(['formbcnewbornpg1', 'formbcnewbornpg2', 'formbcnewbornpg3']);
    const SYNC_FIELDS = ['c_surname', 'c_givenName', 'c_address', 'c_city', 'c_province', 'c_postal', 'c_phone'];

    let activeForm = null;
    let settings = {};
    let messages = {
        wannaSave: '',
        saveExit: '',
        invalidDatePrefix: ''
    };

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
        const days = [0];
        for (let i = 1; i <= 12; i++) {
            if (i === 4 || i === 6 || i === 9 || i === 11) {
                days.push(30);
            } else if (i === 2) {
                days.push(29);
            } else {
                days.push(31);
            }
        }
        return days;
    }

    function isDate(dtStr) {
        const daysInMonth = daysInMonthArray();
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
        if (day < 1 || day > 31 || (month === 2 && day > daysInFebruary(year)) || day > daysInMonth[month]) {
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
            const dt = dateString.split('/');
            const orderString = dt[1] + '/' + dt[0] + '/' + dt[2];
            const pass = isDate(orderString);
            if (pass !== true) {
                window.alert('Invalid ' + pass + ' in field ' + dateBox.name);
                dateBox.focus();
                return false;
            }
        } catch (ex) {
            window.alert(messages.invalidDatePrefix + dateBox.name);
            dateBox.focus();
            return false;
        }
        return true;
    }

    function valTime(timeBox) {
        if (!timeBox) {
            return true;
        }
        try {
            const timeString = timeBox.value;
            if (timeString === '') {
                return true;
            }
            const dt = timeString.split(':');
            const h = dt[0];
            const m = dt[1];
            const pass = dt.length >= 2 && h !== '' && m !== '' && h >= 0 && h <= 23 && m >= 0 && m <= 59;
            if (!pass) {
                window.alert('Invalid data in field ' + timeBox.name);
                timeBox.focus();
                return false;
            }
        } catch (ex) {
            window.alert(messages.invalidDatePrefix + timeBox.name);
            timeBox.focus();
            return false;
        }
        return true;
    }

    function checkAllDates(form) {
        const fields = DATE_FIELDS[settings.pageKey] || [];
        for (const name of fields) {
            if (!valDate(form.elements.namedItem(name))) {
                return false;
            }
        }
        return true;
    }

    function checkAllTimes(form) {
        const fields = TIME_FIELDS[settings.pageKey] || [];
        for (const name of fields) {
            if (!valTime(form.elements.namedItem(name))) {
                return false;
            }
        }
        return true;
    }

    function resetFormAction(form) {
        form.target = '';
        form.action = "form/SaveForm";
    }

    function setPrintAction(form, pageKey) {
        switch (pageKey) {
            case 'formbcnewbornpg1':
                form.action = "form/createpdf?__title=British+Columbia+Newborn+Record+Part+1&__cfgfile=bcnb1PrintCfgPg1&__template=bcnewborn1";
                return true;
            case 'formbcnewbornpg2':
                form.action = "form/createpdf?__title=British+Columbia+Newborn+Record+Part+2&__cfgfile=bcnb2PrintCfgPg1&__template=bcnewborn2";
                return true;
            case 'formbcnewbornpg3':
                form.action = "form/createpdf?__title=British+Columbia+Newborn+Record+Part+2&__cfgfile=bcnb2PrintCfgPg2&__template=bcnewborn2";
                return true;
            case 'formBCNewBorn2008pg1':
                form.action = "form/createpdf?__title=British+Columbia+Newborn+Record+2008+Part+2&__cfgfile=bcNB2008PrintCfgPg1&__template=bcNewBorn2008pg1";
                return true;
            case 'formBCNewBorn2008pg2':
                form.action = "form/createpdf?__title=British+Columbia+Newborn+Record+2008+Part+2&__cfgfile=bcNB2008PrintCfgPg2&__template=bcNewBorn2008pg2";
                return true;
            case 'formBCNewBorn2008pg3':
                form.action = "form/createpdf?__title=British+Columbia+Newborn+Record+2008+Part+2&__cfgfile=bcNB2008PrintCfgPg3&__template=bcNewBorn2008pg2";
                return true;
            default:
                return false;
        }
    }

    function initCalendars(form) {
        if (!window.Calendar || typeof window.Calendar.setup !== 'function') {
            return;
        }
        form.querySelectorAll('[data-calendar-field]').forEach((button) => {
            const inputField = button.dataset.calendarField;
            if (inputField && button.id) {
                window.Calendar.setup({
                    inputField: inputField,
                    ifFormat: '%d/%m/%Y',
                    showsTime: false,
                    button: button.id,
                    singleClick: true,
                    step: 1
                });
            }
        });
    }

    carlosPage.start('bcNewborn', (form) => {
        activeForm = form;
        settings = form.dataset.settings ? JSON.parse(form.dataset.settings) : {};
        messages = {
            wannaSave: form.dataset.msgWannaSave || '',
            saveExit: form.dataset.msgSaveExit || '',
            invalidDatePrefix: form.dataset.msgInvalidDatePrefix || ''
        };
        if (typeof window.setfocus === 'function') {
            window.setfocus();
        }
        initCalendars(form);
    });

    carlosPage.on('click', {
        'bcNewborn.save': (button, event) => {
            const form = button.form || activeForm;
            if (!form) {
                event.preventDefault();
                return;
            }
            const submitField = form.elements.namedItem('submit');
            if (submitField) {
                submitField.value = 'save';
            }
            form.action = "form/SaveForm";
            let ok = true;
            if (VALIDATE_ON_SAVE_AND_PRINT.has(settings.pageKey)) {
                ok = checkAllDates(form) && checkAllTimes(form);
            }
            if (ok) {
                resetFormAction(form);
                ok = window.confirm(messages.wannaSave);
            }
            if (!ok) {
                event.preventDefault();
            }
        },
        'bcNewborn.saveExit': (button, event) => {
            const form = button.form || activeForm;
            if (!form) {
                event.preventDefault();
                return;
            }
            const submitField = form.elements.namedItem('submit');
            if (submitField) {
                submitField.value = 'exit';
            }
            let ok = checkAllDates(form);
            if (ok) {
                ok = checkAllTimes(form);
            }
            if (ok) {
                resetFormAction(form);
                form.action = "form/SaveFormAndClose";
                ok = window.confirm(messages.saveExit);
            }
            if (!ok) {
                event.preventDefault();
            }
        },
        'bcNewborn.exit': (_button, event) => {
            event.preventDefault();
            if (typeof window.onExit === 'function') {
                window.onExit();
            }
        },
        'bcNewborn.print': (button, event) => {
            const form = button.form || activeForm;
            if (!form) {
                event.preventDefault();
                return;
            }
            const submitField = form.elements.namedItem('submit');
            if (submitField) {
                submitField.value = 'print';
            }
            let ok = true;
            if (VALIDATE_ON_SAVE_AND_PRINT.has(settings.pageKey)) {
                ok = checkAllDates(form);
            }
            if (ok && setPrintAction(form, settings.pageKey)) {
                form.target = '_blank';
            } else {
                event.preventDefault();
            }
        },
        'bcNewborn.syncDemo': (link, event) => {
            event.preventDefault();
            const form = link.closest('form') || activeForm;
            const syncData = settings.syncData || {};
            if (!form) {
                return;
            }
            SYNC_FIELDS.forEach((name) => {
                const field = form.elements.namedItem(name);
                if (field && Object.prototype.hasOwnProperty.call(syncData, name)) {
                    field.value = syncData[name];
                }
            });
        },
        'bcNewborn.openNamePopup': (link, event) => {
            event.preventDefault();
            const url = link.dataset.url;
            if (!url) {
                return;
            }
            const windowprop = 'height=600,width=300,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=10,screenY=0,top=0,left=0';
            window.open(url, 'planner', windowprop);
        }
    });

    carlosPage.on('dblclick', {
        'bcNewborn.showDef': (field) => {
            if (field && Object.prototype.hasOwnProperty.call(field.dataset, 'defaultValue')) {
                field.value = field.dataset.defaultValue;
            }
        }
    });
}());
