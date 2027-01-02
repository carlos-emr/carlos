/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
(function () {
    'use strict';

    // Called by the detached Manage Health Care Team popup after updating the family doctor.
    window.popUpData = function (data) {
        if (data) {
            window.location.reload();
        }
    };

    carlosPage.start('form.bpmh', function (rows) {
        const add = document.getElementById('bpmhAddReportedMedication');
        if (!add) {
            return;
        }
        const maxReportedRows = 256;
        function reportedNames() {
            return rows.querySelectorAll('input[name="bpmhReportedMedication"]:not([type="hidden"])');
        }
        function clearRowLimitValidity() {
            for (const flagged of rows.querySelectorAll('[data-bpmh-limit-invalid]')) {
                if (typeof flagged.setCustomValidity === 'function') {
                    flagged.setCustomValidity('');
                }
                flagged.removeAttribute('data-bpmh-limit-invalid');
            }
        }
        function syncAddAvailability() {
            clearRowLimitValidity();
            add.disabled = reportedNames().length >= maxReportedRows;
        }
        rows.addEventListener('click', function (event) {
            const remove = event.target.closest('[data-remove-reported-medication]');
            if (remove) {
                remove.closest('tr').remove();
                syncAddAvailability();
            }
        });
        add.addEventListener('click', function () {
            if (reportedNames().length >= maxReportedRows) {
                syncAddAvailability();
                return;
            }
            const row = document.getElementById('bpmhReportedMedicationTemplate').content.cloneNode(true);
            const name = row.querySelector('[name="bpmhReportedMedication"]');
            rows.append(row);
            syncAddAvailability();
            name.focus();
        });
        const bpmhForm = rows.closest ? rows.closest('form') : null;
        if (bpmhForm) {
            bpmhForm.addEventListener('submit', function (event) {
                clearRowLimitValidity();
                const excess = reportedNames()[maxReportedRows];
                if (excess) {
                    event.preventDefault();
                    excess.setAttribute('data-bpmh-limit-invalid', 'true');
                    excess.setCustomValidity(rows.dataset.rowLimitMessage);
                    excess.reportValidity();
                }
            });
        }
        syncAddAvailability();
    });

    carlosPage.on('click', {
        'form.bpmh.editFamilyDr': function (button) {
            const demographicNo = button.dataset.demographicNo || '';
            const contextPath = button.dataset.contextPath || '';
            const source = contextPath + '/demographic/ViewManageHealthCareTeam?'
                + 'demographicNo=' + encodeURIComponent(demographicNo)
                + '&view=detached'
                + '&element=providerId';
            const windowspecs = 'width=700,height=400,left=-1000,top=-1000, scrollbars=yes, resizable=yes';
            window.open(source, 'manageHealthCareTeam', windowspecs);
        }
    });
}());
