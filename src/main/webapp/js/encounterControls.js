/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
(function () {
    'use strict';

    document.addEventListener('error', function (event) {
        const image = event.target;
        if (image.dataset?.fallback) {
            const fallback = image.dataset.fallback;
            delete image.dataset.fallback;
            image.src = fallback;
        }
    }, true);

    document.addEventListener('change', function (event) {
        if (event.target.id === 'reloadDiv') updateDiv();
    });
    document.addEventListener('dblclick', function (event) {
        if (event.target.matches('[data-clear-date]')) event.target.value = '';
    });
    document.addEventListener('submit', function (event) {
        if (event.target.id === 'frmPrintOps' ||
                (event.target.id === 'frmIssueNotes' && updateCPPNote() === false)) {
            event.preventDefault();
        }
    });
    document.addEventListener('click', function (event) {
        const control = event.target.closest('[data-encounter-action], [data-print-info], [data-upload-url]');
        if (!control) return;
        const data = control.dataset;
        if (data.uploadUrl) {
            popupUploadPage(data.uploadUrl, data.patient);
            event.preventDefault();
        } else if (data.printInfo && printInfo(control, data.printInfo) === false) {
            event.preventDefault();
        }
        switch (data.encounterAction) {
            case 'copy':
                copyCppToCurrentNote();
                event.preventDefault();
                break;
            case 'archive':
            case 'save':
                $('archived').value = String(data.encounterAction === 'archive');
                break;
            case 'cancel':
                control.focus();
                if ($('channel')) $('channel').style.visibility = 'visible';
                $('showEditNote').style.display = 'none';
                event.preventDefault();
                break;
            case 'today':
                if (printToday(event) === false) event.preventDefault();
                break;
            case 'print':
                if (printNotes() === false) event.preventDefault();
                break;
            case 'hide':
            case 'clear':
                $('printOps').style.display = 'none';
                if (data.encounterAction === 'clear' && clearAll(event) === false) event.preventDefault();
                break;
        }
    });
})();
