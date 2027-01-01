/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    carlosPage.on('click', {
        'casemgmt.closeWindow': () => {
            window.self.close();
        },
        'casemgmt.printWindow': () => {
            window.print();
        }
    });
}());
