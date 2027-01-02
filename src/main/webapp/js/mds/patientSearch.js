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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Derived from WEB-INF/jsp/oscarMDS/PatientSearch.jsp.
 */
(function () {
    'use strict';

    let settings = {};

    function showMatchError(status) {
        const errorDiv = document.getElementById('patientMatchError');
        const errorMsg = document.getElementById('patientMatchErrorMessage');
        if (!errorDiv || !errorMsg) {
            return;
        }
        errorMsg.textContent = status === 409 ? (settings.assignmentConflict || '') : (settings.patientMatchError || '');
        errorDiv.hidden = false;
        errorDiv.scrollIntoView({behavior: 'smooth', block: 'nearest'});
    }

    function selectPatient(demoNo) {
        const labNo = settings.labNo || '';
        const labType = settings.labType || '';
        return carlosPage.send(settings.matchUrl, {
            labNo: labNo,
            labType: labType,
            assignmentRevision: settings.assignmentRevision || '',
            demographicNo: demoNo
        }).then((response) => response.json()).then((result) => {
            if (!result || result.success !== true) {
                throw new Error('PatientMatch did not confirm success');
            }
            const opener = carlosPage.opener();
            if (opener && typeof opener.updateLabDemoStatus === 'function') {
                try {
                    opener.updateLabDemoStatus(labNo);
                } catch (_ignored) {
                    // Opener may have navigated away.
                }
            }
            if (typeof BroadcastChannel !== 'undefined') {
                try {
                    const matchChannel = new BroadcastChannel('lab-patient-match-' + (settings.contextPath || ''));
                    matchChannel.postMessage({type: 'patient-matched', labNo: labNo, labType: labType});
                    matchChannel.close();
                } catch (_ignored) {
                    console.warn('Patient match saved; the lab view refresh notification was unavailable.');
                }
                try {
                    const bc = new BroadcastChannel('inboxhub-refresh');
                    bc.postMessage('refresh');
                    bc.close();
                } catch (_ignored) {
                    // Refresh notification is best-effort.
                }
            }
            window.close();
        }).catch((error) => {
            console.error('Patient match error:', error);
            showMatchError(error && error.status);
        });
    }

    function openAddPatient() {
        const addPatientForm = document.getElementById('addPatientForm');
        if (!addPatientForm) {
            return;
        }
        const originalTarget = addPatientForm.getAttribute('target');
        const popup = window.open('', 'addNewPatient', 'scrollbars=yes,resizable=yes,width=900,height=700');
        try {
            if (!popup) {
                addPatientForm.removeAttribute('target');
            } else {
                addPatientForm.target = 'addNewPatient';
            }
            addPatientForm.submit();
        } finally {
            if (originalTarget !== null) {
                addPatientForm.setAttribute('target', originalTarget);
            } else {
                addPatientForm.removeAttribute('target');
            }
        }
        if (popup && !popup.closed) {
            popup.focus();
        }
    }

    // Legacy addName compatibility (kept for older callers).
    window.addName = function (lastname, firstname, chartno) {
        let from = settings.from || '';
        if (!from.startsWith('/') || from.startsWith('//')) {
            from = settings.searchUrl || '';
        }
        const addform = document.getElementById('addform');
        if (!addform) {
            return;
        }
        addform.method = 'post';
        addform.action = from;

        const setHidden = (name, value) => {
            let input = addform.querySelector('input[name="' + name + '"]');
            if (!input) {
                input = document.createElement('input');
                input.type = 'hidden';
                input.name = name;
                addform.appendChild(input);
            }
            input.value = value;
        };
        setHidden('name', lastname + ',' + firstname);
        setHidden('chart_no', chartno);
        setHidden('bFirstDisp', 'false');
        addform.submit();
    };

    carlosPage.start('mds.patientSearch', (root) => {
        settings = {
            contextPath: root.dataset.contextPath || '',
            matchUrl: root.dataset.matchUrl || '',
            searchUrl: root.dataset.searchUrl || '',
            from: root.dataset.from || '',
            labNo: root.dataset.labNo || '',
            labType: root.dataset.labType || '',
            assignmentRevision: root.dataset.assignmentRevision || '',
            dataTableLanguageUrl: root.dataset.dataTableLanguageUrl || '',
            dobFormat: root.dataset.dobFormat || '',
            assignmentConflict: root.dataset.assignmentConflict || '',
            patientMatchError: root.dataset.patientMatchError || ''
        };
        try {
            window.resizeTo(1200, 800);
        } catch (_ignored) {
            // Popup resize may be disallowed by browser settings.
        }
        const kwField = document.getElementById('keyword');
        if (kwField) {
            kwField.focus();
            kwField.select();
        }
        if (document.getElementById('patientsTable') && typeof window.jQuery === 'function') {
            window.jQuery('#patientsTable').DataTable({
                language: {
                    url: settings.dataTableLanguageUrl || ''
                },
                pageLength: 25,
                order: [[1, 'asc']],
                columnDefs: [
                    {orderable: false, targets: 0}
                ]
            });
        }
    });

    carlosPage.on('submit', {
        'mds.patientSearch.validate': (form, event) => {
            const radios = form.elements.search_mode;
            const list = radios && typeof radios.length === 'number' ? Array.from(radios) : (radios ? [radios] : []);
            const dobChecked = list.some((radio) => radio.checked && radio.value === 'search_dob');
            if (!dobChecked) {
                return;
            }
            const kwField = document.getElementById('keyword');
            if (!kwField) {
                return;
            }
            let dob = kwField.value;
            if (dob.length === 8 && /^\d{8}$/.test(dob)) {
                dob = dob.substring(0, 4) + '-' + dob.substring(4, 6) + '-' + dob.substring(6, 8);
                kwField.value = dob;
            }
            const dobPattern = /^(\d{4})-(0[1-9]|1[0-2])-(0[1-9]|[12]\d|3[01])$/;
            const parts = kwField.value.match(dobPattern);
            if (!parts) {
                window.alert(settings.dobFormat || '');
                event.preventDefault();
                return;
            }
            const year = parseInt(parts[1], 10);
            const month = parseInt(parts[2], 10);
            const day = parseInt(parts[3], 10);
            const currentYear = new Date().getFullYear();
            if (year < 1900 || year > currentYear + 1
                    || (month === 2 && day > 29)
                    || ([4, 6, 9, 11].indexOf(month) !== -1 && day > 30)) {
                window.alert(settings.dobFormat || '');
                event.preventDefault();
            }
        }
    });

    carlosPage.on('click', {
        'mds.patientSearch.loadMore': () => {
            const form = document.getElementById('loadMoreForm');
            if (form) {
                form.submit();
            }
        },
        'mds.patientSearch.select': (control, event) => {
            if (control.tagName === 'BUTTON') {
                event.stopPropagation();
            }
            selectPatient(control.dataset.demoNo || '');
        },
        'mds.patientSearch.addNew': () => {
            openAddPatient();
        }
    });
}());
