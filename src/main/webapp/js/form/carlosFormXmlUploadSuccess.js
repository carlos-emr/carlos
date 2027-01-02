/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
(function () {
    'use strict';

    carlosPage.start('form.xmlUploadSuccess', function (root) {
        const redirectUrl = root.dataset.redirectUrl || '';
        if (!redirectUrl.startsWith('/') || redirectUrl.startsWith('//') || redirectUrl.startsWith('/\\')) {
            return;
        }
        window.setTimeout(function () {
            window.location.href = redirectUrl;
        }, 3000);
    });
}());
