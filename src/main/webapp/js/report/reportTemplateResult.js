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

    window.carlosPage.start('rbt.result', (body) => {
        const clearUrl = body.dataset.clearSessionUrl;
        if (isSameOriginUrl(clearUrl)) {
            window.addEventListener('pagehide', (event) => {
                if (!event.persisted && navigator.sendBeacon) {
                    navigator.sendBeacon(clearUrl);
                }
            });
        }
        if (window.jQuery && window.jQuery.fn && typeof window.jQuery.fn.DataTable === 'function') {
            window.jQuery('.reportTable').DataTable({
                aLengthMenu: [[-1, 10, 25, 50, 100], ['All', 10, 25, 50, 100]]
            });
        }
    });

    window.carlosPage.on('click', {
        'rbt.result.navigate': (control) => {
            const href = control.dataset.href;
            if (isSameOriginUrl(href)) {
                window.location.assign(href);
            }
        },
        'rbt.result.toggle-sql': (link, event) => {
            event.preventDefault();
            const targetId = link.dataset.target || 'sqlDiv';
            const panel = document.getElementById(targetId);
            if (!panel) {
                return;
            }
            const hidden = panel.style.display === 'none'
                || (panel.style.display === '' && window.getComputedStyle(panel).display === 'none');
            panel.style.display = hidden ? 'block' : 'none';
        }
    });
}());
