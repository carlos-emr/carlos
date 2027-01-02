/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
(function () {
    'use strict';

    function openerWindow() {
        return window.carlosPage ? window.carlosPage.opener() : window.parent;
    }

    function hideModal() {
        const host = openerWindow();
        if (host && host.mb && typeof host.mb.hide === 'function') {
            host.mb.hide();
        }
    }

    window.carlosPage.on('click', {
        'med-history.close': () => {
            hideModal();
        },
        'med-history.select-instruction': (control, event) => {
            event.preventDefault();
            const host = openerWindow();
            const randomId = control.dataset.randomId;
            if (host && typeof host.addInstruction === 'function') {
                host.addInstruction(control.textContent, randomId);
            }
            const specialId = control.dataset.specialId;
            if (specialId && host && typeof host.addSpecialInstruction === 'function') {
                const specialEl = document.getElementById(specialId);
                if (specialEl) {
                    host.addSpecialInstruction(specialEl.textContent, randomId);
                }
            }
            hideModal();
        },
        'med-history.select-special': (control, event) => {
            event.preventDefault();
            const host = openerWindow();
            if (host && typeof host.addSpecialInstruction === 'function') {
                host.addSpecialInstruction(control.textContent, control.dataset.randomId);
            }
            hideModal();
        }
    });
}());
