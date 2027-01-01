/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    const ALLOWED_FOLDERS = ['inbox', 'outbox', 'sent', 'archive'];
    let contextPath = '';

    function showNotice(message) {
        const notice = document.getElementById('mohClientNotice');
        if (!notice) {
            return;
        }
        notice.textContent = message;
        notice.classList.remove('d-none');
        notice.classList.add('d-block');
    }

    function clearNotice() {
        const notice = document.getElementById('mohClientNotice');
        if (!notice) {
            return;
        }
        notice.textContent = '';
        notice.classList.remove('d-block');
        notice.classList.add('d-none');
    }

    function decodeUrlFilename(rawEncoded) {
        try {
            return decodeURIComponent(String(rawEncoded || '').replace(/\+/g, ' '));
        } catch {
            return String(rawEncoded || '');
        }
    }

    function submitWithCsrf(form) {
        if (window.CarlosCsrf && typeof window.CarlosCsrf.submitForm === 'function') {
            window.CarlosCsrf.submitForm(form);
            return;
        }
        showNotice('Could not submit request because the security token script is unavailable.');
    }

    carlosPage.start('billing.mohFiles', (app) => {
        contextPath = app.dataset.contextPath || '';
    });

    carlosPage.on('change', {
        'billing.mohFiles.changeFolder': (folderSelect) => {
            const chosen = String(folderSelect.value || '').toLowerCase();
            if (!ALLOWED_FOLDERS.includes(chosen)) {
                showNotice('Invalid folder selection.');
                return;
            }
            window.location.assign(
                contextPath + '/billing/CA/ON/moveMOHFiles?folder=' + encodeURIComponent(chosen)
            );
        },
        'billing.mohFiles.selectAll': (selectAll) => {
            const checkboxes = document.querySelectorAll('input[name="mohFile"]');
            checkboxes.forEach((box) => {
                box.checked = selectAll.checked;
            });
        }
    });

    carlosPage.on('submit', {
        'billing.mohFiles.archive': (archiveForm, event) => {
            clearNotice();
            const checked = archiveForm.querySelectorAll('input[name="mohFile"]:checked');
            event.preventDefault();
            if (!checked.length) {
                showNotice('Please select at least one file to archive.');
                return;
            }
            submitWithCsrf(archiveForm);
        }
    });

    carlosPage.on('click', {
        'billing.mohFiles.view': (trigger, event) => {
            event.preventDefault();
            clearNotice();
            const viewForm = document.getElementById('mohViewDispatchForm');
            const filenameInput = document.getElementById('filename');
            const reportFolderInput = document.getElementById('reportFolder');
            const unzipForm = document.getElementById('mohUnzipForm');
            const unzipFilenameInput = document.getElementById('unzipFilename');
            const unzipFolderInput = document.getElementById('unzipFolder');
            const folderSelect = document.getElementById('mohFolderSelect');
            if (!viewForm || !filenameInput || !reportFolderInput) {
                return;
            }
            const decoded = decodeUrlFilename(trigger.dataset.filename || '');
            const activeFolder = folderSelect ? folderSelect.value : 'inbox';
            if (/\.zip$/i.test(decoded)) {
                if (unzipForm && unzipFilenameInput && unzipFolderInput) {
                    unzipFilenameInput.value = decoded;
                    unzipFolderInput.value = activeFolder;
                    submitWithCsrf(unzipForm);
                    return;
                }
                showNotice('Archive (.zip) files must be unzipped before viewing.');
                return;
            }
            const prefix = decoded.charAt(0).toUpperCase();
            if (prefix === 'P' || prefix === 'S') {
                viewForm.action = contextPath + '/billing/CA/ON/RaImportFromInbox';
            } else if (prefix === 'L') {
                viewForm.action = contextPath + '/billing/CA/ON/billingLreport';
            } else {
                viewForm.action = contextPath + '/oscarBilling/DocumentErrorReportOpen';
            }
            filenameInput.value = decoded;
            reportFolderInput.value = activeFolder;
            submitWithCsrf(viewForm);
        }
    });
}());
