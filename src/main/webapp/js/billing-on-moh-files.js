/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    const ALLOWED_FOLDERS = ['inbox', 'outbox', 'sent', 'archive'];

    function showNotice(message) {
        const notice = document.getElementById('mohClientNotice');
        if (!notice) {
            return;
        }
        notice.textContent = message;
        notice.classList.remove('d-none');
    }

    function clearNotice() {
        const notice = document.getElementById('mohClientNotice');
        if (!notice) {
            return;
        }
        notice.textContent = '';
        notice.classList.add('d-none');
    }

    async function ensureFormCsrfToken(form) {
        if (window.csrfTokenReady) {
            try {
                await window.csrfTokenReady;
            } catch (_) {
                // Proceed with existing token input if bootstrap fetch rejected.
            }
        }
        const pageTokenInput = document.querySelector('input[name="CSRF-TOKEN"]');
        const tokenValue = pageTokenInput ? pageTokenInput.value : '';
        if (!tokenValue) {
            return;
        }
        let formTokenInput = form.querySelector('input[name="CSRF-TOKEN"]');
        if (!formTokenInput) {
            formTokenInput = document.createElement('input');
            formTokenInput.type = 'hidden';
            formTokenInput.name = 'CSRF-TOKEN';
            form.appendChild(formTokenInput);
        }
        formTokenInput.value = tokenValue;
    }

    function decodeUrlFilename(rawEncoded) {
        try {
            return decodeURIComponent(String(rawEncoded || '').replace(/\+/g, ' '));
        } catch (_) {
            return String(rawEncoded || '');
        }
    }

    function initMohFilesPage() {
        const app = document.getElementById('mohFilesApp');
        const folderSelect = document.getElementById('mohFolderSelect');
        const viewForm = document.getElementById('mohViewDispatchForm');
        const filenameInput = document.getElementById('filename');
        const reportFolderInput = document.getElementById('reportFolder');
        const archiveForm = document.getElementById('mohArchiveForm');
        const unzipForm = document.getElementById('mohUnzipForm');
        const unzipFilenameInput = document.getElementById('unzipFilename');
        const unzipFolderInput = document.getElementById('unzipFolder');
        const selectAll = document.getElementById('mohSelectAll');

        if (!app) {
            return;
        }
        const contextPath = app.dataset.contextPath || '';

        if (folderSelect) {
            folderSelect.addEventListener('change', function () {
                const chosen = String(folderSelect.value || '').toLowerCase();
                if (ALLOWED_FOLDERS.indexOf(chosen) === -1) {
                    showNotice('Invalid folder selection.');
                    return;
                }
                window.location.assign(
                    contextPath + '/billing/CA/ON/moveMOHFiles?folder=' + encodeURIComponent(chosen)
                );
            });
        }

        if (selectAll) {
            selectAll.addEventListener('change', function () {
                const checkboxes = document.querySelectorAll('input[name="mohFile"]');
                checkboxes.forEach(function (box) {
                    box.checked = selectAll.checked;
                });
            });
        }

        if (archiveForm) {
            archiveForm.addEventListener('submit', async function (event) {
                clearNotice();
                const checked = archiveForm.querySelectorAll('input[name="mohFile"]:checked');
                if (!checked.length) {
                    event.preventDefault();
                    showNotice('Please select at least one file to archive.');
                    return;
                }
                event.preventDefault();
                await ensureFormCsrfToken(archiveForm);
                archiveForm.submit();
            });
        }

        if (viewForm && filenameInput && reportFolderInput) {
            const viewLinks = document.querySelectorAll('a.moh-file-view-link[data-filename]');
            viewLinks.forEach(function (link) {
                link.addEventListener('click', async function (event) {
                    event.preventDefault();
                    clearNotice();
                    const rawEncoded = link.dataset.filename || '';
                    const decoded = decodeUrlFilename(rawEncoded);
                    if (/\.zip$/i.test(decoded)) {
                        if (unzipForm && unzipFilenameInput && unzipFolderInput) {
                            unzipFilenameInput.value = decoded;
                            unzipFolderInput.value = folderSelect ? folderSelect.value : 'inbox';
                            await ensureFormCsrfToken(unzipForm);
                            unzipForm.submit();
                            return;
                        }
                        showNotice('Archive (.zip) files must be unzipped before viewing.');
                        return;
                    }
                    const prefix = decoded.charAt(0).toUpperCase();
                    if (prefix === 'P' || prefix === 'S') {
                        filenameInput.value = rawEncoded;
                        viewForm.action = contextPath + '/servlet/io.github.carlos_emr.DocumentUploadServlet';
                    } else if (prefix === 'L') {
                        filenameInput.value = decoded;
                        viewForm.action = contextPath + '/billing/CA/ON/billingLreport';
                    } else {
                        filenameInput.value = decoded;
                        viewForm.action = contextPath + '/oscarBilling/DocumentErrorReportUpload';
                    }
                    reportFolderInput.value = folderSelect ? folderSelect.value : 'inbox';
                    await ensureFormCsrfToken(viewForm);
                    viewForm.submit();
                });
            });
        }
    }

    document.addEventListener('DOMContentLoaded', initMohFilesPage);
}());
