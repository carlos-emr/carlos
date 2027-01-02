/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function isSameOriginUrl(url) {
        if (!url) {
            return false;
        }
        try {
            return new URL(url, window.location.origin).origin === window.location.origin;
        } catch {
            return false;
        }
    }

    // The report title comes from the XML. Keep local filenames out of the request:
    // even a training file ending in "local.xml" is a restricted filename in CRS (#7838).
    window.carlosPage.start('rbt.editor.upload-form', (form) => {
        form.addEventListener('formdata', (event) => {
            const file = event.formData.get('templateFile');
            if (file instanceof File && /\.xml$/i.test(file.name)) {
                event.formData.set('templateFile', file, 'report-template.xml');
            }
        });
    });

    window.carlosPage.on('submit', {
        'rbt.editor.validate-upload': (form, event) => {
            const fileUpload = document.getElementById('uploadReportXml');
            if (!fileUpload || fileUpload.files.length === 0) {
                event.preventDefault();
                window.alert('Please upload a file before submitting the form.');
            }
        }
    });

    window.carlosPage.on('keyup', {
        'rbt.editor.hide-alerts': () => {
            document.querySelectorAll('.alert').forEach((el) => {
                el.style.display = 'none';
            });
        }
    });

    window.carlosPage.on('click', {
        'rbt.editor.cancel': (control) => {
            const href = control.dataset.href;
            if (isSameOriginUrl(href)) {
                window.location.assign(href);
            }
        }
    });
}());
