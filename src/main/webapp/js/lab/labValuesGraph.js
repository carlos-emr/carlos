/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
/**
 * Client-side interaction for lab/CA/ON/labValuesGraph.jsp (graph load recovery and retry).
 */
(function () {
    'use strict';

    carlosPage.start('lab.graphRecovery', () => {
        const image = document.getElementById('measurementGraph');
        const warning = document.getElementById('graphUnavailable');
        if (!image || !warning) {
            throw new Error('Graph recovery markup is missing');
        }
        image.addEventListener('error', () => {
            warning.hidden = false;
        });
        // A cached failure may finish before the listener is attached.
        if (image.complete && image.naturalWidth === 0) {
            warning.hidden = false;
        }
    });

    carlosPage.on('click', {
        'lab.retryGraph': () => {
            window.location.reload();
        }
    });
}());
