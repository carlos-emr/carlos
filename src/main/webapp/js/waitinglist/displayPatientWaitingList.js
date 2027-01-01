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
 * Modifications by CARLOS Contributors, 2026: derived from DisplayPatientWaitingList.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let removeUrl = '';
    let confirmRemoveMessage = '';

    function appendCsrfToken(form) {
        var csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
        if (csrfEl) {
            var csrfInput = document.createElement('input');
            csrfInput.type = 'hidden';
            csrfInput.name = 'CSRF-TOKEN';
            csrfInput.value = csrfEl.value;
            form.appendChild(csrfInput);
        } else {
            console.warn('CSRF token not found on page; form submission may be rejected by server.');
        }
    }

    function removePatient(demographicNo, waitingList) {
        if (!window.confirm(confirmRemoveMessage)) {
            return;
        }
        var form = document.createElement('form');
        form.method = 'post';
        form.action = removeUrl;
        form.target = 'removeWaitingList';
        var fields = {listId: waitingList, demographicNo: demographicNo};
        for (var key in fields) {
            if (!Object.prototype.hasOwnProperty.call(fields, key)) {
                continue;
            }
            var input = document.createElement('input');
            input.type = 'hidden';
            input.name = key;
            input.value = fields[key];
            form.appendChild(input);
        }
        appendCsrfToken(form);
        document.body.appendChild(form);
        window.open('', 'removeWaitingList', 'height=50,width=50,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=0,left=0');
        form.submit();
        document.body.removeChild(form);
    }

    carlosPage.start('waitinglist.patientList', function (root) {
        removeUrl = root.dataset.removeUrl || '';
        confirmRemoveMessage = root.dataset.confirmRemove || '';
    });

    carlosPage.on('click', {
        'waitinglist.removePatient': function (control, event) {
            event.preventDefault();
            removePatient(control.dataset.patient || '', control.dataset.listId || '');
        }
    });
}());
