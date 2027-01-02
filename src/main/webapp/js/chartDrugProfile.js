/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
(function () {
    'use strict';

    window.carlosPage.start('chart.graphRecovery', () => {
        const image = document.getElementById('measurementGraph');
        const warning = document.getElementById('graphUnavailable');
        if (!image || !warning) {
            throw new Error('Graph recovery markup is missing');
        }
        for (let panel = image; panel; panel = panel.nextElementSibling) {
            panel.addEventListener('error', () => {
                warning.hidden = false;
            });
            // A cached failure may finish before the listener is attached.
            if (panel.complete && panel.naturalWidth === 0) {
                warning.hidden = false;
            }
        }
    });
}());
