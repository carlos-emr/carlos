/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = {};

    function resizeHostIframe() {
        if (window.parent && window.parent.parent && typeof window.parent.parent.resizeIframe === 'function') {
            const height = window.jQuery
                ? window.jQuery('html').height()
                : document.documentElement.scrollHeight;
            window.parent.parent.resizeIframe(height);
        }
    }

    function initReport(root) {
        try {
            settings = JSON.parse(root.dataset.settings || '{}');
        } catch (err) {
            settings = {};
        }

        if (window.Calendar && typeof window.Calendar.setup === 'function') {
            if (document.getElementById('startDate') && document.getElementById('SCal')) {
                window.Calendar.setup({
                    inputField: 'startDate',
                    ifFormat: '%Y-%m-%d',
                    showsTime: false,
                    button: 'SCal',
                    singleClick: true,
                    step: 1
                });
            }
            if (document.getElementById('endDate') && document.getElementById('ECal')) {
                window.Calendar.setup({
                    inputField: 'endDate',
                    ifFormat: '%Y-%m-%d',
                    showsTime: false,
                    button: 'ECal',
                    singleClick: true,
                    step: 1
                });
            }
        }

        if (settings.invalidDate) {
            window.alert(settings.invalidDateMessage || 'Invalid Start/End dates');
        }

        resizeHostIframe();
    }

    function initDetail() {
        resizeHostIframe();
    }

    window.carlosPage.start('eform.fieldNoteReport', initReport);
    window.carlosPage.start('eform.fieldNoteDetail', initDetail);

    window.carlosPage.on('click', {
        'eform.fieldNoteSelectPage': (button) => {
            window.location.href = button.dataset.href || 'fieldnoteselect';
        },
        'eform.fieldNoteReportPage': (button) => {
            window.location.href = button.dataset.href || 'fieldnotereport';
        },
        'eform.fieldNoteSubmit': () => {
            const form = document.forms.fieldNoteReportForm;
            if (form) {
                form.action = '';
                form.submit();
            }
        },
        'eform.fieldNoteReset': () => {
            const form = document.forms.fieldNoteReportForm;
            if (!form) {
                return;
            }
            if (settings.dateStartDefault) {
                form.date_start.value = settings.dateStartDefault;
            }
            if (settings.dateEndDefault) {
                form.date_end.value = settings.dateEndDefault;
            }
            form.action = '';
            form.submit();
        },
        'eform.fieldNoteShowSupervisors': () => {
            const table = document.getElementById('supervisorReport');
            const button = document.getElementById('supervisorReportButton');
            if (table) {
                table.style.display = 'table';
            }
            if (button) {
                button.style.display = 'none';
            }
        },
        'eform.fieldNoteHideSupervisors': () => {
            const table = document.getElementById('supervisorReport');
            const button = document.getElementById('supervisorReportButton');
            if (table) {
                table.style.display = 'none';
            }
            if (button) {
                button.style.display = 'inline';
            }
        },
        'eform.fieldNoteResidentAction': (button) => {
            const form = document.forms.fieldNoteReportForm;
            if (!form) {
                return;
            }
            const method = button.dataset.method || 'view';
            form.residentId.value = button.dataset.residentId || '';
            form.residentName.value = button.dataset.residentName || '';
            form.action = method === 'view' ? 'fieldnotereportdetail' : 'DownloadFieldNoteReport';
            if (method === 'view') {
                form.target = '_blank';
            }
            form.submit();
            form.target = '_self';
        },
        'eform.fieldNoteUnselect': (link, event) => {
            event.preventDefault();
            const form = document.forms.unselectFieldNoteForm;
            if (form) {
                form.unselect_eform.value = link.dataset.fid || '';
                form.submit();
            }
        }
    });
}());
