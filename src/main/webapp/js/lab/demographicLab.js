/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
/**
 * Client-side interaction for lab/DemographicLab.jsp (patient lab list and unmatched lab picker).
 *
 * DEF-084: posts the selected rows as JSON string in {@code flaggedLabs} matching
 * {@code FileLabsController#fileSelection} ({@code {"files": ["<id>:<TYPE>", ...]}}).
 */
(function () {
    'use strict';

    let settings = {};
    let statusOutput = null;

    carlosPage.start('lab.demographicLab', (root) => {
        settings = JSON.parse(root.dataset.settings || '{}');
        statusOutput = document.getElementById('labListStatus');
    });

    function showStatus(text) {
        if (statusOutput) {
            statusOutput.textContent = text;
        }
    }

    function selectedBoxes() {
        return [...document.querySelectorAll('input[name="flaggedLabs"]:checked')];
    }

    function failureMessage(error) {
        if (error && error.status === 401) {
            return settings.sessionEndedMessage || 'Your session has ended. Sign in again and try again.';
        }
        if (error && error.status === 403) {
            return settings.filingRefusedMessage
                || 'The selected items were not filed. Refresh the inbox and try again.';
        }
        if (error && error.status >= 400 && error.status < 500) {
            return settings.filingFailedMessage || 'The selected items were not filed. Please try again.';
        }
        return settings.filingUnconfirmedMessage
            || 'It could not be confirmed whether the selected items were filed. Refresh the inbox before trying again.';
    }

    carlosPage.on('change', {
        'lab.demographicLab.checkAll': (checkbox) => {
            const form = checkbox.form;
            if (!form) return;
            for (const box of form.querySelectorAll('input[name="flaggedLabs"]')) {
                box.checked = checkbox.checked;
            }
        }
    });

    carlosPage.on('click', {
        'lab.demographicLab.forward': () => {
            if (selectedBoxes().length === 0) {
                window.alert(settings.selectOneLabMessage || 'Please select at least one lab to be reassigned.');
                return;
            }
            const popup = window.open(
                settings.selectProviderUrl,
                'providerselect',
                'height=397,width=700,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes'
            );
            if (popup) popup.focus();
        },
        'lab.demographicLab.file': async () => {
            const checked = selectedBoxes();
            const files = checked.map((box) => box.value + ':' + (box.dataset.labType || ''));
            if (files.length === 0) {
                return;
            }
            showStatus('');
            try {
                const response = await carlosPage.send(
                    settings.fileAddress,
                    {flaggedLabs: JSON.stringify({files})}
                );
                const result = await response.json();
                if (!result || result.success !== true) {
                    showStatus(settings.filingUnconfirmedMessage
                        || 'It could not be confirmed whether the selected items were filed. Refresh the inbox before trying again.');
                    return;
                }
                for (const box of checked) {
                    box.checked = false;
                    const row = box.closest('tr');
                    if (row) row.remove();
                }
                const checkAll = document.getElementById('checkA');
                if (checkAll) checkAll.checked = false;
                window.location.reload();
            } catch (error) {
                showStatus(failureMessage(error));
            }
        }
    });
}());
