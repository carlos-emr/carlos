/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * Navigation link handlers for the Ontario billing report control page.
 */
(function () {
    'use strict';

    carlosPage.on('click', {
        'billing.reportControl.back': function (_control, event) {
            event.preventDefault();
            window.history.back();
        },
        'billing.reportControl.close': function (_control, event) {
            event.preventDefault();
            window.close();
        }
    });
}());
