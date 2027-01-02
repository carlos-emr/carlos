/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    const form = document.getElementById('eform-fax-preparation');
    if (!form) {
        return;
    }
    const button = form.querySelector('button');
    form.addEventListener('submit', function () {
        if (button) {
            button.disabled = true;
        }
    });
    form.requestSubmit();
}());
