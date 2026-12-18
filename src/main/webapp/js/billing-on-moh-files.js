/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
(function () {
    'use strict';

    const ALLOWED_FOLDERS = new Set(['inbox', 'outbox', 'sent', 'archive']);

    function readActiveCsrfToken() {
        const input = document.querySelector('input[name="CSRF-TOKEN"]');
        return input && input.value ? input.value : '';
    }

    function ensureCsrfInput(form) {
        const token = readActiveCsrfToken();
        if (!token) {
            return;
        }
        let field = form.querySelector('input[name="CSRF-TOKEN"]');
        if (!field) {
            field = document.createElement('input');
            field.type = 'hidden';
            field.name = 'CSRF-TOKEN';
            form.appendChild(field);
        }
        field.value = token;
    }

    function decodeFormFilename(rawEncoded) {
        return decodeURIComponent(String(rawEncoded || '').replace(/\+/g, '%20'));
    }

    function init() {
        const app = document.getElementById('mohFilesApp');
        const dispatchForm = document.getElementById('form');
        const filenameInput = document.getElementById('filename');
        const reportFolderInput = document.getElementById('reportFolder');
        if (!app || !dispatchForm || !filenameInput || !reportFolderInput) {
            return;
        }

        const contextPath = app.dataset.contextPath || '';
        const projectHome = app.dataset.projectHome || '';
        const folderSelects = Array.from(document.querySelectorAll('select[name="folder"]'));

        function currentFolderValue() {
            const first = folderSelects[0];
            return first ? first.value : reportFolderInput.value;
        }

        folderSelects.forEach((selectEl) => {
            selectEl.addEventListener('change', () => {
                const chosen = String(selectEl.value || '').toLowerCase();
                if (!ALLOWED_FOLDERS.has(chosen)) {
                    return;
                }
                window.location.assign(`${contextPath}/billing/CA/ON/moveMOHFiles?folder=${encodeURIComponent(chosen)}`);
            });
        });

        document.querySelectorAll('.moh-file-view-link').forEach((link) => {
            link.addEventListener('click', (event) => {
                event.preventDefault();
                const rawEncoded = link.dataset.filename || '';
                let decoded;
                try {
                    decoded = decodeFormFilename(rawEncoded);
                } catch (_) {
                    decoded = rawEncoded;
                }

                if (decoded.toLowerCase().endsWith('.zip')) {
                    alert('Please unzip this file before viewing its contents.');
                    window.location.assign(`${contextPath}/billing/CA/ON/moveMOHFiles`);
                    return;
                }

                const leadingChar = decoded.charAt(0).toUpperCase();
                if (leadingChar === 'P' || leadingChar === 'S') {
                    filenameInput.value = rawEncoded;
                    dispatchForm.action = `${contextPath}/servlet/io.github.carlos_emr.DocumentUploadServlet`;
                } else if (leadingChar === 'L') {
                    filenameInput.value = decoded;
                    dispatchForm.action = `${contextPath}/billing/CA/ON/billingLreport`;
                } else {
                    filenameInput.value = decoded;
                    dispatchForm.action = `/${projectHome}/oscarBilling/DocumentErrorReportUpload`;
                }

                reportFolderInput.value = currentFolderValue();
                ensureCsrfInput(dispatchForm);
                dispatchForm.submit();
            });
        });

        const selectAllCheckbox = document.getElementById('selectAllMohFiles');
        if (selectAllCheckbox) {
            selectAllCheckbox.addEventListener('change', () => {
                document.querySelectorAll('input[name="mohFile"]').forEach((cb) => {
                    cb.checked = selectAllCheckbox.checked;
                });
            });
        }

        const archiveForm = document.getElementById('archiveMohFilesForm');
        if (archiveForm) {
            archiveForm.addEventListener('submit', (event) => {
                const checkedCount = archiveForm.querySelectorAll('input[name="mohFile"]:checked').length;
                if (checkedCount === 0) {
                    event.preventDefault();
                    alert('Please select at least one file to archive.');
                    return;
                }
                ensureCsrfInput(archiveForm);
            });
        }
    }

    document.addEventListener('DOMContentLoaded', init);
}());
