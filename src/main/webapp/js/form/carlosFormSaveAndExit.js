/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
(function () {
    'use strict';

    // Capture the opener target before DOMContentLoaded so LogoutBroadcastFilter listeners attach first.
    const savedEncounter = typeof window.encounterTarget === 'function'
        ? window.encounterTarget(window)
        : null;

    carlosPage.start('form.saveAndExit', function (root) {
        if (typeof window.completeEncounterForm === 'function') {
            window.completeEncounterForm(
                window,
                root.dataset.demographicNo || '',
                root.dataset.diagnosisVt || '',
                savedEncounter
            );
        }
    });
}());
