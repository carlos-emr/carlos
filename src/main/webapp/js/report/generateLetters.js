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

    function hasSelectedPatient(form) {
        if (form && form.querySelector('input[name="demos"]:checked')) {
            return true;
        }
        const message = form ? (form.dataset.noPatientsMessage || '') : '';
        if (message) {
            window.alert(message);
        }
        return false;
    }

    window.carlosPage.on('submit', {
        'report.letters.validateSubmit': function (form, event) {
            if (!hasSelectedPatient(form)) {
                event.preventDefault();
            }
        }
    });

    window.carlosPage.on('click', {
        'report.letters.generateEnvelopes': function (button) {
            const form = document.getElementById('listDemographic');
            if (!hasSelectedPatient(form)) {
                return;
            }
            const envelopesUrl = button.dataset.envelopesUrl || '';
            if (!envelopesUrl) {
                return;
            }
            const formData = new FormData(form);
            // Envelopes are a GET download; keep the CSRFGuard token out of the URL, history and logs.
            formData.delete('CSRF-TOKEN');
            window.location.href = envelopesUrl + '?' + new URLSearchParams(formData).toString();
        }
    });
}());
