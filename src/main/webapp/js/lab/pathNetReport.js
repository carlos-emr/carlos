/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
/**
 * Client-side interaction for lab/CA/BC/report.jsp (single PathNet report window).
 */
(function () {
    'use strict';

    carlosPage.start('lab.pathNetReport', () => {
        const opener = carlosPage.opener();
        if (opener) {
            opener.location.reload();
        }
    });

    carlosPage.on('click', {
        'lab.pathNetReport.sign': (checkbox) => {
            if (checkbox.form) {
                checkbox.form.submit();
            }
        }
    });
}());
