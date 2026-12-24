/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function bindPrintButton() {
        const printBtn = document.getElementById('mohLReportPrintBtn');
        if (!printBtn) {
            return;
        }
        printBtn.addEventListener('click', function () {
            window.print();
        });
    }

    document.addEventListener('DOMContentLoaded', bindPrintButton);
}());
