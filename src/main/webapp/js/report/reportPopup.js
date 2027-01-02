/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
/**
 * Shared startup helper for report popup windows that focus themselves when opened.
 */
(function () {
    'use strict';

    window.carlosPage.start('report.popup', function () {
        window.focus();
    });
}());
