/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
/**
 * Client-side interaction for lab/CA/ALL/testUploader.jsp (HL7 Lab Upload).
 */
(function () {
    'use strict';

    let notAppliedText = '';

    carlosPage.start('lab.testUploader', (root) => {
        const settings = JSON.parse(root.dataset.settings || '{}');
        notAppliedText = settings.notAppliedText || '';
        const uploaded = Array.isArray(settings.uploadedFiles) ? settings.uploadedFiles : [];
        for (const file of uploaded) {
            addFileNameWithStatus(file.name, file.status, file.note);
        }
    });

    carlosPage.on('change', {
        'lab.selectType': (select) => {
            hideAlert();
            const otherBox = document.getElementById('OTHER');
            const otherInput = document.getElementById('otherType');
            if (!otherBox || !otherInput) return;
            if (select.value === 'OTHER') {
                otherBox.classList.remove('d-none');
                otherInput.required = true;
            } else {
                otherBox.classList.add('d-none');
                otherInput.required = false;
            }
        },
        'lab.fileList': (input) => {
            hideAlert();
            const fileList = document.getElementById('file-list');
            if (!fileList) return;
            fileList.replaceChildren();
            for (const file of input.files) {
                addFileNameWithStatus(file.name, 'PENDING', '');
            }
        }
    });

    carlosPage.on('submit', {
        'lab.validateUpload': (form, event) => {
            const filesInput = document.getElementById('importFiles');
            const typeInput = document.getElementById('type');
            const numberOfLabs = filesInput && filesInput.files ? filesInput.files.length : 0;
            const labType = typeInput ? typeInput.value : '0';

            if (numberOfLabs === 0) {
                showErrorMessage('Please select labs for upload.');
                event.preventDefault();
                return;
            }
            if (labType === '0') {
                showErrorMessage('Please specify a lab type.');
                event.preventDefault();
                return;
            }

            const loadingScreen = document.querySelector('.loading-screen');
            if (loadingScreen) {
                loadingScreen.classList.toggle('flex');
            }
        }
    });

    function hideAlert() {
        const alertBox = document.querySelector('#uploadCard .alert');
        if (alertBox) {
            alertBox.classList.add('d-none');
        }
    }

    function showErrorMessage(message) {
        const alertBox = document.querySelector('#uploadCard .alert');
        const errorMsg = document.getElementById('errorMsg');
        if (!alertBox || !errorMsg) return;
        alertBox.classList.add('alert-danger');
        alertBox.classList.remove('d-none');
        errorMsg.replaceChildren();
        const strong = document.createElement('strong');
        strong.textContent = 'Error!';
        errorMsg.appendChild(strong);
        errorMsg.appendChild(document.createTextNode(' ' + message));
    }

    function addFileNameWithStatus(name, status, note) {
        const fileList = document.getElementById('file-list');
        if (!fileList) return;
        const fileItem = document.createElement('div');
        fileItem.className = 'file-item';

        const fileName = document.createElement('span');
        fileName.className = 'file-name';
        fileName.textContent = name || '';

        const uploadText = document.createElement('span');
        uploadText.className = 'upload-text';
        switch ((status || '').trim()) {
            case 'FAILED':
                uploadText.textContent = 'Failed to upload HL7 lab';
                uploadText.classList.add('failed');
                break;
            case 'COMPLETED':
                uploadText.textContent = 'Uploaded successfully';
                uploadText.classList.add('success');
                break;
            case 'PENDING':
                uploadText.textContent = 'Pending upload';
                uploadText.classList.add('pending');
                break;
            case 'EXISTS':
                uploadText.textContent = 'Already uploaded';
                uploadText.classList.add('exists');
                break;
            case 'NOT_APPLIED':
                uploadText.textContent = notAppliedText;
                uploadText.classList.add('failed');
                break;
            default:
                uploadText.textContent = 'Invalid lab';
                uploadText.classList.add('invalid');
                break;
        }

        fileItem.appendChild(fileName);
        fileItem.appendChild(uploadText);
        if (note) {
            const noteText = document.createElement('div');
            noteText.className = 'file-note';
            noteText.textContent = note;
            fileItem.appendChild(noteText);
        }
        fileList.appendChild(fileItem);
    }
}());
