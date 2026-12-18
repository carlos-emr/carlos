/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
(function () {
    'use strict';
    const closeButton = document.getElementById('closeEncounterPopup');
    closeButton.addEventListener('click', () => window.close());
    // Let response filters' linked scripts finish before closing this window.
    window.addEventListener('load', () => {
        window.completeEncounterForm(window, closeButton.dataset.demographicNo, '');
    }, {once: true});
})();
