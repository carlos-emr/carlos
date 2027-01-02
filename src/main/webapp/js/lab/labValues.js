/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
/**
 * Client-side interaction for lab/CA/ON/labValues.jsp.
 */
(function () {
    'use strict';

    carlosPage.start('lab.invalidDemographic', (element) => {
        window.alert(element.dataset.message || 'The demographic number is not valid');
        window.close();
    });

    carlosPage.on('click', {
        'lab.openPlot': (button) => {
            const url = button.dataset.plotUrl;
            if (url) {
                window.location = url;
            }
        }
    });
}());
