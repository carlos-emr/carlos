/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function isSafeLocalUrl(url) {
        return typeof url === 'string' && url.startsWith('/') && !url.startsWith('//') && !url.includes('\\');
    }

    function checkRow(textInput) {
        let parentDoc;
        try {
            parentDoc = window.parent && window.parent.document;
        } catch (unavailable) {
            return '';
        }
        if (!parentDoc) {
            return '';
        }
        const rows = parentDoc.querySelectorAll('#eformTbl tbody tr');
        for (const row of rows) {
            const cells = row.querySelectorAll('td');
            if (cells.length > 1 && cells[1].getAttribute('title') === textInput) {
                return 'exists';
            }
        }
        return '';
    }

    function validate(control) {
        const value = control ? control.value : '';
        const formHtmlInput = document.getElementById('formHtml');
        const formHtml = formHtmlInput ? formHtmlInput.value : '';
        const inputCheck = checkRow(value);
        const uploadButtons = document.querySelectorAll('.upload');
        const existsLabels = document.querySelectorAll('.textExists');

        if (value !== '' && inputCheck === '' && formHtml !== '') {
            for (const button of uploadButtons) {
                button.disabled = false;
                button.classList.add('btn-success');
            }
            for (const label of existsLabels) {
                label.style.display = 'none';
            }
        } else if (inputCheck === 'exists') {
            for (const button of uploadButtons) {
                button.disabled = true;
                button.classList.remove('btn-success');
            }
            for (const label of existsLabels) {
                label.style.display = 'inline';
            }
        } else {
            for (const button of uploadButtons) {
                button.disabled = true;
                button.classList.remove('btn-success');
            }
            for (const label of existsLabels) {
                label.style.display = 'none';
            }
        }
    }

    carlosPage.start('eform.upload.redirect', function (alertBox) {
        const url = alertBox.dataset.redirectUrl;
        if (isSafeLocalUrl(url)) {
            window.top.location.href = url;
        }
    });

    carlosPage.on('submit', {
        'eform.upload.submit': function (form, event) {
            if (form.formHtml.value === '') {
                window.alert(form.dataset.fileMissingMsg || '');
                event.preventDefault();
                return;
            }
            form.subm.value = form.dataset.processingMsg || '';
            form.subm.disabled = true;
        }
    });

    carlosPage.on('change', {
        'eform.upload.validate': validate
    });

    carlosPage.on('keyup', {
        'eform.upload.validate': validate
    });
}());
