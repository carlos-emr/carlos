/* Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
(function () {
    'use strict';

    document.addEventListener('DOMContentLoaded', function () {
        var printButton = document.getElementById('mohReportPrintButton');
        if (printButton) {
            printButton.addEventListener('click', function () {
                window.print();
            });
        }
    });
}());
