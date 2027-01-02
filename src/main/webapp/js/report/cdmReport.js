/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function isSameOriginUrl(url) {
        if (!url) {
            return false;
        }
        try {
            return new URL(url, window.location.origin).origin === window.location.origin;
        } catch {
            return false;
        }
    }

    window.carlosPage.start('cdm.focus-window', () => {
        window.focus();
    });

    window.carlosPage.on('click', {
        'cdm.check-group': (control, event) => {
            const form = control.form || document.forms[0];
            const select = form && form.elements['value(CDMgroup)'];
            if (!select || select.options.length === 0) {
                event.preventDefault();
                window.alert(control.dataset.emptyMessage || 'A Measurement Group is required for this type of report');
            }
        },
        'cdm.open-calendar': (button) => {
            const calendarUrl = button.dataset.calendarUrl;
            if (!isSameOriginUrl(calendarUrl)) {
                return;
            }
            window.open(calendarUrl, '', 'width=300,height=300');
        }
    });
}());
