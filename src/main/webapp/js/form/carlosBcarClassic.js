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
 * Client-side behavior for the classic BC Antenatal Record (2003) pages (formbcarpg1, formbcarpg2, formbcarpg3).
 */
(function () {
    'use strict';

    const DT_CH = '/';
    const MIN_YEAR = 1900;
    const MAX_YEAR = 9900;

    const PG1_DATES = [
        'pg1_eddByDate', 'pg1_eddByUs', 'pg1_dateOfBirth', 'pg1_formDate',
        'pg1_signDate', 'pg1_lmp', 'pg1_quitDate', 'pg1_examination'
    ];
    const PG2_DATES = [
        'c_EDD', 'pg2_formDate', 'ar2_labRATDate1', 'ar2_labRATDate2', 'ar2_labRATDate3',
        'ar2_labRhIgG', 'ar2_labRhIgG2', 'ar2_labDiabDate', 'ar2_lmpDate', 'ar2_1USoundDate',
        'pg2_date1', 'pg2_date2', 'pg2_date3', 'pg2_date4', 'pg2_date5', 'pg2_date6',
        'pg2_date7', 'pg2_date8', 'pg2_date9', 'pg2_date10', 'pg2_date11', 'pg2_date12',
        'pg2_date13', 'pg2_date14', 'pg2_date15', 'pg2_date16', 'pg2_date17'
    ];
    const PG3_DATES = [
        'c_EDD', 'pg3_formDate', 'ar2_labRATDate1', 'ar2_labRATDate2', 'ar2_labRATDate3',
        'ar2_labRhIgG', 'ar2_labRhIgG2', 'ar2_labDiabDate', 'ar2_lmpDate', 'ar2_1USoundDate',
        'pg3_date1', 'pg3_date2', 'pg3_date3', 'pg3_date4', 'pg3_date5', 'pg3_date6',
        'pg3_date7', 'pg3_date8', 'pg3_date9', 'pg3_date10', 'pg3_date11', 'pg3_date12',
        'pg3_date13', 'pg3_date14', 'pg3_date15', 'pg3_date16', 'pg3_date17'
    ];
    const PG1_CALENDARS = [
        {inputField: 'pg1_lmp', ifFormat: '%d/%m/%Y', button: 'pg1_lmp_cal'},
        {inputField: 'pg1_stopDate', ifFormat: '%d/%m/%Y', button: 'pg1_stopDate_cal'},
        {inputField: 'pg1_eddByUs', ifFormat: '%d/%m/%Y', button: 'pg1_eddByUs_cal'},
        {inputField: 'pg1_examination', ifFormat: '%d/%m/%Y', button: 'pg1_examination_cal'},
        {inputField: 'pg1_obHistDate1', ifFormat: '%b %Y', button: 'pg1_obHistDate1_cal'},
        {inputField: 'pg1_obHistDate2', ifFormat: '%b %Y', button: 'pg1_obHistDate2_cal'},
        {inputField: 'pg1_obHistDate3', ifFormat: '%b %Y', button: 'pg1_obHistDate3_cal'},
        {inputField: 'pg1_obHistDate4', ifFormat: '%b %Y', button: 'pg1_obHistDate4_cal'},
        {inputField: 'pg1_obHistDate5', ifFormat: '%b %Y', button: 'pg1_obHistDate5_cal'}
    ];
    const PG2_PG3_CALENDARS = [
        {inputField: 'ar2_labDiabDate', ifFormat: '%d/%m/%Y', button: 'ar2_labDiabDate_cal'},
        {inputField: 'c_EDD', ifFormat: '%d/%m/%Y', button: 'c_EDD_cal'},
        {inputField: 'ar2_labRATDate1', ifFormat: '%d/%m/%Y', button: 'ar2_labRATDate1_cal'},
        {inputField: 'ar2_labRATDate2', ifFormat: '%d/%m/%Y', button: 'ar2_labRATDate2_cal'},
        {inputField: 'ar2_labRATDate3', ifFormat: '%d/%m/%Y', button: 'ar2_labRATDate3_cal'},
        {inputField: 'ar2_labRhIgG', ifFormat: '%d/%m/%Y', button: 'ar2_labRhIgG_cal'},
        {inputField: 'ar2_labRhIgG2', ifFormat: '%d/%m/%Y', button: 'ar2_labRhIgG2_cal'},
        {inputField: 'ar2_1USoundDate', ifFormat: '%d/%m/%Y', button: 'ar2_1USoundDate_cal'}
    ];

    let activeForm = null;
    let savedAction = '';
    let pageKey = 'pg1';
    let fieldObj = null;
    let syncData = {};
    let messages = {
        wannaSave: 'Are you sure you want to save this form?',
        saveExit: 'Are you sure you wish to save and close this window?',
        notSave: 'Are you sure you wish to exit without saving your changes?',
        invalidDatePrefix: 'Catch Invalid Date in field '
    };

    function fieldOf(name) {
        return activeForm?.elements?.namedItem(name) || null;
    }

    function showHideBox(layerName, visible) {
        const obj = document.getElementById(layerName);
        if (obj) {
            obj.style.visibility = visible ? 'visible' : 'hidden';
        }
    }

    function showPositionedBox(layerName, field, prefix, origX, origY, deltaY) {
        fieldObj = field;
        const suffix = field.name ? field.name.substring(prefix.length) : '';
        const idx = Number.parseInt(suffix, 10) || 0;
        const obj = document.getElementById(layerName);
        if (obj) {
            obj.style.top = (origY + deltaY * idx) + 'px';
            obj.style.left = origX + 'px';
            obj.style.visibility = 'visible';
        }
    }

    function insertBox(value, fieldId, layerName) {
        const target = fieldId ? document.getElementById(fieldId) : fieldObj;
        if (target) {
            target.value = value;
        }
        showHideBox(layerName, false);
    }

    function syncDemo() {
        for (const [name, value] of Object.entries(syncData)) {
            const target = fieldOf(name);
            if (target) {
                target.value = value;
            }
        }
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

    function daysInMonthOf(month, year) {
        if (month === 2) {
            return daysInFebruary(year);
        }
        if (month === 4 || month === 6 || month === 9 || month === 11) {
            return 30;
        }
        return 31;
    }

    function checkDate(dtStr) {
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
        if (day < 1 || day > 31 || day > daysInMonthOf(month, year)) {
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
            const pass = checkDate(orderString);
            if (pass !== true) {
                window.alert('Invalid ' + pass + ' in field ' + dateBox.name);
                dateBox.focus();
                return false;
            }
        } catch {
            window.alert(messages.invalidDatePrefix + dateBox.name);
            dateBox.focus();
            return false;
        }
        return true;
    }

    function checkAllDates() {
        const names = pageKey === 'pg1' ? PG1_DATES : (pageKey === 'pg2' ? PG2_DATES : PG3_DATES);
        for (const name of names) {
            if (!valDate(fieldOf(name))) {
                return false;
            }
        }
        return true;
    }

    function isNumber(field) {
        if (!field) {
            return true;
        }
        const s = field.value;
        for (let i = 0; i < s.length; i++) {
            const c = s.charAt(i);
            if (c === '.') {
                continue;
            }
            if (c < '0' || c > '9') {
                window.alert('Invalid ' + s + ' in field ' + field.name);
                field.focus();
                return false;
            }
        }
        return true;
    }

    function checkAllNumber() {
        if (pageKey === 'pg1') {
            return true;
        }
        const prefix = pageKey === 'pg2' ? 'pg2_ht' : 'pg3_ht';
        for (let i = 1; i <= 17; i++) {
            if (!isNumber(fieldOf(prefix + i))) {
                return false;
            }
        }
        return true;
    }

    function resetTarget() {
        if (activeForm) {
            activeForm.target = '';
            activeForm.action = savedAction;
        }
    }

    function wtEnglish2Metric(obj) {
        if (isNumber(obj)) {
            const weight = obj.value;
            const weightM = Math.round(weight * 10 * 0.4536) / 10;
            if (window.confirm('Are you sure you want to change ' + weight + ' pounds to ' + weightM + 'kg?')) {
                obj.value = weightM;
            }
        }
    }

    function htEnglish2Metric() {
        const field = fieldOf('c_ppHt');
        if (!field) {
            return;
        }
        const height = field.value;
        if (height.length > 1 && height.indexOf("'") > 0) {
            const feet = height.substring(0, height.indexOf("'"));
            let inch = height.substring(height.indexOf("'"));
            if (inch.length === 1) {
                inch = 0;
            } else {
                inch = inch.charAt(inch.length - 1) === '"' ? inch.substring(0, inch.length - 1) : inch;
                inch = inch.substring(1);
            }
            const metric = Math.round((feet * 30.48 + inch * 2.54) * 10) / 10;
            if (window.confirm('Are you sure you want to change ' + feet + ' feet ' + inch + ' inch(es) to ' + metric + 'cm?')) {
                field.value = metric;
            }
        }
    }

    function calcBMIMetric() {
        const wtField = fieldOf('c_ppWt');
        const htField = fieldOf('c_ppHt');
        const bmiField = fieldOf('c_ppBMI');
        if (!wtField || !htField || !bmiField) {
            return;
        }
        if (isNumber(wtField) && isNumber(htField)) {
            const weight = wtField.value;
            const height = htField.value / 100;
            if (weight !== '' && weight !== '0' && height !== 0) {
                bmiField.value = Math.round(weight * 10 / height / height) / 10;
            }
        }
    }

    function calByLMP() {
        const lmpField = fieldOf('pg1_lmp');
        const eddField = fieldOf('pg1_eddByDate');
        if (!lmpField || !eddField) {
            return;
        }
        if (lmpField.value !== '' && valDate(lmpField)) {
            const parts = lmpField.value.split('/');
            const dd = Number.parseInt(parts[0], 10);
            const mm = Number.parseInt(parts[1], 10) - 1;
            const yyyy = Number.parseInt(parts[2], 10);
            const calDate = new Date();
            calDate.setFullYear(yyyy, mm, dd);
            calDate.setHours(8, 0, 0, 0);
            const odate = new Date(calDate.getTime() + (280 * 86400000));
            eddField.value = odate.getDate() + '/' + (odate.getMonth() + 1) + '/' + odate.getFullYear();
        }
    }

    function calToday(field) {
        const calDate = new Date();
        const month = calDate.getMonth() + 1;
        const monthText = month > 9 ? String(month) : ('0' + month);
        const dateText = calDate.getDate() > 9 ? String(calDate.getDate()) : ('0' + calDate.getDate());
        field.value = dateText + '/' + monthText + '/' + calDate.getFullYear();
    }

    function getDateFieldValue(name) {
        const idx = name.substring(name.indexOf('t') + 1);
        const prefix = pageKey === 'pg2' && Number.parseInt(idx, 10) <= 17 ? 'pg2_date' : 'pg3_date';
        const target = fieldOf(prefix + idx);
        return target ? target.value : '';
    }

    function calcWeek(source) {
        const eddStart = activeForm?.dataset?.eddStart || '';
        if (!eddStart) {
            return;
        }
        const [sy, sm, sd] = eddStart.split('-').map((part) => Number.parseInt(part, 10));
        const start = new Date(sy, sm - 1, sd);
        const strDate = getDateFieldValue(source.name);
        if (strDate.length < 10) {
            return;
        }
        const parts = strDate.split('/');
        const dd = Number.parseInt(parts[0], 10);
        const mm = Number.parseInt(parts[1], 10) - 1;
        const yyyy = Number.parseInt(parts[2], 10);
        const checkDate = new Date(yyyy, mm, dd);
        let delta = 0;
        if (checkDate.getUTCHours() !== start.getUTCHours()) {
            delta = checkDate.getUTCHours() > start.getUTCHours() ? -3600000 : 3600000;
        }
        const day = (checkDate.getTime() - start.getTime() + delta) / 86400000;
        const week = Math.floor(day / 7);
        const weekday = day % 7;
        source.value = week + 'w+' + weekday;
    }

    function setupCalendars() {
        if (typeof window.Calendar === 'undefined') {
            return;
        }
        const configs = pageKey === 'pg1' ? PG1_CALENDARS : PG2_PG3_CALENDARS;
        for (const cfg of configs) {
            if (document.getElementById(cfg.inputField) && document.getElementById(cfg.button)) {
                window.Calendar.setup({
                    inputField: cfg.inputField,
                    ifFormat: cfg.ifFormat,
                    showsTime: false,
                    button: cfg.button,
                    singleClick: true,
                    step: 1
                });
            }
        }
    }

    carlosPage.start('bcar-classic', (form) => {
        activeForm = form;
        savedAction = form.action;
        pageKey = form.dataset.page || 'pg1';
        syncData = form.dataset.sync ? JSON.parse(form.dataset.sync) : {};
        messages = {
            wannaSave: form.dataset.msgWannaSave || messages.wannaSave,
            saveExit: form.dataset.msgSaveExit || messages.saveExit,
            notSave: form.dataset.msgNotSave || messages.notSave,
            invalidDatePrefix: form.dataset.msgInvalidDatePrefix || messages.invalidDatePrefix
        };
        setupCalendars();
    });

    carlosPage.on('click', {
        'bcar.save': (button, event) => {
            if (!activeForm) {
                return;
            }
            const submitField = fieldOf('submit');
            if (submitField) {
                submitField.value = 'save';
            }
            resetTarget();
            const ok = checkAllDates() && checkAllNumber() && window.confirm(messages.wannaSave);
            if (!ok) {
                event.preventDefault();
            }
        },
        'bcar.save-exit': (button, event) => {
            if (!activeForm) {
                return;
            }
            const submitField = fieldOf('submit');
            if (submitField) {
                submitField.value = 'exit';
            }
            let ok = checkAllDates() && checkAllNumber();
            if (ok) {
                resetTarget();
                activeForm.action = "form/SaveFormAndClose";
                ok = window.confirm(messages.saveExit);
            }
            if (!ok) {
                event.preventDefault();
            }
        },
        'bcar.exit': (button, event) => {
            event.preventDefault();
            if (window.confirm(messages.notSave)) {
                window.close();
            }
        },
        'bcar.print': (button, event) => {
            if (!activeForm) {
                return;
            }
            const submitField = fieldOf('submit');
            if (submitField) {
                submitField.value = 'print';
            }
            const ok = checkAllDates();
            if (ok) {
                if (pageKey === 'pg1') {
                    activeForm.action = "form/createpdf?__title=British+Columbia+Antenatal+Record+Part+1&__cfgfile=bcar1PrintCfgPg1&__template=bcar1";
                } else if (pageKey === 'pg2') {
                    activeForm.action = "form/createpdf?__title=British+Columbia+Antenatal+Record+Part+2&__cfgfile=bcar2PrintCfgPg1&__cfgfile=bcar1PrintCfgPg2&__cfgGraphicFile=bcar2PrintGraphCfgPg1&__template=bcar2";
                } else {
                    activeForm.action = "form/createpdf?__title=British+Columbia+Antenatal+Record+Part+2&__cfgfile=bcar2PrintCfgPg2&__cfgfile=bcar1PrintCfgPg2&__cfgGraphicFile=bcar2PrintGraphCfgPg2&__template=bcar2";
                }
                activeForm.target = '_blank';
            } else {
                event.preventDefault();
            }
        },
        'bcar.print-risk': (button, event) => {
            if (!activeForm) {
                return;
            }
            const submitField = fieldOf('submit');
            if (submitField) {
                submitField.value = 'print';
            }
            const ok = checkAllDates();
            if (ok) {
                activeForm.action = "form/createpdf?__title=British+Columbia+Antenatal+Record+Part+2&__cfgfile=bcar1PrintCfgPg2&__template=bcar22";
                activeForm.target = '_blank';
            } else {
                event.preventDefault();
            }
        },
        'bcar.sync': (link, event) => {
            event.preventDefault();
            syncDemo();
        },
        'bcar.show-box': (control, event) => {
            event.preventDefault();
            showHideBox(control.dataset.box, control.dataset.state === '1');
        },
        'bcar.show-bmi-box': (control, event) => {
            event.preventDefault();
            showPositionedBox(control.dataset.box, control, '', 30, 401, 26);
        },
        'bcar.insert-box': (control, event) => {
            event.preventDefault();
            insertBox(control.dataset.value || '', control.dataset.field || '', control.dataset.box);
        },
        'bcar.popup-fixed': (control, event) => {
            event.preventDefault();
            const width = control.dataset.popupWidth || '600';
            const height = control.dataset.popupHeight || '300';
            const features = 'height=' + height + ',width=' + width
                + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=10,screenY=0,top=0,left=0';
            const popup = window.open(control.dataset.popupUrl, 'planner', features);
            if (popup) {
                popup.focus();
            }
        },
        'bcar.popup-page': (control, event) => {
            event.preventDefault();
            const name = pageKey === 'pg1' ? 'ar2' : 'ar1';
            const features = 'height=700,width=960'
                + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=no,screenX=50,screenY=50,top=20,left=20';
            const popup = window.open(control.dataset.popupUrl, name, features);
            if (popup && popup.opener == null) {
                popup.opener = window;
            }
        }
    });

    carlosPage.on('dblclick', {
        'bcar.def': (control) => {
            control.value = control.dataset.defValue || '';
        },
        'bcar.show-box': (control) => {
            showHideBox(control.dataset.box, control.dataset.state !== '0');
        },
        'bcar.show-deli-box': (control) => {
            fieldObj = control;
            showHideBox(control.dataset.box, true);
        },
        'bcar.show-pg-box': (control) => {
            const origX = Number.parseInt(control.dataset.origX, 10) || 0;
            const origY = Number.parseInt(control.dataset.origY, 10) || 0;
            const deltaY = Number.parseInt(control.dataset.deltaY, 10) || 26;
            showPositionedBox(control.dataset.box, control, control.dataset.prefix || '', origX, origY, deltaY);
        },
        'bcar.cal-by-lmp': () => {
            calByLMP();
        },
        'bcar.cal-today': (control) => {
            calToday(control);
        },
        'bcar.calc-week': (control) => {
            calcWeek(control);
        },
        'bcar.wt-english-to-metric': (control) => {
            wtEnglish2Metric(control);
        },
        'bcar.ht-english-to-metric': () => {
            htEnglish2Metric();
        },
        'bcar.calc-bmi-metric': () => {
            calcBMIMetric();
        }
    });
}());
