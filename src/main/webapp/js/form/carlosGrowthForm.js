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

    let settings = null;
    let activeForm = null;
    let defaultAction = '';

    function resetFormAction() {
        if (!activeForm) {
            return;
        }
        activeForm.target = '';
        activeForm.action = defaultAction;
    }

    function isNumber(input) {
        const value = input.value;
        if (settings && settings.mode === 'growthChart') {
            if (value.trim() === '') {
                return true;
            }
            if (isNaN(value) || Number(value) < 0.001) {
                window.alert('Invalid ' + value + ' in field ' + input.name);
                input.focus();
                return false;
            }
            return true;
        }
        for (let i = 0; i < value.length; i++) {
            const c = value.charAt(i);
            if (c === '.') {
                continue;
            }
            if (c < '0' || c > '9') {
                window.alert('Invalid ' + value + ' in field ' + input.name);
                input.focus();
                return false;
            }
        }
        return true;
    }

    function checkAllDates() {
        if (!activeForm) {
            return true;
        }
        const checkWeight = Boolean(settings && settings.mode === 'growthChart');
        let ok = true;
        for (let i = 0; i < activeForm.elements.length; i++) {
            const field = activeForm.elements[i];
            const name = field.name || '';
            if (name.indexOf('age_') >= 0
                    || name.indexOf('stature_') >= 0
                    || (checkWeight && name.indexOf('weight_') >= 0)
                    || name.indexOf('bmi_') >= 0) {
                if (!isNumber(field)) {
                    ok = false;
                }
            }
        }
        return ok;
    }

    function getDataField(name, prefix) {
        if (!activeForm) {
            return '';
        }
        const suffix = name.substring(name.indexOf('_') + 1);
        const targetName = prefix + suffix;
        for (let i = 0; i < activeForm.elements.length; i++) {
            if (activeForm.elements[i].name === targetName) {
                return activeForm.elements[i].value;
            }
        }
        return '';
    }

    function wtEnglish2Metric(source) {
        if (!isNumber(source)) {
            return;
        }
        const weight = source.value;
        const weightM = Math.round(weight * 10 * 0.4536) / 10;
        if (window.confirm('Are you sure you want to change ' + weight + ' pounds to ' + weightM + 'kg?')) {
            source.value = weightM;
        }
    }

    function htEnglish2Metric(source) {
        const raw = source.value;
        if (raw.length > 1 && raw.indexOf("'") > 0) {
            const feet = raw.substring(0, raw.indexOf("'"));
            let inchText = raw.substring(raw.indexOf("'"));
            let inch = 0;
            if (inchText.length > 1) {
                inchText = inchText.charAt(inchText.length - 1) === '"'
                    ? inchText.substring(0, inchText.length - 1)
                    : inchText;
                inch = inchText.substring(1);
            }
            const height = Math.round((Number(feet) * 30.48 + Number(inch) * 2.54) * 10) / 10;
            if (window.confirm('Are you sure you want to change ' + feet + ' feet ' + inch + ' inch(es) to ' + height + 'cm?')) {
                source.value = height;
            }
        } else if (raw.length > 1 && raw.indexOf('"') > 0) {
            const inch = raw.substring(0, raw.indexOf('"'));
            const height = Math.round((Number(inch) * 2.54) * 10) / 10;
            if (window.confirm('Are you sure you want to change ' + inch + ' inch(es) to ' + height + 'cm?')) {
                source.value = height;
            }
        }
    }

    function calcBMIMetric(source) {
        const weight = getDataField(source.name, 'weight_');
        const height = Number(getDataField(source.name, 'stature_')) / 100;
        if (weight !== '' && weight !== '0' && height !== 0 && !isNaN(height)) {
            source.value = Math.round(Number(weight) * 10 / height / height) / 10;
        }
    }

    function parseSlashDate(value) {
        const firstSlash = value.indexOf('/');
        const lastSlash = value.lastIndexOf('/');
        const year = parseInt(value.substring(0, firstSlash), 10);
        const month = parseInt(value.substring(firstSlash + 1, lastSlash), 10) - 1;
        const day = parseInt(value.substring(lastSlash + 1), 10);
        return new Date(year, month, day);
    }

    function calcAge(source) {
        const measuredText = getDataField(source.name, 'date_');
        if (measuredText.length < 10) {
            return;
        }
        const checkDate = parseSlashDate(measuredText);
        let startText = settings ? (settings.dob || '') : '';
        if (settings && settings.mode === 'growth0_36' && activeForm && activeForm.edc && activeForm.edc.value.length > 9) {
            startText = activeForm.edc.value;
        }
        const startDate = parseSlashDate(startText);
        let delta = 0;
        if (checkDate.getUTCHours() !== startDate.getUTCHours()) {
            delta = checkDate.getUTCHours() > startDate.getUTCHours()
                ? -60 * 60 * 1000
                : 60 * 60 * 1000;
        }
        const days = (checkDate.getTime() - startDate.getTime() + delta) / (24 * 60 * 60 * 1000);
        if (settings && settings.mode === 'growthChart') {
            const year = Math.floor(days / 365);
            const tenth = Math.floor((days % 365) / 36.5);
            source.value = year + '.' + tenth;
        } else {
            const month = Math.floor(days / 30.5);
            const tenth = Math.floor(((days % 30.5) / 30.5) * 10);
            source.value = month + '.' + tenth;
        }
    }

    function onSave() {
        if (!activeForm) {
            return false;
        }
        activeForm.submit.value = 'save';
        activeForm.action = defaultAction;
        let ok = checkAllDates();
        if (ok) {
            resetFormAction();
            ok = window.confirm(settings.msgWannaSave);
        }
        return ok;
    }

    function onSaveExit() {
        if (!activeForm) {
            return false;
        }
        activeForm.submit.value = 'exit';
        activeForm.action = "form/SaveFormAndClose";
        let ok = checkAllDates();
        if (ok) {
            resetFormAction();
            activeForm.action = "form/SaveFormAndClose";
            ok = window.confirm(settings.msgSaveExit);
            if (!ok) {
                activeForm.submit.value = 'save';
                activeForm.action = defaultAction;
            }
        }
        return ok;
    }

    function printGrowth0To36(kind, num) {
        if (!checkAllDates() || !activeForm || !settings) {
            return false;
        }
        const girl = Boolean(settings.girl);
        const query = kind === 'head'
            ? '&__title=GrowthCharts&__cfgfile=' + (girl ? 'growthGirlHead0_36Print' : 'growthBoyHead0_36Print')
                + '&__cfgGraphicFile=' + (girl ? 'growthGirlHead0_36Graphic' : 'growthBoyHead0_36Graphic')
                + '&__cfgGraphicFile=' + (girl ? 'growthGirlHead0_36Graphic2' : 'growthBoyHead0_36Graphic2')
                + '&__template=' + (girl ? 'growthGirlHead0_36' : 'growthBoyHead0_36')
            : '&__title=GrowthCharts&__cfgfile=' + (girl ? 'growthGirlLength0_36Print' : 'growthBoyLength0_36Print')
                + '&__cfgGraphicFile=' + (girl ? 'growthGirlLength0_36Graphic' : 'growthBoyLength0_36Graphic')
                + '&__cfgGraphicFile=' + (girl ? 'growthGirlLength0_36Graphic2' : 'growthBoyLength0_36Graphic2')
                + '&__template=' + (girl ? 'growthGirlLength0_36' : 'growthBoyLength0_36');
        activeForm.action = "form/formGrowth0_36Print?print=" + encodeURIComponent(num) + query;
        activeForm.target = '_blank';
        return true;
    }

    function printGrowthChart(kind, num) {
        if (!checkAllDates() || !activeForm || !settings) {
            return false;
        }
        const girl = Boolean(settings.girl);
        const query = kind === 'bmi'
            ? '&__title=GrowthCharts&__cfgfile=' + (girl ? 'growthChartGirlBMIPrint' : 'growthChartBoyBMIPrint')
                + '&__cfgGraphicFile=' + (girl ? 'growthChartGirlGraphicBMI' : 'growthChartBoyGraphicBMI')
                + '&__template=' + (girl ? 'growthChartGirlBMI' : 'growthChartBoyBMI')
            : '&__title=GrowthCharts&__cfgfile=' + (girl ? 'growthChartGirlPrint' : 'growthChartBoyPrint')
                + '&__cfgGraphicFile=' + (girl ? 'growthChartGirlGraphic' : 'growthChartBoyGraphic')
                + '&__cfgGraphicFile=' + (girl ? 'growthChartGirlGraphic2' : 'growthChartBoyGraphic2')
                + '&__template=' + (girl ? 'growthChartGirlStatureWeight' : 'growthChartBoyStatureWeight');
        activeForm.action = "form/formGrowthChartPrint?print=" + encodeURIComponent(num) + query;
        activeForm.target = '_blank';
        return true;
    }

    function setupCalendars(count, includeEdc) {
        if (typeof Calendar === 'undefined' || !Calendar.setup) {
            return;
        }
        for (let i = 1; i <= count; i++) {
            const inputId = 'date_' + i;
            const buttonId = 'date_' + i + '_cal';
            if (document.getElementById(inputId) && document.getElementById(buttonId)) {
                Calendar.setup({inputField: inputId, ifFormat: '%Y/%m/%d', showsTime: false, button: buttonId});
            }
        }
        if (includeEdc && document.getElementById('edc') && document.getElementById('edc_cal')) {
            Calendar.setup({inputField: 'edc', ifFormat: '%Y/%m/%d', showsTime: false, button: 'edc_cal'});
        }
    }

    carlosPage.start('growth.form', function (form) {
        activeForm = form;
        defaultAction = form.action;
        settings = JSON.parse(form.dataset.settings || '{}');
        if (typeof window.setfocus === 'function') {
            window.setfocus();
        }
        setupCalendars(Number(settings.calendarRows || 0), settings.mode === 'growth0_36');
    });

    carlosPage.start('growth.print', function (form) {
        window.setTimeout(function () {
            HTMLFormElement.prototype.submit.call(form);
        }, 1000);
    });

    carlosPage.on('click', {
        'growth.save': function (_button, event) {
            if (!onSave()) {
                event.preventDefault();
            }
        },
        'growth.save-exit': function (_button, event) {
            if (!onSaveExit()) {
                event.preventDefault();
            }
        },
        'growth.exit': function (_button, event) {
            event.preventDefault();
            if (typeof window.onExit === 'function') {
                window.onExit();
            }
        },
        'growth.print-length': function (button, event) {
            if (!printGrowth0To36('length', button.dataset.printNum || '1')) {
                event.preventDefault();
            }
        },
        'growth.print-head': function (button, event) {
            if (!printGrowth0To36('head', button.dataset.printNum || '15')) {
                event.preventDefault();
            }
        },
        'growth.print-stature-weight': function (button, event) {
            if (!printGrowthChart('statureWeight', button.dataset.printNum || '1')) {
                event.preventDefault();
            }
        },
        'growth.print-bmi': function (button, event) {
            if (!printGrowthChart('bmi', button.dataset.printNum || '1')) {
                event.preventDefault();
            }
        }
    });

    carlosPage.on('dblclick', {
        'growth.calc-age': function (input) {
            calcAge(input);
        },
        'growth.wt-english-to-metric': function (input) {
            wtEnglish2Metric(input);
        },
        'growth.ht-english-to-metric': function (input) {
            htEnglish2Metric(input);
        },
        'growth.calc-bmi': function (input) {
            calcBMIMetric(input);
        }
    });
}());
