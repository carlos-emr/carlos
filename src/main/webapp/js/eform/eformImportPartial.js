/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function isSafeLocalUrl(url) {
        return typeof url === 'string' && url.startsWith('/') && !url.startsWith('//') && !url.includes('\\');
    }

    function validate() {
        const fileInput = document.getElementById('zippedForm');
        const submitButtons = document.querySelectorAll('.upload');
        const hasFile = Boolean(fileInput && fileInput.value);
        for (const button of submitButtons) {
            button.disabled = !hasFile;
            button.classList.toggle('btn-success', hasFile);
        }
    }

    carlosPage.start('eform.import.redirect', function (alertBox) {
        const url = alertBox.dataset.redirectUrl;
        if (isSafeLocalUrl(url)) {
            window.top.location.href = url;
        }
    });

    carlosPage.start('eform.import.form', function () {
        validate();
    });

    carlosPage.on('change', {
        'eform.import.validate': validate
    });

    carlosPage.on('keyup', {
        'eform.import.validate': validate
    });
}());
