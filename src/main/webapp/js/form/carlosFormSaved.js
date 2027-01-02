/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
(function () {
    'use strict';

    carlosPage.start('form.saved', function (root) {
        const demographicNo = root.dataset.demographicNo || '';
        const savedFormUrl = root.dataset.savedFormUrl || '';
        if (typeof window.refreshEncounterForms === 'function') {
            window.refreshEncounterForms(window, demographicNo);
        }
        if (savedFormUrl.startsWith('/') && !savedFormUrl.startsWith('//') && !savedFormUrl.startsWith('/\\')) {
            window.location.replace(savedFormUrl);
        }
    });
}());
