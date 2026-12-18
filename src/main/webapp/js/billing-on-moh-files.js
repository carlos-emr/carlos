/* Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
(function () {
    'use strict';

    var ALLOWED_FOLDERS = ['inbox', 'outbox', 'sent', 'archive'];

    function readPageCsrfToken() {
        if (typeof window.carlosFirstCsrfToken === 'function') {
            return window.carlosFirstCsrfToken();
        }
        var inputs = document.querySelectorAll('input[name="CSRF-TOKEN"]');
        for (var i = 0; i < inputs.length; i++) {
            if (inputs[i].value) {
                return inputs[i].value;
            }
        }
        return '';
    }

    function ensureFormCsrfToken(form) {
        if (!form) {
            return;
        }
        var token = readPageCsrfToken();
        if (!token) {
            return;
        }
        var existing = form.querySelector('input[name="CSRF-TOKEN"]');
        if (!existing) {
            existing = document.createElement('input');
            existing.type = 'hidden';
            existing.name = 'CSRF-TOKEN';
            form.appendChild(existing);
        }
        existing.value = token;
    }

    function decodeFileName(encodedName) {
        try {
            return decodeURIComponent(encodedName.replace(/\+/g, '%20'));
        } catch (err) {
            return encodedName;
        }
    }

    function init() {
        var root = document.getElementById('mohFilesRoot');
        if (!root) {
            return;
        }
        var contextPath = root.dataset.contextPath || '';
        var projectHome = root.dataset.projectHome || '';
        var dispatchForm = document.getElementById('form');
        var filenameInput = document.getElementById('filename');
        var reportFolderInput = document.getElementById('reportFolder');
        var folderSelects = document.querySelectorAll('select[name="folder"]');

        function currentFolder() {
            if (folderSelects.length > 0) {
                return folderSelects[0].value;
            }
            return 'inbox';
        }

        for (var s = 0; s < folderSelects.length; s++) {
            folderSelects[s].addEventListener('change', function (event) {
                var selected = event.target.value;
                if (ALLOWED_FOLDERS.indexOf(selected) === -1) {
                    return;
                }
                window.location.assign(
                    contextPath + '/billing/CA/ON/moveMOHFiles?folder=' + encodeURIComponent(selected)
                );
            });
        }

        var selectAll = document.getElementById('mohSelectAll');
        if (selectAll) {
            selectAll.addEventListener('change', function () {
                var boxes = document.querySelectorAll('input[name="mohFile"]');
                for (var i = 0; i < boxes.length; i++) {
                    boxes[i].checked = selectAll.checked;
                }
            });
        }

        var archiveForm = document.getElementById('mohArchiveForm');
        if (archiveForm) {
            archiveForm.addEventListener('submit', function (event) {
                var checked = archiveForm.querySelectorAll('input[name="mohFile"]:checked');
                if (checked.length === 0) {
                    event.preventDefault();
                    window.alert('Please select a file first.');
                    return;
                }
                ensureFormCsrfToken(archiveForm);
            });
        }

        var viewLinks = document.querySelectorAll('.js-moh-view-file');
        for (var v = 0; v < viewLinks.length; v++) {
            viewLinks[v].addEventListener('click', function (event) {
                event.preventDefault();
                var rawEncoded = event.currentTarget.dataset.filename || '';
                var decoded = decodeFileName(rawEncoded);
                if (decoded.toLowerCase().endsWith('.zip')) {
                    window.alert('Please unzip ' + decoded + ' before processing.');
                    window.location.assign(contextPath + '/billing/CA/ON/moveMOHFiles');
                    return;
                }
                if (!dispatchForm || !filenameInput || !reportFolderInput) {
                    return;
                }
                var leading = decoded.length > 0 ? decoded.charAt(0).toUpperCase() : '';
                if (leading === 'P' || leading === 'S') {
                    dispatchForm.action = contextPath + '/servlet/io.github.carlos_emr.DocumentUploadServlet';
                } else if (leading === 'L') {
                    dispatchForm.action = contextPath + '/billing/CA/ON/billingLreport';
                } else if (projectHome) {
                    dispatchForm.action = '/' + projectHome + '/oscarBilling/DocumentErrorReportUpload';
                } else {
                    dispatchForm.action = contextPath + '/oscarBilling/DocumentErrorReportUpload';
                }
                filenameInput.value = rawEncoded;
                reportFolderInput.value = currentFolder();
                ensureFormCsrfToken(dispatchForm);
                dispatchForm.submit();
            });
        }
    }

    document.addEventListener('DOMContentLoaded', init);
}());
