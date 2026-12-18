/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
(function () {
    'use strict';

    function initPrintButton() {
        const printButton = document.getElementById('printMohReportButton');
        if (!printButton) {
            return;
        }
        printButton.addEventListener('click', () => {
            window.print();
        });
    }

    document.addEventListener('DOMContentLoaded', initPrintButton);
}());
