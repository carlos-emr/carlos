/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
(function () {
    'use strict';

    // Both Save and Save & Submit have committed locally at this point. Report the
    // completion before the sheet refreshes or the clinician decides on DHIR submission.
    const script = document.currentScript || document.querySelector('script[data-patient][data-type]');
    if (!script || !self.opener || self.opener.closed) {
        return;
    }
    try {
        const chart = self.opener.opener;
        if (chart && !chart.closed && typeof chart.completeFlowsheetPrevention === 'function') {
            chart.completeFlowsheetPrevention(self, script.dataset);
        }
    } catch (ignored) {
        // The chart may have navigated away since this form opened.
    }
}());
