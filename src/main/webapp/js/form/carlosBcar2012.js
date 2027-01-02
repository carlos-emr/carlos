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
 * Client-side interactions for the British Columbia Antenatal Record 2012 pages
 * (formbcar2012pg1.jsp, formbcar2012pg2.jsp, formbcar2012pg3.jsp).
 */
(function () {
    'use strict';

    let activeForm = null;
    let config = {};
    let fieldObj = null;
    let msgTypeANumber = 'Please type a number.';
    let msgInvalidDatePrefix = 'Invalid date in field ';

    const DT_CH = '/';
    const MIN_YEAR = 1900;
    const MAX_YEAR = 9900;

    const PG1_DATE_FIELDS = [
        'pg1_eddByDate', 'pg1_eddByUs', 'pg1_dateOfBirth', 'pg1_lmp', 'pg1_stopDate',
        'pg1_examination', 'pg1_smokeQuitDate', 'pg1_alcoQuitDate', 'pg1_firstUsPerf'
    ];
    const PG2_DATE_FIELDS = [
        'c_EDD', 'pg1_lmp', 'ar2_labRATDate1', 'ar2_labRATDate2', 'ar2_labGGTDate',
        'ar2_labGBSDate', 'ar2_labEdinDate', 'ar2_labRhIgG', 'ar2_labHBsAgDate',
        'ar2_labRhIgG2', 'ar2_labDiabDate', 'ar2_1USoundDate',
        'pg2_date1', 'pg2_date2', 'pg2_date3', 'pg2_date4',
        'pg2_date5', 'pg2_date6', 'pg2_date7', 'pg2_date8',
        'pg2_date9', 'pg2_date10', 'pg2_date11', 'pg2_date12',
        'pg2_date13', 'pg2_date14', 'pg2_date15', 'pg2_date16'
    ];
    const PG3_DATE_FIELDS = [
        'c_EDD', 'pg1_lmp', 'ar2_labRATDate1', 'ar2_labRATDate2', 'ar2_labGGTDate',
        'ar2_labGBSDate', 'ar2_labEdinDate', 'ar2_labRhIgG', 'ar2_labHBsAgDate',
        'ar2_labRhIgG2', 'ar2_labDiabDate', 'ar2_1USoundDate',
        'pg3_date1', 'pg3_date2', 'pg3_date3', 'pg3_date4',
        'pg3_date5', 'pg3_date6', 'pg3_date7', 'pg3_date8',
        'pg3_date9', 'pg3_date10', 'pg3_date11', 'pg3_date12',
        'pg3_date13', 'pg3_date14', 'pg3_date15', 'pg3_date16'
    ];

    const CALENDARS = {
        pg1: [
            {inputField: 'pg1_lmp', button: 'pg1_lmp_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'pg1_stopDate', button: 'pg1_stopDate_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'pg1_eddByUs', button: 'pg1_eddByUs_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'pg1_examination', button: 'pg1_examination_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'pg1_smokeQuitDate', button: 'pg1_smokeQuitDate_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'pg1_alcoQuitDate', button: 'pg1_alcoQuitDate_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'pg1_eddByDate', button: 'pg1_eddByDate_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'pg1_firstUsPerf', button: 'pg1_firstUsPerf_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'pg1_obHistDate1', button: 'pg1_obHistDate1_cal', ifFormat: '%b %Y'},
            {inputField: 'pg1_obHistDate2', button: 'pg1_obHistDate2_cal', ifFormat: '%b %Y'},
            {inputField: 'pg1_obHistDate3', button: 'pg1_obHistDate3_cal', ifFormat: '%b %Y'},
            {inputField: 'pg1_obHistDate4', button: 'pg1_obHistDate4_cal', ifFormat: '%b %Y'},
            {inputField: 'pg1_obHistDate5', button: 'pg1_obHistDate5_cal', ifFormat: '%b %Y'}
        ],
        pg2: [
            {inputField: 'ar2_labDiabDate', button: 'ar2_labDiabDate_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'c_EDD', button: 'c_EDD_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'pg1_lmp', button: 'pg1_lmp_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'ar2_labRATDate1', button: 'ar2_labRATDate1_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'ar2_labRATDate2', button: 'ar2_labRATDate2_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'ar2_labGGTDate', button: 'ar2_labGGTDate_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'ar2_labGBSDate', button: 'ar2_labGBSDate_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'ar2_labEdinDate', button: 'ar2_labEdinDate_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'ar2_labRhIgG', button: 'ar2_labRhIgG_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'ar2_labRhIgG2', button: 'ar2_labRhIgG2_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'ar2_labHBsAgDate', button: 'ar2_labHBsAgDate_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'ar2_1USoundDate', button: 'ar2_1USoundDate_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'ar2_2USoundDate', button: 'ar2_2USoundDate_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'ar2_3USoundDate', button: 'ar2_3USoundDate_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'ar2_4USoundDate', button: 'ar2_4USoundDate_cal', ifFormat: '%d/%m/%Y'}
        ],
        pg3: [
            {inputField: 'ar2_labDiabDate', button: 'ar2_labDiabDate_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'c_EDD', button: 'c_EDD_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'pg1_lmp', button: 'pg1_lmp_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'ar2_labRATDate1', button: 'ar2_labRATDate1_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'ar2_labRATDate2', button: 'ar2_labRATDate2_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'ar2_labGGTDate', button: 'ar2_labGGTDate_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'ar2_labGBSDate', button: 'ar2_labGBSDate_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'ar2_labEdinDate', button: 'ar2_labEdinDate_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'ar2_labRhIgG', button: 'ar2_labRhIgG_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'ar2_labRhIgG2', button: 'ar2_labRhIgG2_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'ar2_labHBsAgDate', button: 'ar2_labHBsAgDate_cal', ifFormat: '%d/%m/%Y'},
            {inputField: 'ar2_1USoundDate', button: 'ar2_1USoundDate_cal', ifFormat: '%d/%m/%Y'}
        ]
    };

    const REVERSE_EPDS_ITEMS = new Set([3, 5, 6, 7, 8, 9, 10]);

    function getForm() {
        return activeForm || document.forms[0];
    }

    function field(name) {
        const form = getForm();
        return form && form.elements ? form.elements[name] : null;
    }

    function recheckForm() {
        if (window.jQuery && activeForm) {
            window.jQuery(activeForm).trigger('checkform.areYouSure');
        }
    }

    function refreshParent() {
        if (window.opener != null && !window.opener.closed && window.opener.location.href.includes('formlist.jsp')) {
            window.opener.location.reload();
        }
    }

    function updateDirtyButtons(isDirty) {
        const form = getForm();
        if (!form || !window.jQuery) {
            return;
        }
        const $form = window.jQuery(form);
        const $save = $form.find('[data-bcar-role="save"]');
        const $saveExit = $form.find('[data-bcar-role="saveExit"]');
        const $exit = $form.find('[data-bcar-role="exit"]');
        if (isDirty) {
            $save.removeAttr('disabled');
            $saveExit.removeAttr('disabled');
            if (config.page === 'pg1') {
                $exit.attr('disabled', 'disabled');
            }
        } else {
            $save.attr('disabled', 'disabled');
            $saveExit.attr('disabled', 'disabled');
            if (config.page === 'pg1') {
                $exit.removeAttr('disabled');
            }
        }
    }

    function showHideBox(layerName, iState) {
        const obj = document.getElementById(layerName);
        if (obj) {
            obj.style.visibility = Number(iState) ? 'visible' : 'hidden';
        }
    }

    function showBox(layerName, iState, targetField) {
        fieldObj = targetField;
        const prefix = config.page === 'pg3' ? 'pg3_pos' : 'pg2_pos';
        const suffix = (targetField && targetField.name ? targetField.name : '').substring(prefix.length);
        const index = suffix === '' ? 0 : parseInt(suffix, 10) || 0;
        const obj = document.getElementById(layerName);
        if (obj) {
            obj.style.top = (481 + 26 * index) + 'px';
            obj.style.left = '390px';
            obj.style.visibility = Number(iState) ? 'visible' : 'hidden';
        }
    }

    function showPGBox(layerName, iState, targetField, prefix, origX, origY, deltaY) {
        fieldObj = targetField;
        const suffix = (targetField && targetField.name ? targetField.name : '').substring(prefix.length);
        const index = suffix === '' ? 0 : parseInt(suffix, 10) || 0;
        const obj = document.getElementById(layerName);
        if (obj) {
            obj.style.top = (Number(origY) + Number(deltaY) * index) + 'px';
            obj.style.left = Number(origX) + 'px';
            obj.style.visibility = Number(iState) ? 'visible' : 'hidden';
        }
    }

    function showDeliBox(layerName, iState, targetField) {
        fieldObj = targetField;
        showHideBox(layerName, iState);
    }

    function insertBox(str, targetId, layerName) {
        const target = targetId ? document.getElementById(targetId) : fieldObj;
        if (target) {
            target.value = str;
            recheckForm();
        }
        if (layerName) {
            showHideBox(layerName, 0);
        }
    }

    function showDef(str, targetField) {
        if (targetField) {
            targetField.value = str;
            recheckForm();
        }
    }

    function syncDemo() {
        const values = config.syncValues || {};
        for (const [name, value] of Object.entries(values)) {
            const target = field(name);
            if (target) {
                target.value = value;
            }
        }
        recheckForm();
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
        let out = '';
        for (let i = 0; i < s.length; i++) {
            const c = s.charAt(i);
            if (bag.indexOf(c) === -1) {
                out += c;
            }
        }
        return out;
    }

    function daysInFebruary(year) {
        return (((year % 4 === 0) && ((year % 100 !== 0) || (year % 400 === 0))) ? 29 : 28);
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
        const pos1 = dtStr.indexOf(DT_CH);
        const pos2 = dtStr.indexOf(DT_CH, pos1 + 1);
        if (pos1 === -1 || pos2 === -1) {
            return 'format';
        }
        let strMonth = dtStr.substring(0, pos1);
        let strDay = dtStr.substring(pos1 + 1, pos2);
        const strYear = dtStr.substring(pos2 + 1);
        if (strDay.charAt(0) === '0' && strDay.length > 1) {
            strDay = strDay.substring(1);
        }
        if (strMonth.charAt(0) === '0' && strMonth.length > 1) {
            strMonth = strMonth.substring(1);
        }
        let strYr = strYear;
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
            const pass = isDate(orderString);
            if (pass !== true) {
                window.alert('Invalid ' + pass + ' in field ' + dateBox.name);
                dateBox.focus();
                return false;
            }
        } catch {
            window.alert(msgInvalidDatePrefix + dateBox.name);
            dateBox.focus();
            return false;
        }
        return true;
    }

    function isNumber(ss) {
        if (!ss) {
            return true;
        }
        const s = ss.value;
        for (let i = 0; i < s.length; i++) {
            const c = s.charAt(i);
            if (c === '.') {
                continue;
            }
            if (c < '0' || c > '9') {
                window.alert('Invalid ' + s + ' in field ' + ss.name);
                ss.focus();
                return false;
            }
        }
        return true;
    }

    function checkAllDates() {
        const list = config.page === 'pg1' ? PG1_DATE_FIELDS
            : (config.page === 'pg2' ? PG2_DATE_FIELDS : PG3_DATE_FIELDS);
        for (const name of list) {
            if (!valDate(field(name))) {
                return false;
            }
        }
        return true;
    }

    function checkAllNumber() {
        if (config.page === 'pg1') {
            return true;
        }
        const prefix = config.page === 'pg2' ? 'pg2_ht' : 'pg3_ht';
        for (let i = 1; i <= 16; i++) {
            if (!isNumber(field(prefix + i))) {
                return false;
            }
        }
        return true;
    }

    function resetFormAction(form) {
        form.target = '';
        form.action = "form/SaveForm";
    }

    function setSubmitValue(form, val) {
        const submitInput = form.elements['submit'];
        if (submitInput) {
            submitInput.value = val;
        }
    }

    function handleSave(event) {
        const form = getForm();
        setSubmitValue(form, 'save');
        form.action = "form/SaveForm";
        const ok = checkAllDates() && checkAllNumber();
        if (ok) {
            resetFormAction(form);
        } else {
            event.preventDefault();
        }
    }

    function handleSaveExit(event) {
        const form = getForm();
        setSubmitValue(form, 'exit');
        const ok = checkAllDates() && checkAllNumber();
        if (ok) {
            resetFormAction(form);
            form.action = "form/SaveFormAndClose";
        } else {
            event.preventDefault();
        }
    }

    function handleExit() {
        if (config.page === 'pg3') {
            recheckForm();
        } else {
            refreshParent();
        }
        window.close();
    }

    function handlePrint(event) {
        const form = getForm();
        setSubmitValue(form, 'print');
        const ok = checkAllDates();
        if (ok) {
            if (config.page === 'pg1') {
                form.action = "form/createpdf?__title=British+Columbia+Antenatal+Record+Part+1&__cfgfile=bcar1PrintCfgPg1_2012&__template=bcar1_2012";
            } else if (config.page === 'pg2') {
                form.action = "form/createpdf?__title=British+Columbia+Antenatal+Record+Part+2&__cfgfile=bcar2PrintCfgPg1_2012&__cfgGraphicFile=bcar2PrintGraphCfgPg1_2012&__template=bcar2_2012";
            } else {
                form.action = "form/createpdf?__title=British+Columbia+Antenatal+Record+Part+2&__cfgfile=bcar2PrintCfgPg2_2012&__cfgGraphicFile=bcar2PrintGraphCfgPg1_2012&__template=bcar2_2012";
            }
            form.target = '_blank';
            if (config.page === 'pg1') {
                recheckForm();
            }
        } else {
            event.preventDefault();
        }
    }

    function handlePrintRisk(event) {
        const form = getForm();
        setSubmitValue(form, 'print');
        if (checkAllDates()) {
            form.action = "form/createpdf?__title=British+Columbia+Antenatal+Record+Part+2&__cfgfile=bcar1PrintCfgPg2_2012&__template=bcarRisk_2012";
            form.target = '_blank';
        } else {
            event.preventDefault();
        }
    }

    function handlePrintScores(event) {
        const form = getForm();
        setSubmitValue(form, 'print');
        if (checkAllDates()) {
            form.action = "form/createpdf?__title=British+Columbia+Antenatal+Record+EPDS/TWEAK+Scores&__cfgfile=bcar2PrintCfgScores_2012&__template=EPDS_TWEAK";
            form.target = '_blank';
        } else {
            event.preventDefault();
        }
    }

    function handlePrint12() {
        const form = getForm();
        setSubmitValue(form, 'printAll');
        const tail = config.hasPg3Date1
            ? '&__cfgfile=bcar2PrintCfgPg2_2012&__graphicPage=3&__template=bcarARs1_2012'
            : '&__template=bcarARs2_2012';
        form.action = "form/createpdf?__title=British+Columbia+Antenatal+Record&__cfgfile=bcar1PrintCfgPg1_2012&__cfgfile=bcar2PrintCfgPg1_2012&__cfgGraphicFile=bcar2PrintGraphCfgPg1_2012&__graphicPage=2" + tail;
        form.target = '_blank';
    }

    function handlePrintAll() {
        const form = getForm();
        setSubmitValue(form, 'printAll');
        const tail = config.hasPg3Date1
            ? '&__cfgfile=bcar2PrintCfgPg2_2012&__graphicPage=3&__cfgfile=bcar1PrintCfgPg2_2012&__cfgfile=bcar2PrintCfgScores_2012&__template=bcarAll1_2012'
            : '&__cfgfile=bcar1PrintCfgPg2_2012&__cfgfile=bcar2PrintCfgScores_2012&__template=bcarAll2_2012';
        form.action = "form/createpdf?__title=British+Columbia+Antenatal+Record&__cfgfile=bcar1PrintCfgPg1_2012&__cfgfile=bcar2PrintCfgPg1_2012&__cfgGraphicFile=bcar2PrintGraphCfgPg1_2012&__graphicPage=2" + tail;
        form.target = '_blank';
    }

    function wtEnglish2Metric(obj) {
        if (!obj) {
            return;
        }
        if (config.page !== 'pg1' && !isNumber(obj)) {
            return;
        }
        const weight = obj.value;
        if (weight !== '' && !Number.isNaN(Number(weight))) {
            const weightM = Math.round(Number(weight) * 10 * 0.4536) / 10;
            if (window.confirm('Are you sure you want to change ' + weight + ' pounds to ' + weightM + 'kg?')) {
                obj.value = weightM;
                recheckForm();
            }
        }
    }

    function htEnglish2Metric() {
        const htField = field('c_ppHt');
        if (!htField) {
            return;
        }
        const height = htField.value;
        if (height.length > 1 && height.indexOf("'") > 0) {
            const feet = height.substring(0, height.indexOf("'"));
            let inch = height.substring(height.indexOf("'"));
            if (inch.length === 1) {
                inch = 0;
            } else {
                inch = inch.charAt(inch.length - 1) === '"' ? inch.substring(0, inch.length - 1) : inch;
                inch = inch.substring(1);
            }
            const cm = Math.round((Number(feet) * 30.48 + Number(inch) * 2.54) * 10) / 10;
            if (window.confirm('Are you sure you want to change ' + feet + ' feet ' + inch + ' inch(es) to ' + cm + 'cm?')) {
                htField.value = cm;
                recheckForm();
            }
        }
    }

    function calcBMIMetric() {
        const wtField = field('c_ppWt');
        const htField = field('c_ppHt');
        const bmiField = field('c_ppBMI');
        if (!wtField || !htField || !bmiField) {
            return;
        }
        if (config.page !== 'pg1' && (!isNumber(wtField) || !isNumber(htField))) {
            return;
        }
        const weight = Number(wtField.value);
        const height = Number(htField.value) / 100;
        if (wtField.value !== '' && weight !== 0 && htField.value !== '' && height !== 0 && !Number.isNaN(weight) && !Number.isNaN(height)) {
            bmiField.value = Math.round(weight * 10 / height / height) / 10;
            recheckForm();
        }
    }

    function calcBMI(bmiField, weightFieldName) {
        if (window.confirm('Before calculating BMI be sure that both the height and weight units are metric.')) {
            const wtField = field(weightFieldName);
            const htField = field('height');
            if (wtField && htField && isNumber(wtField) && isNumber(htField)) {
                const ht = Number(htField.value) / 100;
                const wt = Number(wtField.value);
                if (wtField.value !== '' && wt !== 0 && htField.value !== '' && ht !== 0) {
                    bmiField.value = Math.round(wt * 10 / ht / ht) / 10;
                } else {
                    window.alert('Please input a valid weight and height (units must be metric)');
                }
            } else {
                window.alert('Please input a valid weight and height (units must be metric)');
            }
        }
        recheckForm();
    }

    function convertWeightUnits(weightFieldName, newUnits) {
        const weightField = field(weightFieldName);
        if (!weightField) {
            return;
        }
        let value = Number(weightField.value);
        if (newUnits === 'lbs') {
            value = value * 2.20462262185;
        } else {
            value = value / 2.20462262185;
        }
        weightField.value = value.toFixed(3);
        recheckForm();
    }

    function calByLMP() {
        const lmpField = field('pg1_lmp');
        const eddField = field('pg1_eddByDate');
        if (lmpField && eddField && lmpField.value !== '' && valDate(lmpField)) {
            const parts = lmpField.value.split('/');
            const dd = parseInt(parts[0], 10);
            const mm = parseInt(parts[1], 10) - 1;
            const yyyy = parseInt(parts[2], 10);
            const calDate = new Date(yyyy, mm, dd, 8, 0, 0, 0);
            const odate = new Date(calDate.getTime() + (280 * 86400000));
            eddField.value = odate.getDate() + '/' + (odate.getMonth() + 1) + '/' + odate.getFullYear();
        }
        recheckForm();
    }

    function calcAgeAtEDD() {
        const dobField = field('pg1_dateOfBirth');
        const ageField = field('pg1_ageAtEDD');
        const edd = config.cEdd || '';
        if (!dobField || !ageField) {
            return;
        }
        if (edd === '') {
            window.alert('Please enter EDD in Section 14 of AR2 before calculating the age at EDD');
        } else if (dobField.value.length !== 10) {
            window.alert('Please enter a date of birth first.');
        } else {
            const dobParts = dobField.value.split('/');
            const eddParts = edd.split('/');
            let age = parseInt(eddParts[2], 10) - parseInt(dobParts[2], 10);
            const eddMonth = parseInt(eddParts[1], 10);
            const dobMonth = parseInt(dobParts[1], 10);
            const eddDay = parseInt(eddParts[0], 10);
            const dobDay = parseInt(dobParts[0], 10);
            if (eddMonth < dobMonth || (eddMonth === dobMonth && eddDay < dobDay)) {
                age--;
            }
            ageField.value = age;
        }
        recheckForm();
    }

    function calcEDDAge() {
        const dobField = field('DOB');
        const eddField = field('c_EDD');
        const ageField = field('ar2_age');
        if (!dobField || !eddField || !ageField) {
            return;
        }
        const edd = eddField.value;
        if (edd.length !== 10) {
            window.alert('Please enter an EDD date first.');
        } else if (dobField.value.length !== 10) {
            window.alert('Please enter a date of birth first.');
        } else {
            const dobParts = dobField.value.split('/');
            const eddParts = edd.split('/');
            let age = parseInt(eddParts[2], 10) - parseInt(dobParts[2], 10);
            const eddMonth = parseInt(eddParts[1], 10);
            const dobMonth = parseInt(dobParts[1], 10);
            const eddDay = parseInt(eddParts[0], 10);
            const dobDay = parseInt(dobParts[0], 10);
            if (eddMonth < dobMonth || (eddMonth === dobMonth && eddDay < dobDay)) {
                age--;
            }
            ageField.value = age;
        }
        recheckForm();
    }

    function getDateField(name) {
        const idx = name.indexOf('t');
        const n1 = parseInt(name.substring(idx + 1), 10);
        const targetName = config.page === 'pg3' ? ('pg3_date' + n1)
            : (n1 > 17 ? ('pg3_date' + n1) : ('pg2_date' + n1));
        const target = field(targetName);
        return target ? target.value : '';
    }

    function calcWeek(source) {
        if (config.eddStartDate) {
            const strDate = getDateField(source.name);
            if (strDate.length < 10) {
                return;
            }
            const parts = strDate.split('/');
            const dd = parseInt(parts[0], 10);
            const mm = parseInt(parts[1], 10) - 1;
            const yyyy = parseInt(parts[2], 10);
            const checkDate = new Date(yyyy, mm, dd);
            const startParts = config.eddStartDate.split('-');
            const start = new Date(parseInt(startParts[0], 10), parseInt(startParts[1], 10) - 1, parseInt(startParts[2], 10));
            let delta = 0;
            if (checkDate.getUTCHours() !== start.getUTCHours()) {
                delta = checkDate.getUTCHours() > start.getUTCHours() ? -3600000 : 3600000;
            }
            const day = (checkDate.getTime() - start.getTime() + delta) / 86400000;
            const week = Math.floor(day / 7);
            const weekday = Math.round(day % 7);
            source.value = week + 'w+' + weekday;
        }
        recheckForm();
    }

    function calToday(targetField) {
        const calDate = new Date();
        const month = calDate.getMonth() + 1;
        const monthStr = month > 9 ? String(month) : ('0' + month);
        const day = calDate.getDate();
        const dayStr = day > 9 ? String(day) : ('0' + day);
        targetField.value = dayStr + '/' + monthStr + '/' + calDate.getFullYear();
        recheckForm();
    }

    function getRadioButtonVal(radios) {
        if (!radios) {
            return 0;
        }
        for (let i = 0; i < radios.length; i++) {
            if (radios[i].checked) {
                return parseInt(radios[i].value, 10) || 0;
            }
        }
        return 0;
    }

    function calcTweakScore() {
        let val = 0;
        const tField = field('ar2_tweakT');
        if (tField && parseInt(tField.value, 10) > 2) {
            val += 2;
        }
        const wField = field('ar2_tweakW');
        if (wField && wField.value === 'Yes') {
            val += 2;
        }
        const eField = field('ar2_tweakE');
        if (eField && eField.value === 'Yes') {
            val += 1;
        }
        const aField = field('ar2_tweakA');
        if (aField && aField.value === 'Yes') {
            val += 1;
        }
        const kField = field('ar2_tweakK');
        if (kField && kField.value === 'Yes') {
            val += 1;
        }
        const scoreField = field('pg1_tweakScore');
        if (scoreField) {
            scoreField.value = val;
        }
        recheckForm();
    }

    function calcEPDSscore() {
        let val = 0;
        for (let item = 1; item <= 10; item++) {
            val += getRadioButtonVal(field('ar2_EPDS' + item));
        }
        const scoreField = field('ar2_EPDSscore');
        if (scoreField) {
            scoreField.value = val;
        }
        recheckForm();
    }

    function epdsScore(saved) {
        return /^[0-3]$/.test(saved) ? saved : null;
    }

    function setEPDSscores() {
        const scores = config.epdsScores || {};
        for (let item = 1; item <= 10; item++) {
            const name = 'ar2_EPDS' + item;
            const raw = scores[name] == null ? '' : String(scores[name]);
            const score = epdsScore(raw);
            if (score !== null) {
                const index = REVERSE_EPDS_ITEMS.has(item) ? (3 - parseInt(score, 10)) : parseInt(score, 10);
                const radios = field(name);
                if (radios && radios[index]) {
                    radios[index].checked = true;
                }
            }
        }
        recheckForm();
    }

    function openPopup(url, pageName, width, height, resizable) {
        const features = 'height=' + height + ',width=' + width
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=' + resizable
            + ',screenX=' + (resizable === 'yes' ? 10 : 50)
            + ',screenY=' + (resizable === 'yes' ? 0 : 50)
            + ',top=' + (resizable === 'yes' ? 0 : 20)
            + ',left=' + (resizable === 'yes' ? 0 : 20);
        const popup = window.open(url, pageName, features);
        if (popup) {
            if (popup.opener == null) {
                popup.opener = window.self;
            }
            popup.focus();
        }
    }

    function initCalendars(pageKey) {
        if (!window.Calendar || typeof window.Calendar.setup !== 'function') {
            return;
        }
        const defs = CALENDARS[pageKey] || [];
        for (const def of defs) {
            if (document.getElementById(def.inputField) && document.getElementById(def.button)) {
                window.Calendar.setup({
                    onUpdate: recheckForm,
                    inputField: def.inputField,
                    ifFormat: def.ifFormat,
                    showsTime: false,
                    button: def.button,
                    singleClick: true,
                    step: 1
                });
            }
        }
    }

    window.carlosPage.start('bcar2012', (form) => {
        activeForm = form;
        config = form.dataset.config ? JSON.parse(form.dataset.config) : {};
        if (form.dataset.msgTypeANumber) {
            msgTypeANumber = form.dataset.msgTypeANumber;
        }
        if (form.dataset.msgInvalidDatePrefix) {
            msgInvalidDatePrefix = form.dataset.msgInvalidDatePrefix;
        }

        if (config.page === 'pg1' && config.warningHistory) {
            if (!window.confirm("\bWarning: older version.\b\n\nContents of this form will overwrite newer versions if saved.\n\nSelect 'OK' to continue.")) {
                window.close();
                return;
            }
        }

        if (config.page === 'pg2') {
            setEPDSscores();
        }

        if (window.jQuery) {
            const $form = window.jQuery(form);
            $form.areYouSure({addRemoveFieldsMarksDirty: true});
            updateDirtyButtons(false);
            $form.on('dirty.areYouSure', () => updateDirtyButtons(true));
            $form.on('clean.areYouSure', () => updateDirtyButtons(false));
            window.jQuery(window).on('beforeunload', refreshParent);
        }

        initCalendars(config.page);
    });

    window.carlosPage.on('click', {
        'bcar2012.save': (control, event) => handleSave(event),
        'bcar2012.save-exit': (control, event) => handleSaveExit(event),
        'bcar2012.exit': () => handleExit(),
        'bcar2012.print': (control, event) => handlePrint(event),
        'bcar2012.print-risk': (control, event) => handlePrintRisk(event),
        'bcar2012.print-scores': (control, event) => handlePrintScores(event),
        'bcar2012.print-12': () => handlePrint12(),
        'bcar2012.print-all': () => handlePrintAll(),
        'bcar2012.show-box': (control, event) => {
            event.preventDefault();
            showHideBox(control.dataset.layer, control.dataset.state);
        },
        'bcar2012.insert-box': (control, event) => {
            event.preventDefault();
            insertBox(control.dataset.value, control.dataset.target, control.dataset.layer);
        },
        'bcar2012.sync-demo': (control, event) => {
            event.preventDefault();
            syncDemo();
        },
        'bcar2012.calc-epds': () => calcEPDSscore(),
        'bcar2012.popup': (control, event) => {
            if (event.button || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) {
                return;
            }
            event.preventDefault();
            openPopup(control.href, control.dataset.windowName || 'ar2', 960, 700, 'no');
        },
        'bcar2012.popup-fixed': (control, event) => {
            if (event.button || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) {
                return;
            }
            event.preventDefault();
            openPopup(control.href, 'planner',
                control.dataset.windowWidth || '300',
                control.dataset.windowHeight || '600',
                'yes');
        }
    });

    window.carlosPage.on('dblclick', {
        'bcar2012.show-box': (control) => showHideBox(control.dataset.layer, control.dataset.state),
        'bcar2012.show-def': (control) => showDef(control.dataset.def, control),
        'bcar2012.show-deli-box': (control) => showDeliBox(control.dataset.layer, control.dataset.state, control),
        'bcar2012.show-pos-box': (control) => showBox(control.dataset.layer, control.dataset.state, control),
        'bcar2012.show-pg-box': (control) => showPGBox(
            control.dataset.layer,
            control.dataset.state,
            control,
            control.dataset.prefix || '',
            control.dataset.origX || '0',
            control.dataset.origY || '0',
            control.dataset.deltaY || '26'
        ),
        'bcar2012.wt-metric': (control) => wtEnglish2Metric(control),
        'bcar2012.ht-metric': () => htEnglish2Metric(),
        'bcar2012.calc-bmi-metric': () => calcBMIMetric(),
        'bcar2012.calc-bmi': (control) => calcBMI(control, control.dataset.weightField),
        'bcar2012.cal-by-lmp': () => calByLMP(),
        'bcar2012.calc-age-at-edd': () => calcAgeAtEDD(),
        'bcar2012.calc-edd-age': () => calcEDDAge(),
        'bcar2012.cal-today': (control) => calToday(control),
        'bcar2012.calc-week': (control) => calcWeek(control)
    });

    window.carlosPage.on('change', {
        'bcar2012.convert-weight-units': (control) => convertWeightUnits(control.dataset.weightField, control.value),
        'bcar2012.calc-tweak': () => calcTweakScore()
    });

    window.carlosPage.on('mouseover', {
        'bcar2012.show-box': (control) => showHideBox(control.dataset.layer, control.dataset.state)
    });

    window.carlosPage.on('mouseout', {
        'bcar2012.show-box': (control) => showHideBox(control.dataset.layer, control.dataset.state)
    });

    // Retain global reference to checkTypeNum feedback message helper if external tools expect it.
    window.bcar2012CheckTypeIn = function (obj) {
        if (typeof window.checkTypeNum === 'function' && !window.checkTypeNum(obj.value)) {
            window.alert(msgTypeANumber);
        }
    };
}());
