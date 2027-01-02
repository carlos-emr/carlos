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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/schedule/scheduleflipview.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let config = {
        flipUrl: '',
        addApptUrl: '',
        originalPage: '',
        startDate: '',
        demographicNo: '',
        providerNo: '',
        confirmBooking: '',
        sameDay: '',
        sameWeek: '',
        onCallUrgentConfirm: ''
    };

    carlosPage.start('schedule.flipView', (body) => {
        config = {
            flipUrl: body.dataset.flipUrl || '',
            addApptUrl: body.dataset.addApptUrl || '',
            originalPage: body.dataset.originalPage || '',
            startDate: body.dataset.startDate || '',
            demographicNo: body.dataset.demographicNo || '',
            providerNo: body.dataset.providerNo || '',
            confirmBooking: body.dataset.msgConfirmBooking || '',
            sameDay: body.dataset.msgSameDay || '',
            sameWeek: body.dataset.msgSameWeek || '',
            onCallUrgentConfirm: body.dataset.msgOnCallConfirm || ''
        };
    });

    // The patient being booked (from the waiting list) is kept across provider changes.
    function changeProvider(providerNo) {
        const params = new URLSearchParams();
        params.set('originalpage', config.originalPage);
        params.set('provider_no', providerNo);
        if (config.startDate) {
            params.set('startDate', config.startDate);
        }
        if (config.demographicNo) {
            params.set('demographic_no', config.demographicNo);
        }
        window.location.href = config.flipUrl + '?' + params.toString();
    }

    function openBooking(dataset) {
        const params = new URLSearchParams();
        params.set('demographic_no', config.demographicNo);
        params.set('provider_no', config.providerNo);
        params.set('bFirstDisp', 'true');
        params.set('year', dataset.year || '');
        params.set('month', dataset.month || '');
        params.set('day', dataset.day || '');
        params.set('start_time', dataset.startTime || '');
        params.set('end_time', dataset.endTime || '');
        params.set('duration', dataset.duration || '');
        popupPage(360, 680, config.addApptUrl + '?' + params.toString());
    }

    function bookSlot(button) {
        const dataset = button.dataset;
        const doConfirm = dataset.confirm || '';
        const allowDay = dataset.allowDay || '';
        const allowWeek = dataset.allowWeek || '';
        if (doConfirm === 'Yes') {
            if (window.confirm(config.confirmBooking)) {
                openBooking(dataset);
            }
        } else if (doConfirm === 'Day') {
            if (allowDay === 'No') {
                window.alert(config.sameDay);
            } else {
                openBooking(dataset);
            }
        } else if (doConfirm === 'Wk') {
            if (allowWeek === 'No') {
                window.alert(config.sameWeek);
            } else {
                openBooking(dataset);
            }
        } else if (doConfirm === 'Onc') {
            if (allowDay === 'No') {
                if (window.confirm(config.onCallUrgentConfirm)) {
                    openBooking(dataset);
                }
            } else {
                openBooking(dataset);
            }
        } else {
            openBooking(dataset);
        }
    }

    carlosPage.on('change', {
        'schedule.flipSelectProvider': (select) => {
            if (select.selectedIndex >= 0) {
                changeProvider(select.options[select.selectedIndex].value);
            }
        }
    });

    carlosPage.on('click', {
        'schedule.flipBookSlot': (button) => bookSlot(button)
    });
}());
