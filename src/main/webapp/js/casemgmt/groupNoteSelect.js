/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    carlosPage.on('submit', {
        'casemgmt.confirmGroupNote': (form, event) => {
            if (form.dataset.hasCurrent === 'true' && !window.confirm(form.dataset.confirmMessage)) {
                event.preventDefault();
            }
        }
    });

    carlosPage.on('click', {
        'casemgmt.closeWindow': () => {
            window.close();
        }
    });
}());
