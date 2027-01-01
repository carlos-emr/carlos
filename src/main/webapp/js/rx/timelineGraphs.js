/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * Extracted from WEB-INF/jspf/rx-timeline-graphs.jspf so the retry button
 * needs no inline onclick handler.
 */
(function () {
    'use strict';

    document.addEventListener('click', function (event) {
        var target = event.target;
        var button = target && target.closest ? target.closest('[data-timeline-retry]') : null;
        if (!button) {
            return;
        }
        window.location.reload();
    });
})();
