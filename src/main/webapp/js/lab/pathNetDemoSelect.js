/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
/**
 * Client-side interaction for lab/CA/BC/demo_select.jsp (PathNet patient picker popup).
 */
(function () {
    'use strict';

    carlosPage.on('click', {
        'lab.pathNetDemoSelect.choose': (button) => {
            const opener = carlosPage.opener();
            if (opener && typeof opener.selectPathnetPatient === 'function') {
                opener.selectPathnetPatient(button.dataset.pid, button.dataset.demographicNo);
                opener.focus();
            }
            window.close();
        }
    });
}());
