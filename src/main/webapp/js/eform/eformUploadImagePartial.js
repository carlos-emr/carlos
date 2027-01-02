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
        const imageInput = document.getElementById('image');
        const hasFile = Boolean(imageInput && imageInput.value !== '');
        const uploadButtons = document.querySelectorAll('.upload');
        for (const button of uploadButtons) {
            button.disabled = !hasFile;
            button.classList.toggle('btn-success', hasFile);
        }
    }

    carlosPage.start('eform.uploadImage.redirect', function (alertBox) {
        const url = alertBox.dataset.redirectUrl;
        if (!isSafeLocalUrl(url)) {
            return;
        }
        const delay = Number(alertBox.dataset.redirectDelay || '0');
        if (delay > 0) {
            window.setTimeout(function () {
                window.top.location.href = url;
            }, delay);
        } else {
            window.top.location.href = url;
        }
    });

    carlosPage.start('eform.uploadImage.form', function () {
        validate();
    });

    carlosPage.on('change', {
        'eform.uploadImage.validate': validate
    });

    carlosPage.on('keyup', {
        'eform.uploadImage.validate': validate
    });
}());
