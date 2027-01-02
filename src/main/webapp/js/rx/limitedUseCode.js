/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    carlosPage.on('click', {
        'rx.addLuCode': function (control, event) {
            event.preventDefault();
            if (typeof window.addLuCode === 'function') {
                window.addLuCode(control.dataset.targetId, control.dataset.luCode);
            }
        }
    });
}());
