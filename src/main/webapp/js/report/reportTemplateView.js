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

    window.carlosPage.on('click', {
        'rbt.view.navigate': (control) => {
            const href = control.dataset.href;
            if (isSameOriginUrl(href)) {
                window.location.assign(href);
            }
        }
    });
}());
