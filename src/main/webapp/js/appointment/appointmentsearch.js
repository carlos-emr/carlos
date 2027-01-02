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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/appointment/appointmentsearch.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function popupPage2(varpage, windowname, vheight, vwidth) {
        const name = typeof windowname !== 'undefined' ? windowname : 'apptProviderSearch';
        const height = typeof vheight !== 'undefined' ? vheight : '700px';
        const width = typeof vwidth !== 'undefined' ? vwidth : '1024px';
        const page = String(varpage);
        const windowProps = 'height=' + height + ',width=' + width
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=0,left=0';
        const popup = window.open(page, name, windowProps);
        if (popup !== null) {
            if (popup.opener === null) {
                popup.opener = self;
            }
            popup.focus();
        }
    }

    carlosPage.on('submit', {
        'appointmentsearch.validate': (form, event) => {
            const startTime = Number.parseInt(form.elements['startTime'].value, 10);
            const endTime = Number.parseInt(form.elements['endTime'].value, 10);
            if (startTime >= endTime) {
                window.alert(form.dataset.invalidTimeText || '');
                event.preventDefault();
            }
        }
    });

    carlosPage.on('click', {
        'appointmentsearch.dismissAlert': (button) => {
            const alertBanner = button.closest('.alert');
            if (alertBanner) {
                alertBanner.style.display = 'none';
            }
        },
        'appointmentsearch.back': () => {
            const opener = carlosPage.opener();
            if (opener) {
                try {
                    opener.location.reload();
                } catch {
                    // The opener may be closed or cross-origin.
                }
            }
            window.close();
        },
        'appointmentsearch.selectSlot': (row) => {
            const baseUrl = row.closest('table')?.dataset.addUrl || '';
            if (!baseUrl) {
                return;
            }
            const params = new URLSearchParams({
                provider_no: row.dataset.providerNo || '',
                year: row.dataset.year || '',
                month: row.dataset.month || '',
                day: row.dataset.day || '',
                start_time: row.dataset.startTime || '',
                end_time: row.dataset.endTime || '',
                duration: row.dataset.duration || ''
            });
            popupPage2(baseUrl + '?' + params.toString(), 'appointment', 800, 780);
        }
    });
}());
