/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
/**
 * Handles closing the prescription popup/error windows without inline scripts or javascript: URLs.
 */
(function () {
    'use strict';

    window.carlosPage.start('rx.auto-close', function () {
        window.close();
    });

    window.carlosPage.on('click', {
        'rx.close-window': function (_control, event) {
            event.preventDefault();
            window.close();
        }
    });
}());
