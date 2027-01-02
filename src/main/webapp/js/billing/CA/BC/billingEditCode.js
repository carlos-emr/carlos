/**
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026: extracted from billingEditCode.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    const DEFAULT_ERROR = 'Unable to save billing code. Please verify the values and try again.';

    function editCode(id) {
        document.getElementById('val' + id).style.display = 'none';
        document.getElementById('ival' + id).style.display = '';
        document.getElementById('billservice' + id).style.display = 'none';
        document.getElementById('ibillservice' + id).style.display = '';
        document.getElementById('termdate' + id).style.display = 'none';
        document.getElementById('itermdate' + id).style.display = '';
        document.getElementById('edit' + id).style.display = 'none';
        document.getElementById('save' + id).style.display = '';
    }

    // The save answers each date as the epoch milliseconds of its midnight on the server, or null for a
    // code with no end date. Read it in UTC: in the browser's own zone, a browser west of a UTC server
    // would show the day before (right for any server at or west of UTC, which covers Canada).
    function shownDate(value) {
        if (value === null || value === undefined || value === '') {
            return '';
        }
        if (typeof value === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(value)) {
            return value;
        }
        const d = new Date(typeof value === 'object' ? value.time : value);
        if (isNaN(d.getTime())) {
            return '';
        }
        return d.getUTCFullYear() + '-' + String(d.getUTCMonth() + 1).padStart(2, '0') + '-' + String(d.getUTCDate()).padStart(2, '0');
    }

    function restoreSaveButton(id) {
        document.getElementById('working' + id).style.display = 'none';
        document.getElementById('save' + id).style.display = '';
    }

    async function saveCode(id) {
        const url = 'billingEditCodeSave';
        document.getElementById('save' + id).style.display = 'none';
        document.getElementById('working' + id).style.display = '';

        const params = new URLSearchParams({
            codeId: document.getElementById('id' + id).value,
            id: id,
            val: document.getElementById('ival' + id).value,
            billService: document.getElementById('ibillservice' + id).value,
            termDate: document.getElementById('itermdate' + id).value,
            rand: String(Math.round(Math.random() * 1000000))
        });

        try {
            if (!window.CarlosCsrf) {
                restoreSaveButton(id);
                window.alert(DEFAULT_ERROR);
                return;
            }
            const token = await window.CarlosCsrf.token();
            const response = await window.fetch(url, {
                method: 'POST',
                headers: {
                    'CSRF-TOKEN': token,
                    'X-Requested-With': 'XMLHttpRequest',
                    'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8'
                },
                body: params
            });
            const responseText = await response.text();
            if (!response.ok) {
                restoreSaveButton(id);
                // A refused price is answered with its reason; any other failure has none to show.
                let reason = null;
                try {
                    reason = JSON.parse(responseText).error;
                } catch (_err) {
                    reason = null;
                }
                window.alert(reason || DEFAULT_ERROR);
                return;
            }
            let data;
            try {
                data = JSON.parse(responseText);
            } catch (_err) {
                restoreSaveButton(id);
                window.alert(DEFAULT_ERROR);
                return;
            }
            if (!data || data.id == null) {
                restoreSaveButton(id);
                window.alert(DEFAULT_ERROR);
                return;
            }
            const rowId = data.id;
            document.getElementById('val' + rowId).textContent = data.value;
            document.getElementById('billservice' + rowId).textContent = shownDate(data.billingserviceDate);
            document.getElementById('termdate' + rowId).textContent = shownDate(data.terminationDate);
            document.getElementById('val' + rowId).style.display = '';
            document.getElementById('ival' + rowId).style.display = 'none';
            document.getElementById('billservice' + rowId).style.display = '';
            document.getElementById('ibillservice' + rowId).style.display = 'none';
            document.getElementById('termdate' + rowId).style.display = '';
            document.getElementById('itermdate' + rowId).style.display = 'none';
            document.getElementById('edit' + rowId).style.display = '';
            document.getElementById('working' + rowId).style.display = 'none';
        } catch (_err) {
            restoreSaveButton(id);
            window.alert(DEFAULT_ERROR);
        }
    }

    carlosPage.on('click', {
        'billing.bc.fee.edit': function (link, event) {
            event.preventDefault();
            editCode(link.dataset.rowId);
        },
        'billing.bc.fee.save': function (link, event) {
            event.preventDefault();
            saveCode(link.dataset.rowId);
        }
    });
}());
