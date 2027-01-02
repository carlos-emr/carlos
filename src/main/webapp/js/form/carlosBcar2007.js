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
(function () {
    'use strict';

    const DT_CH = '/';
    const MIN_YEAR = 1900;
    const MAX_YEAR = 9900;
    const REVERSE_EPDS_ITEMS = new Set([3, 5, 6, 7, 8, 9, 10]);

    const PG1_DATE_FIELDS = [
        'pg1_eddByDate', 'pg1_eddByUs', 'pg1_dateOfBirth', 'pg1_lmp',
        'pg1_stopDate', 'pg1_examination', 'pg1_smokeQuitDate', 'pg1_alcoQuitDate'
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

    const PG1_CALENDARS = [
        ['pg1_lmp', '%d/%m/%Y'],
        ['pg1_stopDate', '%d/%m/%Y'],
        ['pg1_eddByUs', '%d/%m/%Y'],
        ['pg1_examination', '%d/%m/%Y'],
        ['pg1_smokeQuitDate', '%d/%m/%Y'],
        ['pg1_alcoQuitDate', '%d/%m/%Y'],
        ['pg1_obHistDate1', '%b %Y'],
        ['pg1_obHistDate2', '%b %Y'],
        ['pg1_obHistDate3', '%b %Y'],
        ['pg1_obHistDate4', '%b %Y'],
        ['pg1_obHistDate5', '%b %Y']
    ];

    const PG23_CALENDARS = [
        ['ar2_labDiabDate', '%d/%m/%Y'],
        ['c_EDD', '%d/%m/%Y'],
        ['pg1_lmp', '%d/%m/%Y'],
        ['ar2_labRATDate1', '%d/%m/%Y'],
        ['ar2_labRATDate2', '%d/%m/%Y'],
        ['ar2_labGGTDate', '%d/%m/%Y'],
        ['ar2_labGBSDate', '%d/%m/%Y'],
        ['ar2_labEdinDate', '%d/%m/%Y'],
        ['ar2_labRhIgG', '%d/%m/%Y'],
        ['ar2_labRhIgG2', '%d/%m/%Y'],
        ['ar2_labHBsAgDate', '%d/%m/%Y'],
        ['ar2_1USoundDate', '%d/%m/%Y']
    ];

    const SYNC_PAIRS = [
        ['c_surname', 'c_surname_cur'],
        ['c_givenName', 'c_givenName_cur'],
        ['c_address', 'c_address_cur'],
        ['c_city', 'c_city_cur'],
        ['c_province', 'c_province_cur'],
        ['c_postal', 'c_postal_cur'],
        ['c_phn', 'c_phn_cur'],
        ['c_phone', 'c_phone_cur'],
        ['c_phoneAlt1', 'c_phoneAlt1_cur'],
        ['c_phoneAlt2', 'c_phoneAlt2_cur']
    ];

    let activeFieldObj = null;

    function parseJsonAttr(raw, fallback) {
        if (!raw) {
            return fallback;
        }
        try {
            return JSON.parse(raw);
        } catch (_err) {
            return fallback;
        }
    }

    function init() {
        const body = document.body;
        const form = document.forms[0];
        if (!body || !form || !body.dataset.bcar2007Page) {
            return;
        }

        const pageKey = body.dataset.bcar2007Page;
        const hasPg3Date1 = body.dataset.hasPg3Date1 === 'true';
        const savedAction = form.action;
        const syncValues = parseJsonAttr(body.dataset.syncValues, {});
        const epdsScores = parseJsonAttr(body.dataset.epdsScores, {});

        function msg(key, fallback) {
            return body.dataset[key] || fallback;
        }

        function field(name) {
            return form.elements.namedItem(name);
        }

        function setSubmitMode(value) {
            const submitField = field('submit');
            if (submitField) {
                submitField.value = value;
            }
        }

        function resetFormAction() {
            form.target = '';
            form.action = savedAction;
        }

        function showHideBox(layerName, iState) {
            const obj = document.getElementById(layerName);
            if (obj) {
                obj.style.visibility = iState ? 'visible' : 'hidden';
            }
        }

        function insertBoxToField(value, fieldId, layerName) {
            const obj = document.getElementById(fieldId);
            if (obj) {
                obj.value = value;
            }
            showHideBox(layerName, 0);
        }

        function insertBoxCurrent(value, layerName) {
            if (activeFieldObj) {
                activeFieldObj.value = value;
            }
            showHideBox(layerName, 0);
        }

        function showDeliBox(layerName, iState, targetField) {
            activeFieldObj = targetField;
            showHideBox(layerName, iState);
        }

        function showBox(layerName, iState, targetField) {
            activeFieldObj = targetField;
            const prefix = pageKey === 'pg3' ? 'pg3_pos' : 'pg2_pos';
            const idxRaw = targetField.name.startsWith(prefix)
                ? targetField.name.substring(prefix.length)
                : '';
            const idx = Number(idxRaw) || 0;
            const obj = document.getElementById(layerName);
            if (obj) {
                obj.style.top = (481 + 26 * idx) + 'px';
                obj.style.left = '390px';
                obj.style.visibility = iState ? 'visible' : 'hidden';
            }
        }

        function showPGBox(layerName, iState, targetField, prefix, origX, origY, deltaY) {
            activeFieldObj = targetField;
            const rawIdx = targetField.name.substring(prefix.length);
            const idx = rawIdx === '' ? 0 : (Number(rawIdx) || 0);
            const obj = document.getElementById(layerName);
            if (obj) {
                obj.style.top = (origY + deltaY * idx) + 'px';
                obj.style.left = origX + 'px';
                obj.style.visibility = iState ? 'visible' : 'hidden';
            }
        }

        function showDef(value, targetField) {
            if (targetField) {
                targetField.value = value;
            }
        }

        function syncDemo() {
            for (const [targetName, sourceKey] of SYNC_PAIRS) {
                const target = field(targetName);
                if (target) {
                    target.value = Object.prototype.hasOwnProperty.call(syncValues, sourceKey)
                        ? syncValues[sourceKey]
                        : '';
                }
            }
        }

        function isInteger(str) {
            for (let i = 0; i < str.length; i++) {
                const ch = str.charAt(i);
                if (ch < '0' || ch > '9') {
                    return false;
                }
            }
            return true;
        }

        function stripCharsInBag(str, bag) {
            let result = '';
            for (let i = 0; i < str.length; i++) {
                const ch = str.charAt(i);
                if (bag.indexOf(ch) === -1) {
                    result += ch;
                }
            }
            return result;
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
            const pos1 = dtStr.indexOf(DT_CH);
            const pos2 = dtStr.indexOf(DT_CH, pos1 + 1);
            if (pos1 === -1 || pos2 === -1) {
                return 'format';
            }
            const strMonth = dtStr.substring(0, pos1);
            const strDay = dtStr.substring(pos1 + 1, pos2);
            const strYear = dtStr.substring(pos2 + 1);
            const month = parseInt(strMonth, 10);
            const day = parseInt(strDay, 10);
            const year = parseInt(strYear, 10);
            if (isNaN(month) || month < 1 || month > 12) {
                return 'month';
            }
            if (isNaN(day) || day < 1 || day > 31 || day > daysInMonth(month, year)) {
                return 'day';
            }
            if (strYear.length !== 4 || isNaN(year) || year === 0 || year < MIN_YEAR || year > MAX_YEAR) {
                return 'year';
            }
            if (dtStr.indexOf(DT_CH, pos2 + 1) !== -1 || !isInteger(stripCharsInBag(dtStr, DT_CH))) {
                return 'date';
            }
            return true;
        }

        function isNumber(input) {
            if (!input) {
                return true;
            }
            const str = input.value;
            for (let i = 0; i < str.length; i++) {
                const ch = str.charAt(i);
                if (ch !== '.' && (ch < '0' || ch > '9')) {
                    window.alert('Invalid ' + str + ' in field ' + input.name);
                    input.focus();
                    return false;
                }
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
            } catch (_err) {
                window.alert(msg('msgInvalidDatePrefix', 'Catch Invalid Date in field ') + dateBox.name);
                dateBox.focus();
                return false;
            }
            return true;
        }

        function checkAllDates() {
            const list = pageKey === 'pg1'
                ? PG1_DATE_FIELDS
                : (pageKey === 'pg2' ? PG2_DATE_FIELDS : PG3_DATE_FIELDS);
            for (const name of list) {
                if (!valDate(field(name))) {
                    return false;
                }
            }
            return true;
        }

        function checkAllNumber() {
            if (pageKey === 'pg1') {
                return true;
            }
            const prefix = pageKey === 'pg3' ? 'pg3_ht' : 'pg2_ht';
            for (let i = 1; i <= 16; i++) {
                if (!isNumber(field(prefix + i))) {
                    return false;
                }
            }
            return true;
        }

        function wtEnglish2Metric(obj) {
            if (!obj) {
                return;
            }
            if (pageKey !== 'pg1' && !isNumber(obj)) {
                return;
            }
            const weight = obj.value;
            if (weight === '' || isNaN(weight)) {
                return;
            }
            const weightM = Math.round(Number(weight) * 10 * 0.4536) / 10;
            const text = msg('msgChangeWeight', 'Are you sure you want to change {0} pounds to {1}kg?')
                .replace('{0}', weight)
                .replace('{1}', String(weightM));
            if (window.confirm(text)) {
                obj.value = String(weightM);
            }
        }

        function htEnglish2Metric() {
            const heightField = field('c_ppHt');
            if (!heightField) {
                return;
            }
            const heightStr = heightField.value;
            const apos = heightStr.indexOf("'");
            if (heightStr.length > 1 && apos > 0) {
                const feet = heightStr.substring(0, apos);
                let inch = heightStr.substring(apos);
                if (inch.length === 1) {
                    inch = '0';
                } else {
                    inch = inch.charAt(inch.length - 1) === '"' ? inch.substring(0, inch.length - 1) : inch;
                    inch = inch.substring(1);
                }
                const cm = Math.round((Number(feet) * 30.48 + Number(inch) * 2.54) * 10) / 10;
                if (window.confirm('Are you sure you want to change ' + feet + ' feet ' + inch + ' inch(es) to ' + cm + 'cm?')) {
                    heightField.value = String(cm);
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
            const valid = pageKey === 'pg1'
                ? (!isNaN(wtField.value) && !isNaN(htField.value))
                : (isNumber(wtField) && isNumber(htField));
            if (valid) {
                const weight = wtField.value;
                const height = Number(htField.value) / 100;
                if (weight !== '' && weight !== '0' && htField.value !== '' && height !== 0) {
                    bmiField.value = String(Math.round(Number(weight) * 10 / height / height) / 10);
                }
            }
        }

        function calcBMI(targetField, weightField) {
            const confirmMsg = pageKey === 'pg3'
                ? 'Before calculating ' + msg('msgBmi', 'BMI') + ' be sure that both the height and weight units are metric.'
                : msg('msgBeforeBmi', 'Before calculating BMI be sure that both the height and weight units are metric.');
            const invalidMsg = msg('msgValidWeightHeight', 'Please input a valid weight and height (units must be metric)');
            if (!window.confirm(confirmMsg)) {
                return;
            }
            const heightField = field('height');
            if (weightField && heightField && isNumber(weightField) && isNumber(heightField)) {
                const ht = Number(heightField.value) / 100;
                const wt = weightField.value;
                if (wt !== '' && wt !== '0' && heightField.value !== '' && ht !== 0) {
                    targetField.value = String(Math.round(Number(wt) * 10 / ht / ht) / 10);
                } else {
                    window.alert(invalidMsg);
                }
            } else {
                window.alert(invalidMsg);
            }
        }

        function convertWeightUnits(weightField, newUnits) {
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
        }

        function calByLMP() {
            const lmpField = field('pg1_lmp');
            const eddField = field('pg1_eddByDate');
            if (!lmpField || !eddField || lmpField.value === '' || !valDate(lmpField)) {
                return;
            }
            const strDate = lmpField.value;
            const firstSlash = strDate.indexOf('/');
            const lastSlash = strDate.lastIndexOf('/');
            const dd = Number(strDate.substring(0, firstSlash));
            const mm = Number(strDate.substring(firstSlash + 1, lastSlash)) - 1;
            const yyyy = Number(strDate.substring(lastSlash + 1));
            const calDate = new Date();
            calDate.setFullYear(yyyy, mm, dd);
            calDate.setHours(8, 0, 0, 0);
            const odate = new Date(calDate.getTime() + (280 * 86400000));
            eddField.value = odate.getDate() + '/' + (odate.getMonth() + 1) + '/' + odate.getFullYear();
        }

        function calcAgeAtEDD() {
            const edd = body.dataset.edd || '';
            const dobField = field('pg1_dateOfBirth');
            const ageField = field('pg1_ageAtEDD');
            if (!dobField || !ageField) {
                return;
            }
            if (edd === '') {
                window.alert('Please enter EDD in Section 14 of AR2 before calculating the age at EDD');
                return;
            }
            if (dobField.value.length !== 10) {
                window.alert('Please enter a date of birth first.');
                return;
            }
            const dobParts = dobField.value.split('/');
            const eddParts = edd.split('/');
            let age = Number(eddParts[2]) - Number(dobParts[2]);
            if (eddParts[1] < dobParts[1] || (eddParts[1] === dobParts[1] && eddParts[0] < dobParts[0])) {
                age--;
            }
            ageField.value = String(age);
        }

        function calcEDDAge() {
            const dobField = field('DOB');
            const eddField = field('c_EDD');
            const ageField = field('ar2_age');
            if (!dobField || !eddField || !ageField) {
                return;
            }
            if (eddField.value.length !== 10) {
                window.alert(msg('msgEnterEddFirst', 'Please enter an EDD date first.'));
                return;
            }
            if (dobField.value.length !== 10) {
                window.alert(msg('msgEnterDobFirst', 'Please enter a date of birth first.'));
                return;
            }
            const dobParts = dobField.value.split('/');
            const eddParts = eddField.value.split('/');
            let age = Number(eddParts[2]) - Number(dobParts[2]);
            if (eddParts[1] < dobParts[1] || (eddParts[1] === dobParts[1] && eddParts[0] < dobParts[0])) {
                age--;
            }
            ageField.value = String(age);
        }

        function getDateFieldValue(name) {
            const tIdx = name.indexOf('t');
            const num = Number(name.substring(tIdx + 1));
            const targetName = pageKey === 'pg3'
                ? 'pg3_date' + num
                : (num > 17 ? 'pg3_date' + num : 'pg2_date' + num);
            const target = field(targetName);
            return target ? target.value : '';
        }

        function calcWeek(source) {
            const startIso = body.dataset.gestationStart || '';
            if (!startIso) {
                return;
            }
            const strDate = getDateFieldValue(source.name);
            if (strDate.length < 10) {
                return;
            }
            const firstSlash = strDate.indexOf('/');
            const lastSlash = strDate.lastIndexOf('/');
            const dd = Number(strDate.substring(0, firstSlash));
            const mm = Number(strDate.substring(firstSlash + 1, lastSlash)) - 1;
            const yyyy = Number(strDate.substring(lastSlash + 1));
            const startParts = startIso.split('-');
            if (startParts.length !== 3) {
                return;
            }
            const checkDate = new Date(yyyy, mm, dd);
            const startDate = new Date(Number(startParts[0]), Number(startParts[1]) - 1, Number(startParts[2]));
            let delta = 0;
            if (checkDate.getUTCHours() !== startDate.getUTCHours()) {
                delta = checkDate.getUTCHours() > startDate.getUTCHours() ? -3600000 : 3600000;
            }
            const day = (checkDate.getTime() - startDate.getTime() + delta) / 86400000;
            const week = Math.floor(day / 7);
            const weekday = day % 7;
            source.value = week + 'w+' + weekday;
        }

        function calToday(targetField) {
            if (!targetField) {
                return;
            }
            const now = new Date();
            const month = now.getMonth() + 1;
            const day = now.getDate();
            const mm = month > 9 ? String(month) : '0' + month;
            const dd = day > 9 ? String(day) : '0' + day;
            targetField.value = dd + '/' + mm + '/' + now.getFullYear();
        }

        function calcTweakScore() {
            const tField = field('ar2_tweakT');
            const wField = field('ar2_tweakW');
            const eField = field('ar2_tweakE');
            const aField = field('ar2_tweakA');
            const kField = field('ar2_tweakK');
            const scoreField = field('pg1_tweakScore');
            if (!scoreField) {
                return;
            }
            let val = 0;
            if (tField && parseInt(tField.value, 10) > 2) {
                val += 2;
            }
            if (wField && wField.value === 'Yes') {
                val += 2;
            }
            if (eField && eField.value === 'Yes') {
                val += 1;
            }
            if (aField && aField.value === 'Yes') {
                val += 1;
            }
            if (kField && kField.value === 'Yes') {
                val += 1;
            }
            scoreField.value = String(val);
        }

        function getRadioButtonVal(radioGroup) {
            if (!radioGroup) {
                return 0;
            }
            for (let i = 0; i < radioGroup.length; i++) {
                if (radioGroup[i].checked) {
                    return parseInt(radioGroup[i].value, 10) || 0;
                }
            }
            return 0;
        }

        function calcEPDSscore() {
            const scoreField = field('ar2_EPDSscore');
            if (!scoreField) {
                return;
            }
            let total = 0;
            for (let i = 1; i <= 10; i++) {
                total += getRadioButtonVal(field('ar2_EPDS' + i));
            }
            scoreField.value = String(total);
        }

        function setEPDSscores() {
            if (pageKey !== 'pg2') {
                return;
            }
            for (let i = 1; i <= 10; i++) {
                const key = 'ar2_EPDS' + i;
                const saved = Object.prototype.hasOwnProperty.call(epdsScores, key)
                    ? String(epdsScores[key])
                    : '';
                if (!/^[0-3]$/.test(saved)) {
                    continue;
                }
                const idx = REVERSE_EPDS_ITEMS.has(i) ? 3 - Number(saved) : Number(saved);
                const radios = field(key);
                if (radios && radios[idx]) {
                    radios[idx].checked = true;
                }
            }
        }

        function onSave() {
            setSubmitMode('save');
            form.action = 'form/SaveForm';
            const ok = checkAllDates() && checkAllNumber();
            if (!ok) {
                return false;
            }
            resetFormAction();
            return window.confirm(msg('msgWannaSave', 'Are you sure you want to save this form?'));
        }

        function onSaveExit() {
            setSubmitMode('exit');
            const ok = checkAllDates() && checkAllNumber();
            if (!ok) {
                return false;
            }
            resetFormAction();
            form.action = 'form/SaveFormAndClose';
            return window.confirm(msg('msgSaveExit', 'Are you sure you wish to save and close this window?'));
        }

        function onExit() {
            if (window.confirm(msg('msgNotSave', 'Are you sure you wish to exit without saving your changes?'))) {
                window.close();
            }
            return false;
        }

        function onPrint() {
            setSubmitMode('print');
            const ok = checkAllDates();
            if (ok) {
                if (pageKey === 'pg1') {
                    form.action = 'form/createpdf?__title=British+Columbia+Antenatal+Record+Part+1&__cfgfile=bcar1PrintCfgPg1_2007&__template=bcar1_2007';
                } else if (pageKey === 'pg2') {
                    form.action = 'form/createpdf?__title=British+Columbia+Antenatal+Record+Part+2&__cfgfile=bcar2PrintCfgPg1_2007&__cfgGraphicFile=bcar2PrintGraphCfgPg1_2007&__template=bcar2_2007';
                } else {
                    form.action = 'form/createpdf?__title=British+Columbia+Antenatal+Record+Part+2&__cfgfile=bcar2PrintCfgPg2_2007&__cfgGraphicFile=bcar2PrintGraphCfgPg1_2007&__template=bcar2_2007';
                }
                form.target = '_blank';
            }
            return ok;
        }

        function onPrintRisk() {
            setSubmitMode('print');
            const ok = checkAllDates();
            if (ok) {
                form.action = 'form/createpdf?__title=British+Columbia+Antenatal+Record+Part+2&__cfgfile=bcar1PrintCfgPg2_2007&__template=bcarRisk_2007';
                form.target = '_blank';
            }
            return ok;
        }

        function onPrintScores() {
            setSubmitMode('print');
            const ok = checkAllDates();
            if (ok) {
                form.action = 'form/createpdf?__title=British+Columbia+Antenatal+Record+EPDS/TWEAK+Scores&__cfgfile=bcar2PrintCfgScores_2007&__template=EPDS_TWEAK';
                form.target = '_blank';
            }
            return ok;
        }

        function onPrint12() {
            setSubmitMode('printAll');
            if (hasPg3Date1) {
                form.action = 'form/createpdf?__title=British+Columbia+Antenatal+Record&__cfgfile=bcar1PrintCfgPg1_2007&__cfgfile=bcar2PrintCfgPg1_2007&__cfgGraphicFile=bcar2PrintGraphCfgPg1_2007&__graphicPage=2&__cfgfile=bcar2PrintCfgPg2_2007&__graphicPage=3&__template=bcarARs1_2007';
            } else {
                form.action = 'form/createpdf?__title=British+Columbia+Antenatal+Record&__cfgfile=bcar1PrintCfgPg1_2007&__cfgfile=bcar2PrintCfgPg1_2007&__cfgGraphicFile=bcar2PrintGraphCfgPg1_2007&__graphicPage=2&__template=bcarARs2_2007';
            }
            form.target = '_blank';
            return true;
        }

        function onPrintAll() {
            setSubmitMode('printAll');
            if (hasPg3Date1) {
                form.action = 'form/createpdf?__title=British+Columbia+Antenatal+Record&__cfgfile=bcar1PrintCfgPg1_2007&__cfgfile=bcar2PrintCfgPg1_2007&__cfgGraphicFile=bcar2PrintGraphCfgPg1_2007&__graphicPage=2&__cfgfile=bcar2PrintCfgPg2_2007&__graphicPage=3&__cfgfile=bcar1PrintCfgPg2_2007&__cfgfile=bcar2PrintCfgScores_2007&__template=bcarAll1_2007';
            } else {
                form.action = 'form/createpdf?__title=British+Columbia+Antenatal+Record&__cfgfile=bcar1PrintCfgPg1_2007&__cfgfile=bcar2PrintCfgPg1_2007&__cfgGraphicFile=bcar2PrintGraphCfgPg1_2007&__graphicPage=2&__cfgfile=bcar1PrintCfgPg2_2007&__cfgfile=bcar2PrintCfgScores_2007&__template=bcarAll2_2007';
            }
            form.target = '_blank';
            return true;
        }

        function popupPage(url, windowName) {
            const props = 'height=700,width=960,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=no,screenX=50,screenY=50,top=20,left=20';
            const popup = window.open(url, windowName, props);
            if (popup && popup.opener == null) {
                popup.opener = window;
            }
        }

        function popupFixedPage(height, width, url) {
            const props = 'height=' + height + ',width=' + width + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=10,screenY=0,top=0,left=0';
            window.open(url, 'planner', props);
        }

        function setupCalendars() {
            if (!window.Calendar || typeof window.Calendar.setup !== 'function') {
                return;
            }
            const defs = pageKey === 'pg1' ? PG1_CALENDARS : PG23_CALENDARS;
            for (const [inputId, ifFormat] of defs) {
                const buttonId = inputId + '_cal';
                if (document.getElementById(inputId) && document.getElementById(buttonId)) {
                    window.Calendar.setup({
                        inputField: inputId,
                        ifFormat: ifFormat,
                        showsTime: false,
                        button: buttonId,
                        singleClick: true,
                        step: 1
                    });
                }
            }
        }

        document.addEventListener('click', function (event) {
            const popupEl = event.target.closest('[data-popup-page]');
            if (popupEl) {
                event.preventDefault();
                popupPage(popupEl.dataset.popupPage, popupEl.dataset.popupName || (pageKey === 'pg1' ? 'ar2' : 'ar1'));
                return;
            }
            const fixedEl = event.target.closest('[data-popup-fixed]');
            if (fixedEl) {
                event.preventDefault();
                popupFixedPage(Number(fixedEl.dataset.popupHeight), Number(fixedEl.dataset.popupWidth), fixedEl.dataset.popupFixed);
                return;
            }
            const actionEl = event.target.closest('[data-action]');
            if (!actionEl) {
                return;
            }
            const action = actionEl.dataset.action;
            if (action === 'save') {
                if (!onSave()) {
                    event.preventDefault();
                }
            } else if (action === 'save-exit') {
                if (!onSaveExit()) {
                    event.preventDefault();
                }
            } else if (action === 'exit') {
                event.preventDefault();
                onExit();
            } else if (action === 'print') {
                if (!onPrint()) {
                    event.preventDefault();
                }
            } else if (action === 'print-risk') {
                if (!onPrintRisk()) {
                    event.preventDefault();
                }
            } else if (action === 'print-scores') {
                if (!onPrintScores()) {
                    event.preventDefault();
                }
            } else if (action === 'print-12') {
                if (!onPrint12()) {
                    event.preventDefault();
                }
            } else if (action === 'print-all') {
                if (!onPrintAll()) {
                    event.preventDefault();
                }
            } else if (action === 'sync-demo') {
                event.preventDefault();
                syncDemo();
            } else if (action === 'calc-epds-score') {
                calcEPDSscore();
            } else if (action === 'show-hide-box') {
                event.preventDefault();
                showHideBox(actionEl.dataset.layer, Number(actionEl.dataset.state));
            } else if (action === 'insert-box') {
                event.preventDefault();
                if (actionEl.dataset.field) {
                    insertBoxToField(actionEl.dataset.value, actionEl.dataset.field, actionEl.dataset.layer);
                } else {
                    insertBoxCurrent(actionEl.dataset.value, actionEl.dataset.layer);
                }
            }
        });

        document.addEventListener('change', function (event) {
            const el = event.target;
            if (el.dataset && el.dataset.action === 'calc-tweak-score') {
                calcTweakScore();
            } else if (el.dataset && el.dataset.convertWeightTarget) {
                convertWeightUnits(field(el.dataset.convertWeightTarget), el.value);
            }
        });

        document.addEventListener('dblclick', function (event) {
            const el = event.target.closest('[data-dblclick]');
            if (!el) {
                return;
            }
            const op = el.dataset.dblclick;
            if (op === 'show-hide-box') {
                showHideBox(el.dataset.layer, Number(el.dataset.state));
            } else if (op === 'show-def') {
                showDef(el.dataset.def, el);
            } else if (op === 'show-deli-box') {
                showDeliBox(el.dataset.layer, Number(el.dataset.state), el);
            } else if (op === 'show-box') {
                showBox(el.dataset.layer, Number(el.dataset.state), el);
            } else if (op === 'show-pg-box') {
                showPGBox(
                    el.dataset.layer,
                    Number(el.dataset.state),
                    el,
                    el.dataset.prefix,
                    Number(el.dataset.origX),
                    Number(el.dataset.origY),
                    Number(el.dataset.deltaY)
                );
            } else if (op === 'cal-by-lmp') {
                calByLMP();
            } else if (op === 'calc-age-at-edd') {
                calcAgeAtEDD();
            } else if (op === 'calc-edd-age') {
                calcEDDAge();
            } else if (op === 'calc-bmi-metric') {
                calcBMIMetric();
            } else if (op === 'calc-bmi') {
                calcBMI(el, field(el.dataset.weightField));
            } else if (op === 'ht-english-to-metric') {
                htEnglish2Metric();
            } else if (op === 'wt-english-to-metric') {
                wtEnglish2Metric(el);
            } else if (op === 'cal-today') {
                calToday(el);
            } else if (op === 'calc-week') {
                calcWeek(el);
            }
        });

        document.addEventListener('mouseover', function (event) {
            const el = event.target.closest('[data-hover-layer]');
            if (el) {
                showHideBox(el.dataset.hoverLayer, 1);
            }
        });

        document.addEventListener('mouseout', function (event) {
            const el = event.target.closest('[data-hover-layer]');
            if (el) {
                showHideBox(el.dataset.hoverLayer, 0);
            }
        });

        setEPDSscores();
        setupCalendars();
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', init);
    } else {
        init();
    }
})();
