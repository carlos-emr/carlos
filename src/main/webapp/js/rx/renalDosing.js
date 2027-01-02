/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    carlosPage.on('click', {
        'rx.refreshRenalDosing': function (control) {
            if (typeof window.getRenalDosingInformation === 'function') {
                window.getRenalDosingInformation(control.dataset.divId, control.dataset.atcCode);
            }
        },
        'rx.openRenalMeasurements': function (control, event) {
            event.preventDefault();
            if (typeof window.popup === 'function') {
                window.popup(500, 1000, control.dataset.url, 'dddsfds');
            }
        }
    });
}());
