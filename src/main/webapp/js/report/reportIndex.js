/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
(function () {
    'use strict';

    function popupPageNew(height, width, targetUrl) {
        const windowProps = 'height=' + height + ',width=' + width
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes';
        const popup = window.open(targetUrl, 'demographicprofile', windowProps);
        if (popup && popup.opener == null) {
            popup.opener = window;
        }
    }

    window.carlosPage.start('report.index', function (form) {
        window.focus();
        if (typeof window.flatpickr !== 'function') {
            return;
        }
        const localeCode = form.dataset.flatpickrLang || 'en';
        let fromPicker;
        let toPicker;

        function syncFrom(selectedDates, dateStr, instance) {
            const fromDate = instance.selectedDates[0];
            const toDate = toPicker.selectedDates[0];
            if (fromDate) {
                toPicker.set('minDate', fromDate);
                if (toDate && toDate < fromDate) {
                    toPicker.setDate(fromDate, true);
                }
            } else {
                toPicker.set('minDate', null);
            }
        }

        function syncTo(selectedDates, dateStr, instance) {
            const toDate = instance.selectedDates[0];
            const fromDate = fromPicker.selectedDates[0];
            if (toDate) {
                fromPicker.set('maxDate', toDate);
                if (fromDate && fromDate > toDate) {
                    fromPicker.setDate(toDate, true);
                }
            } else {
                fromPicker.set('maxDate', null);
            }
        }

        const fromOptions = {dateFormat: 'Y-m-d', allowInput: true, onChange: syncFrom, onClose: syncFrom};
        const toOptions = {dateFormat: 'Y-m-d', allowInput: true, onChange: syncTo, onClose: syncTo};
        if (localeCode !== 'en') {
            fromOptions.locale = localeCode;
            toOptions.locale = localeCode;
        }
        fromPicker = window.flatpickr('#asdate', fromOptions);
        toPicker = window.flatpickr('#aedate', toOptions);

        const btnFrom = document.getElementById('btn-asdate');
        const btnTo = document.getElementById('btn-aedate');
        if (btnFrom) {
            btnFrom.addEventListener('click', function () {
                fromPicker.open();
            });
        }
        if (btnTo) {
            btnTo.addEventListener('click', function () {
                toPicker.open();
            });
        }
    });

    window.carlosPage.on('click', {
        'report.index.openDaySheet': function (link, event) {
            event.preventDefault();
            const form = link.closest('form');
            const ctx = form ? (form.dataset.ctx || '') : '';
            const mode = link.dataset.mode || 'all';
            const providerNo = document.getElementsByName('provider_no')[0]?.value || '';
            const startDate = document.getElementsByName('asdate')[0]?.value || '';
            const endDate = document.getElementsByName('aedate')[0]?.value || '';
            const startTime = document.getElementsByName('sTime')[0]?.value || '';
            const endTime = document.getElementsByName('eTime')[0]?.value || '';
            const rosteredOnly = Boolean(document.getElementById('rosteredOnly')?.checked);
            let targetUrl = ctx + '/report/ViewReportdaysheet?dsmode=' + encodeURIComponent(mode)
                + '&provider_no=' + encodeURIComponent(providerNo)
                + '&sdate=' + encodeURIComponent(startDate)
                + '&edate=' + encodeURIComponent(endDate)
                + '&sTime=' + encodeURIComponent(startTime)
                + '&eTime=' + encodeURIComponent(endTime);
            if (rosteredOnly) {
                targetUrl += '&rosteredStatus=true';
            }
            popupPageNew(600, 750, targetUrl);
        }
    });
}());
