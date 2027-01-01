/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
/**
 * Client-side interaction for lab/CA/BC/index.jsp (PathNet patient linking).
 */
(function () {
    'use strict';

    let demoSelectBaseUrl = '';
    let reportBaseUrl = '';

    carlosPage.start('lab.pathNetIndex', (form) => {
        demoSelectBaseUrl = form.dataset.demoSelectUrl || '';
        reportBaseUrl = form.dataset.reportUrl || '';
        window.name = 'LabIndex';
    });

    // Called by the patient picker popup (lab/CA/BC/demo_select.jsp).
    window.selectPathnetPatient = (pid, demographic) => {
        const form = document.getElementById('patientLinkForm');
        if (!form) return;
        form.elements.pid.value = pid;
        form.elements.demo_id.value = demographic;
        for (const checkbox of form.querySelectorAll('input[name="chk"]')) {
            if (checkbox.value === String(pid)) {
                checkbox.checked = false;
            }
        }
        form.requestSubmit();
    };

    carlosPage.on('click', {
        'lab.pathNetIndex.openDemo': (button) => {
            const pid = button.dataset.pid || '';
            const demo = window.open(
                demoSelectBaseUrl + '?pid=' + encodeURIComponent(pid),
                'Patients',
                'height=500,width=750,scrollbars=1,toolbar=0,status=1,menubar=0,location=0,directories=0,resizable=1'
            );
            if (demo) demo.focus();
        },
        'lab.pathNetIndex.openReport': (control, event) => {
            event.preventDefault();
            const pid = control.dataset.pid || '';
            const lab = window.open(
                reportBaseUrl + '?pid=' + encodeURIComponent(pid),
                'Lab',
                'height=500,width=900,scrollbars=1,toolbar=0,status=1,menubar=0,location=0,directories=0,resizable=1'
            );
            if (lab) lab.focus();
        }
    });
}());
