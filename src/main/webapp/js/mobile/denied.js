/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
(function () {
    'use strict';

    // Complete the denial from this page outside the staff form redirect chain.
    // The same registered link remains usable when scripting is disabled.
    carlosPage.start('mobile.denied', () => {
        const link = document.getElementById('return-to-client');
        if (link && link.href) {
            window.location.replace(link.href);
        }
    });
}());
