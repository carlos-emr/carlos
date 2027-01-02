/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/schedule/scheduletemplateapplying.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    const WEEKDAYS = [
        { day: '1', key: 'sun', tag: 'SUN', addrTag: 'A7' },
        { day: '2', key: 'mon', tag: 'MON', addrTag: 'A1' },
        { day: '3', key: 'tue', tag: 'TUE', addrTag: 'A2' },
        { day: '4', key: 'wed', tag: 'WED', addrTag: 'A3' },
        { day: '5', key: 'thu', tag: 'THU', addrTag: 'A4' },
        { day: '6', key: 'fri', tag: 'FRI', addrTag: 'A5' },
        { day: '7', key: 'sat', tag: 'SAT', addrTag: 'A6' }
    ];

    let settings = null;

    function syncSiteColor(select) {
        if (!select || select.selectedIndex < 0) {
            return;
        }
        const selected = select.options[select.selectedIndex];
        select.style.backgroundColor = selected ? selected.style.backgroundColor : '';
    }

    carlosPage.start('schedule.templateApplying', (form) => {
        settings = JSON.parse(form.dataset.settings || '{}');
        for (const select of form.querySelectorAll('select[data-multisite-select="true"]')) {
            syncSiteColor(select);
        }
    });

    async function displayTemplate(select) {
        const preview = document.getElementById('template');
        if (!preview || !settings) {
            return;
        }
        preview.replaceChildren();
        if (select.selectedIndex < 0) {
            return;
        }
        const params = new URLSearchParams();
        params.set('name', select.value);
        params.set('providerid', settings.providerNo);
        const url = settings.displayTemplateUrl + '?' + params.toString();
        try {
            await carlosPage.load(preview, url);
        } catch {
            preview.textContent = settings.messages.previewUnavailable;
        }
    }

    function selectRule(select) {
        if (!settings || select.selectedIndex < 0) {
            return;
        }
        const params = new URLSearchParams();
        params.set('provider_no', settings.providerNo);
        params.set('provider_name', settings.providerName);
        params.set('sdate', select.options[select.selectedIndex].value);
        window.location.href = settings.templateApplyingUrl + '?' + params.toString();
    }

    function setFormValue(form, name, value) {
        const controls = Array.prototype.slice.call(form.elements).filter(function (control) {
            return control.name === name;
        });
        if (controls.length > 0) {
            controls[0].value = value;
            for (let i = 1; i < controls.length; i++) {
                if (controls[i].type === 'hidden') {
                    controls[i].parentNode.removeChild(controls[i]);
                }
            }
            return;
        }
        const input = document.createElement('input');
        input.type = 'hidden';
        input.name = name;
        input.value = value;
        form.appendChild(input);
    }

    function onBtnDelete() {
        if (!settings || !window.confirm(settings.messages.msgDeleteConfirmation)) {
            return;
        }
        const form = document.forms['schedule'];
        if (!form) {
            return;
        }
        const select = form.elements['select'];
        if (!select || select.selectedIndex < 0) {
            return;
        }
        form.method = 'post';
        form.action = settings.deleteUrl;
        setFormValue(form, 'provider_no', settings.providerNo);
        setFormValue(form, 'provider_name', settings.providerName);
        setFormValue(form, 'sdate', select.options[select.selectedIndex].value);
        form.submit();
    }

    function checkDate(y, m, d) {
        const days = [31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31];
        const year = parseInt(y, 10);
        const month = parseInt(m, 10);
        const day = parseInt(d, 10);
        if (isNaN(year) || isNaN(month) || isNaN(day)) {
            return false;
        }
        if ((year % 4 === 0 && year % 100 !== 0) || (year % 4 === 0 && year % 100 === 0 && year % 400 === 0)) {
            days[1] = 29;
        }
        return !(year < 1970 || month < 1 || month > 12 || day < 1 || day > days[month - 1]);
    }

    function onChangeStartDate(form) {
        if (!settings || !form) {
            return;
        }
        if (!checkDate(form.syear.value, form.smonth.value, form.sday.value)) {
            window.alert(settings.messages.msgIncorrectOutput);
        }
    }

    function onChangeEndDate(form) {
        if (!settings || !form) {
            return;
        }
        if (!checkDate(form.eyear.value, form.emonth.value, form.eday.value)) {
            window.alert(settings.messages.msgIncorrectOutput);
        }
    }

    function onAlternate(checkbox) {
        const url = new URL(window.location.href);
        if (!url.searchParams.has('bFirstDisp')) {
            url.searchParams.set('bFirstDisp', '0');
        }
        if (checkbox.checked) {
            url.searchParams.set('alternate', 'checked');
        } else {
            url.searchParams.delete('alternate');
        }
        window.location.href = url.toString();
    }

    function buildWeekData(form, weekB) {
        const checkSuffix = weekB ? '2' : '';
        const numSuffix = weekB ? '2' : '1';
        let days = '';
        let hours = '';
        for (const weekday of WEEKDAYS) {
            const checkbox = form.elements['check' + weekday.key + checkSuffix];
            const fromInput = form.elements[weekday.key + 'from' + numSuffix];
            if (!checkbox || !checkbox.checked || !fromInput) {
                continue;
            }
            days += weekday.day + ' ';
            hours += '<' + weekday.tag + '>' + fromInput.value + '</' + weekday.tag + '>';
            if (settings && settings.moreAddr) {
                const addrSelect = form.elements[weekday.key + 'addr' + numSuffix];
                if (addrSelect && addrSelect.selectedIndex >= 0) {
                    hours += '<' + weekday.addrTag + '>'
                        + addrSelect.options[addrSelect.selectedIndex].text
                        + '</' + weekday.addrTag + '>';
                }
            }
        }
        return { days, hours };
    }

    function addDataString(form) {
        const data = buildWeekData(form, false);
        form.day_of_week.value = data.days;
        form.avail_hour.value = data.hours;
    }

    function addDataStringB(form) {
        const data = buildWeekData(form, true);
        form.day_of_weekB.value = data.days;
        form.avail_hourB.value = data.hours;
    }

    function validateScheduleForm(form) {
        const messages = settings.messages;
        if (form.syear.value === '' || form.smonth.value === '' || form.sday.value === ''
                || form.eyear.value === '' || form.emonth.value === '' || form.eday.value === '') {
            window.alert(messages.msgInputDate);
            return false;
        }
        if (!checkDate(form.syear.value, form.smonth.value, form.sday.value)
                || !checkDate(form.eyear.value, form.emonth.value, form.eday.value)) {
            window.alert(messages.msgInputCorrectDate);
            return false;
        }
        const sDate = new Date(form.syear.value, form.smonth.value - 1, form.sday.value);
        const eDate = new Date(form.eyear.value, form.emonth.value - 1, form.eday.value);
        if (sDate > eDate) {
            window.alert(messages.msgDateOrder);
            return false;
        }
        const isAlternate = form.available.value === 'A';
        if ((!isAlternate && form.day_of_week.value === '')
                || (isAlternate && form.day_of_week.value === '' && form.day_of_weekB.value === '')) {
            window.alert(messages.msgSelectDay);
            return false;
        }
        return true;
    }

    function copyTemplate(button) {
        const form = button.form;
        if (!form) {
            return;
        }
        const target = form.elements[button.dataset.target];
        const templateList = form.elements['mytemplate'];
        if (target && templateList && templateList.selectedIndex > -1) {
            target.value = templateList.value;
        }
    }

    carlosPage.on('change', {
        'schedule.selectRule': (select) => selectRule(select),
        'schedule.checkStartDate': (input) => onChangeStartDate(input.form),
        'schedule.checkEndDate': (input) => onChangeEndDate(input.form),
        'schedule.syncSiteColor': (select) => syncSiteColor(select)
    });

    carlosPage.on('click', {
        'schedule.deletePeriod': () => onBtnDelete(),
        'schedule.toggleAlternate': (checkbox) => onAlternate(checkbox),
        'schedule.toggleDay': (checkbox) => {
            if (checkbox.form) {
                addDataString(checkbox.form);
            }
        },
        'schedule.copyTemplate': (button) => copyTemplate(button),
        'schedule.displayTemplate': (select) => {
            displayTemplate(select);
        }
    });

    carlosPage.on('submit', {
        'schedule.applyTemplate': (form, event) => {
            if (!settings) {
                return;
            }
            if (settings.alternate) {
                addDataStringB(form);
            }
            addDataString(form);
            if (!validateScheduleForm(form)) {
                event.preventDefault();
            }
        }
    });
}());
