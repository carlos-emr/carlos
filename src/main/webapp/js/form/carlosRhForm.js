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

    function getInjectionInformation() {
        const panel = document.getElementById('injectionInfo');
        if (!panel || !settings || !settings.loadInjections) {
            return;
        }
        const params = new URLSearchParams({
            demographicNo: settings.demographicNo,
            id: settings.injectionWorkflowId,
            date: settings.injectionDate,
            rand: String(Math.round(Math.random() * 1000000))
        });
        carlosPage.load(panel, settings.displayAddress + '?' + params.toString()).catch(function () {
            // Keep existing panel state visible if refresh fails.
        });
    }

    async function deleteInjection(idval) {
        const deleteForm = document.getElementById('deleteForm');
        const deleteId = document.getElementById('deleteId');
        if (!deleteForm || !deleteId || !settings) {
            return;
        }
        deleteId.value = idval;
        const csrfFromHelper = window.CarlosCsrf && typeof window.CarlosCsrf.token === 'function'
            ? window.CarlosCsrf.token()
            : '';
        const csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
        const csrfToken = csrfFromHelper || (csrfEl ? csrfEl.value : '');
        const headers = {
            'Content-Type': 'application/x-www-form-urlencoded',
            'X-Requested-With': 'XMLHttpRequest'
        };
        if (csrfToken) {
            headers['CSRF-TOKEN'] = csrfToken;
        }
        try {
            const answer = await fetch(deleteForm.action, {
                method: 'POST',
                credentials: 'same-origin',
                headers: headers,
                body: new URLSearchParams(new FormData(deleteForm)).toString()
            });
            if (!answer.ok) {
                window.alert(settings.notDeletedMessage);
            }
        } catch (_err) {
            window.alert(settings.notDeletedMessage);
        }
        getInjectionInformation();
    }

    function setupCalendars() {
        if (typeof Calendar === 'undefined' || !Calendar.setup) {
            return;
        }
        const fields = [
            {inputField: 'prevDate', button: 'date'},
            {inputField: 'end_date', button: 'date'},
            {inputField: 'dob', button: 'dateOB'},
            {inputField: 'dateOfReferral', button: 'dateOfRefButton'}
        ];
        fields.forEach(function (entry) {
            if (document.getElementById(entry.inputField) && document.getElementById(entry.button)) {
                Calendar.setup({
                    inputField: entry.inputField,
                    ifFormat: '%Y-%m-%d',
                    showsTime: false,
                    button: entry.button,
                    singleClick: true,
                    step: 1
                });
            }
        });
    }

    carlosPage.start('rh.form', function (root) {
        settings = JSON.parse(root.dataset.settings || '{}');
        // Legacy globals expected by form/formScripts.js.
        window.choiceFormat = [6, 7, 8, 9, 12, 13];
        window.allNumericField = [14, 15];
        window.allMatch = null;
        window.refreshInfo = getInjectionInformation;
        window.resizeTo(807, 833);
        setupCalendars();
        if (settings.loadInjections) {
            getInjectionInformation();
        }
    });

    carlosPage.on('click', {
        'rh.add-injection': function () {
            if (!settings) {
                return;
            }
            const params = new URLSearchParams({
                demographic_no: settings.demographicNo,
                workflowId: settings.injectionWorkflowId,
                formId: String(settings.formId)
            });
            window.popup(700, 600, settings.addInjectionAddress + '?' + params.toString(), 'addInjection');
        },
        'rh.delete-injection': function (button) {
            const preventionId = button.dataset.preventionId;
            if (preventionId) {
                deleteInjection(preventionId);
            }
        }
    });
}());
