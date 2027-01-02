/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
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
    // Enter in the history box's issue search is part of the search. It must not save the item before an
    // issue was picked from the list.
    document.addEventListener('keydown', function (event) {
        if (event.key === 'Enter' && event.target.id === 'issueAutocompleteCPP') event.preventDefault();
    });
    document.addEventListener('submit', function (event) {
        if (event.target.id === 'frmPrintOps' ||
                (event.target.id === 'frmIssueNotes' && updateCPPNote() === false)) {
            event.preventDefault();
        }
    });
    document.addEventListener('click', function (event) {
        const cppControl = event.target.closest('[data-cpp-action]');
        if (cppControl) {
            const cppData = cppControl.dataset;
            event.preventDefault();
            if (cppData.cppAction === 'edit') {
                showEdit(event, cppData.title || '', cppData.noteId || '', cppData.editors || '',
                    cppData.date || '', cppData.revision || '', cppData.note || '', cppData.url || '',
                    cppData.cmd || '', cppData.identUrl || '', cppData.noteIssues || '',
                    cppData.noteExts || '', cppData.demoNo || '');
            } else if (cppData.cppAction === 'history') {
                showIssueHistory(cppData.demoNo || '', cppData.issueIds || '');
            }
            return;
        }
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
